package com.bloomcode.ide.ui

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bloomcode.ide.AppContainer
import com.bloomcode.ide.BloomApp
import com.bloomcode.ide.BuildConfig
import com.bloomcode.ide.data.*
import com.bloomcode.ide.editor.*
import com.bloomcode.ide.rpc.*
import com.bloomcode.ide.terminal.TerminalController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import androidx.core.content.FileProvider
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

class UnsavedPrompt(val title: String, val proceed: () -> Unit)

/** Most files that can be open as tabs at once. */
const val MAX_OPEN_FILES = 10
private const val LIMIT_MESSAGE = "You can have up to 10 files open at once. Close one to open another."

class IdeViewModel(app: Application) : AndroidViewModel(app) {
    val c: AppContainer = (app as BloomApp).container

    private val _settings = MutableStateFlow(c.settings)
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    fun toast(s: String) { messages.tryEmit(s) }

    /** The built-in terminal lives here so its output survives tab switches. */
    val term = TerminalController(app, c, viewModelScope).also {
        it.beforeRun = { saveAllBlocking() }
        it.onFilesChanged = { refreshTree() }
    }

    /** Per-project pinned terminal commands. */
    val saved = com.bloomcode.ide.terminal.SavedCommands(app)

    // ---- app updates (GitHub Releases) --------------------------------------------------------------------------
    var update by mutableStateOf<UpdateInfo?>(null); private set
    var showUpdate by mutableStateOf(false); private set
    var checkingUpdate by mutableStateOf(false); private set
    private val updatePrefs = app.getSharedPreferences("bloomcode_updates", Context.MODE_PRIVATE)

    /** Automatic checks run at most every 12 hours and respect "Skip this version"; manual checks always run. */
    fun checkForUpdates(manual: Boolean = false) {
        if (checkingUpdate) return
        val now = System.currentTimeMillis()
        if (!manual && now - updatePrefs.getLong("last_check", 0L) < 12L * 3600_000L) return
        viewModelScope.launch {
            checkingUpdate = true
            val result = withContext(Dispatchers.IO) { runCatching { Updates.fetchLatest() } }
            checkingUpdate = false
            val info = result.getOrNull()
            if (result.isFailure) { if (manual) toast("Couldn't check for updates. Check your connection."); return@launch }
            updatePrefs.edit().putLong("last_check", now).apply()
            if (info != null && Updates.isNewer(info.version, BuildConfig.VERSION_NAME)) {
                update = info
                if (manual || updatePrefs.getString("skipped", "") != info.version) showUpdate = true
            } else {
                update = null
                if (manual) toast("You're on the latest version (${BuildConfig.VERSION_NAME})")
            }
        }
    }

    fun dismissUpdate() { showUpdate = false }
    fun skipUpdate() { update?.let { updatePrefs.edit().putString("skipped", it.version).apply() }; showUpdate = false; update = null }

    /** Downloads the verified release APK privately, shows progress, then opens Android's installer. */
    fun downloadAndInstall(info: UpdateInfo) {
        val app = getApplication<Application>()
        val apkUrl = info.apkUrl
        val trustedPrefix = "https://github.com/${Updates.REPO}/releases/download/"
        if (apkUrl == null || !apkUrl.startsWith(trustedPrefix)) {
            toast("No verified APK is attached to this release.")
            return
        }
        viewModelScope.launch {
            val channelId = "bloomcode_updates"
            val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager.createNotificationChannel(NotificationChannel(channelId, "App updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "BloomCode update downloads and installation status"
                })
            }
            val notificationId = 4103
            fun notify(title: String, message: String, progress: Int? = null, done: Boolean = false) {
                val builder = NotificationCompat.Builder(app, channelId)
                    .setSmallIcon(com.bloomcode.ide.R.drawable.ic_stat_bloom)
                    .setContentTitle(title).setContentText(message)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setAutoCancel(done).setOngoing(!done)
                if (progress != null) builder.setProgress(100, progress, false)
                else if (!done) builder.setProgress(0, 0, true)
                runCatching { NotificationManagerCompat.from(app).notify(notificationId, builder.build()) }
            }
            showUpdate = false
            toast("Downloading BloomCode ${info.version}…")
            notify("Downloading BloomCode ${info.version}", "Preparing your update…")
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(app.cacheDir, "updates").apply { mkdirs() }
                    val target = File(dir, "BloomCode-${info.version}.apk")
                    val connection = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 15000; readTimeout = 30000; instanceFollowRedirects = true
                        setRequestProperty("User-Agent", "BloomCode-Android")
                    }
                    try {
                        if (connection.responseCode != HttpURLConnection.HTTP_OK) throw java.io.IOException("Download failed: HTTP ${connection.responseCode}")
                        val total = connection.contentLengthLong
                        connection.inputStream.use { input -> target.outputStream().use { output ->
                            val buffer = ByteArray(16 * 1024); var downloaded = 0L; var lastProgress = -1
                            while (true) {
                                val count = input.read(buffer); if (count < 0) break
                                output.write(buffer, 0, count); downloaded += count
                                if (total > 0) {
                                    val percent = ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                                    if (percent != lastProgress) { lastProgress = percent
                                        withContext(Dispatchers.Main) { notify("Downloading BloomCode ${info.version}", "$percent% · ${(downloaded / 1_048_576.0).toInt()} MB downloaded", percent) }
                                    }
                                }
                            }
                        } }
                    } finally { connection.disconnect() }
                    if (!target.isFile || target.length() < 1024L) throw java.io.IOException("Downloaded APK is incomplete")
                    target
                }
            }
            result.onSuccess { apk ->
                runCatching {
                    notify("BloomCode update downloaded", "Version ${info.version} is ready. Opening Android installer…", 100, true)
                    val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", apk)
                    val install = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    app.startActivity(install)
                }.onFailure { notify("Update ready", "Downloaded successfully. Open BloomCode and try installing again.", 100, true); toast("Downloaded the APK, but Android could not open the installer: ${it.message}") }
            }.onFailure {
                notify("BloomCode download failed", it.message ?: "Check your internet connection.", done = true)
                toast("Update download failed: ${it.message ?: "Check your connection"}")
                showUpdate = true
            }
        }
    }

    // ---- projects ---------------------------------------------------------------------------------------------
    var projects by mutableStateOf<List<Project>>(emptyList()); private set
    var projectsLoaded by mutableStateOf(false); private set
    var current by mutableStateOf<Project?>(null); private set
    var files: ProjectFiles? = null; private set
    var busy by mutableStateOf<String?>(null); private set

    // ---- editor -----------------------------------------------------------------------------------------------
    val tabs = mutableStateListOf<OpenFile>()
    var active by mutableIntStateOf(-1)
    var expanded by mutableStateOf<Set<String>>(emptySet())
    var tree by mutableStateOf<List<TreeRow>>(emptyList()); private set
    val find = FindState()
    var unsavedPrompt by mutableStateOf<UnsavedPrompt?>(null)
    var closePrompt by mutableStateOf<OpenFile?>(null)
    private var autosaveJob: Job? = null

    val activeFile: OpenFile? get() = tabs.getOrNull(active)

    init {
        viewModelScope.launch {
            c.settingsRepo.flow.collect { s -> c.settings = s; _settings.value = s; RpcManager.updateSettings(s.rpc) }
        }
        reloadProjects()
    }

    /** Saves one setting. It is written on the app's own scope, so leaving the screen or closing the app cannot cancel it. */
    fun <T> set(key: Preferences.Key<T>, value: T) { c.settingsRepo.save(key, value) }

    private fun rpc(e: IdeEvent) = RpcManager.post(e)

    // ---- project operations -----------------------------------------------------------------------------------

    fun reloadProjects() {
        viewModelScope.launch {
            projects = withContext(Dispatchers.IO) { c.projects.list() }
            projectsLoaded = true
        }
    }

    private fun <T> io(label: String, block: () -> T, ok: (T) -> Unit = {}) {
        viewModelScope.launch {
            busy = label
            try { ok(withContext(Dispatchers.IO) { block() }) }
            catch (e: IdeException) { toast(e.message ?: "Failed") }
            catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { toast("$label failed: ${e.message ?: e.javaClass.simpleName}") }
            finally { busy = null }
        }
    }

    fun createProject(name: String, template: String, onDone: (Project) -> Unit = {}) {
        io("Creating project", { c.projects.create(name, template) }) { p ->
            reloadProjects(); rpc(IdeEvent.Project(ProjectAction.Created, p.name))
            openProject(p, announce = false); onDone(p)
        }
    }

    fun openProject(p: Project, announce: Boolean = true) {
        guardUnsaved("Open \"${p.name}\"") { doOpenProject(p, announce) }
    }

    private fun doOpenProject(p: Project, announce: Boolean) {
        val switching = current != null && current?.id != p.id
        if (current?.id == p.id) return
        tabs.clear(); active = -1; expanded = emptySet(); find.visible = false
        current = p
        term.attach(p)
        files = ProjectFiles(c.projects.dir(p))
        viewModelScope.launch(Dispatchers.IO) { c.projects.touch(p.id); }
        refreshTree()
        if (announce) rpc(IdeEvent.Project(if (switching) ProjectAction.Switched else ProjectAction.Opened, p.name))
        reloadProjectsSoon()
    }

    /** Opens a BotForge project (and optionally one of its files) in the editor. The portal calls this for "Edit files". */
    fun openBotProject(id: String, rel: String?, announce: Boolean = true) {
        viewModelScope.launch {
            val p = withContext(Dispatchers.IO) { c.projects.list().firstOrNull { it.id == id } }
            if (p == null) { toast("Project not found"); return@launch }
            reloadProjects()
            openProject(p, announce)
            if (rel != null && current?.id == p.id) {
                val f = File(c.projects.dir(p), rel)
                if (f.isFile) openFile(f)
            }
        }
    }

    private fun reloadProjectsSoon() { viewModelScope.launch { delay(300); reloadProjects() } }

    fun renameProject(p: Project, name: String) = io("Renaming", { c.projects.rename(p.id, name) }) {
        if (current?.id == p.id) current = p.copy(name = name.trim())
        reloadProjects()
    }

    fun deleteProject(p: Project) {
        val doDelete = {
            io("Deleting", { c.projects.delete(p.id) }) { reloadProjects() }
        }
        if (current?.id == p.id) { tabs.clear(); active = -1; current = null; files = null; tree = emptyList(); term.attach(null) }
        doDelete()
    }

    fun importZip(uri: Uri, name: String) = io("Importing", { c.projects.importZip(uri, name) }) { p ->
        reloadProjects(); rpc(IdeEvent.Project(ProjectAction.Imported, p.name)); toast("Imported ${p.name}")
    }

    fun importFolder(uri: Uri) = io("Importing", { c.projects.importFolder(uri) }) { p ->
        reloadProjects(); rpc(IdeEvent.Project(ProjectAction.Imported, p.name)); toast("Imported ${p.name}")
    }

    fun exportZip(p: Project, uri: Uri) = io("Exporting", { c.projects.exportZip(p, uri) }) { n ->
        rpc(IdeEvent.Project(ProjectAction.Exported, p.name)); toast("Exported $n files (node_modules skipped)")
    }

    fun exportFolder(p: Project, uri: Uri) = io("Exporting", { c.projects.exportFolder(p, uri) }) { n ->
        rpc(IdeEvent.Project(ProjectAction.Exported, p.name)); toast("Exported $n files (node_modules skipped)")
    }

    fun cloneInto(url: String, name: String, onDone: (Project) -> Unit) {
        val job = "git-clone"
        rpc(IdeEvent.JobStarted(job, JobKind.GitClone))
        var ok = false
        io("Cloning", {
            val p = c.projects.createEmpty(name)
            try { c.git.clone(url, c.projects.dir(p)) { _, pct -> viewModelScope.launch { if (busy != null) busy = "Cloning… $pct%" } }; ok = true; p }
            catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { c.projects.delete(p.id); throw e }
        }, { p -> reloadProjects(); openProject(p, announce = false); rpc(IdeEvent.JobFinished(job, true)); onDone(p) })
        viewModelScope.launch { delay(100); while (busy != null) delay(200); if (!ok) rpc(IdeEvent.JobFinished(job, false)) }
    }

    // ---- unsaved handling -------------------------------------------------------------------------------------

    fun guardUnsaved(title: String, proceed: () -> Unit) {
        if (tabs.any { it.dirty }) unsavedPrompt = UnsavedPrompt(title, proceed) else proceed()
    }

    fun resolveUnsaved(save: Boolean?) {
        val p = unsavedPrompt ?: return
        unsavedPrompt = null
        when (save) {
            null -> {}
            true -> viewModelScope.launch { saveAllNow(); p.proceed() }
            false -> p.proceed()
        }
    }

    // ---- file tree --------------------------------------------------------------------------------------------

    fun refreshTree() {
        val f = files ?: return
        val exp = expanded; val hidden = c.settings.showHiddenFiles
        viewModelScope.launch { tree = withContext(Dispatchers.IO) { f.flatten(exp, hidden) } }
    }

    fun toggleFolder(row: TreeRow) {
        val f = files ?: return
        val r = f.rel(row.file)
        expanded = if (r in expanded) expanded - r else expanded + r
        refreshTree()
    }

    fun createFile(parent: File, name: String, content: String = "") {
        val f = files ?: return
        io("Creating file", { f.createFile(parent, name).also { if (content.isNotEmpty()) it.writeText(content) } }) { file ->
            generateSequence(file.parentFile) { it.parentFile }.takeWhile { it != f.root }.forEach { expanded = expanded + f.rel(it) }
            refreshTree(); rpc(IdeEvent.File(FileAction.Created, file.name, Language.fromFileName(file.name)))
            openFile(file)
        }
    }

    fun createFolder(parent: File, name: String) {
        val f = files ?: return
        io("Creating folder", { f.createFolder(parent, name) }) { dir ->
            if (parent != f.root) expanded = expanded + f.rel(parent)
            expanded = expanded + f.rel(dir)
            refreshTree(); rpc(IdeEvent.File(FileAction.Created, dir.name, isFolder = true))
        }
    }

    fun rename(target: File, newName: String) {
        val f = files ?: return
        io("Renaming", { f.rename(target, newName) }) { dest ->
            remapTabs(target, dest); refreshTree()
            rpc(IdeEvent.File(FileAction.Renamed, dest.name, Language.fromFileName(dest.name), isFolder = dest.isDirectory))
        }
    }

    fun move(target: File, dest: File) {
        val f = files ?: return
        io("Moving", { f.move(target, dest) }) { moved ->
            remapTabs(target, moved); refreshTree()
            rpc(IdeEvent.File(FileAction.Renamed, moved.name, Language.fromFileName(moved.name), isFolder = moved.isDirectory))
        }
    }

    fun delete(target: File) {
        val f = files ?: return
        val isDir = target.isDirectory
        io("Deleting", { f.delete(target) }) {
            val base = target.canonicalPath
            tabs.filter { it.file.canonicalPath == base || it.file.canonicalPath.startsWith(base + File.separator) }.toList().forEach { t ->
                val i = tabs.indexOf(t); tabs.remove(t); if (active >= i) active = (active - 1).coerceAtLeast(if (tabs.isEmpty()) -1 else 0)
            }
            if (tabs.isEmpty()) active = -1
            refreshTree(); rpc(IdeEvent.File(FileAction.Deleted, target.name, isFolder = isDir))
        }
    }

    fun duplicate(target: File) {
        val f = files ?: return
        io("Duplicating", { f.duplicate(target) }) { refreshTree() }
    }

    /** Extracts an archive straight into [dest] (default: the folder it sits in), with no extra root folder. */
    fun extract(archive: File, destDir: File? = null) {
        val f = files ?: return
        val dest = destDir ?: archive.parentFile ?: f.root
        io("Extracting ${archive.name}", { Archives.extract(f, archive, dest) }) { r ->
            if (dest != f.root) expanded = expanded + f.rel(dest)
            refreshTree(); toast("Extracted ${r.files} file(s)" + if (r.folders > 0) " and ${r.folders} folder(s)" else "")
        }
    }

    /** Zips [target] next to itself; a folder's contents go in directly, without a root folder. */
    fun compress(target: File) {
        val f = files ?: return
        io("Compressing", {
            val dir = if (target == f.root) f.root else target.parentFile ?: f.root
            val base = if (target == f.root) (projectSafeName() ?: "project") else target.nameWithoutExtension.ifEmpty { target.name }
            val out = f.freeName(dir, "$base.zip")
            Archives.zip(f, listOf(target), out); out
        }) { out -> refreshTree(); toast("Created ${out.name}") }
    }

    fun copyTo(target: File, dest: File) {
        val f = files ?: return
        io("Copying", { f.copyTo(target, dest) }) { if (dest != f.root) expanded = expanded + f.rel(dest); refreshTree(); toast("Copied to ${if (dest == f.root) "project root" else f.rel(dest)}") }
    }

    fun setExecutable(target: File, on: Boolean) {
        io("Changing permissions", { Archives.setExecutable(target, on) }) { toast(if (on) "Marked executable" else "Executable flag removed") }
    }

    fun fileInfo(target: File): Archives.Info? = files?.let { Archives.info(it, target) }

    private fun projectSafeName(): String? = current?.name?.trim()?.replace(Regex("[\\\\/:*?\"<>|]"), "_")?.takeIf { it.isNotEmpty() }

    /** Copies files picked from the phone into [dir] without overwriting anything. */
    fun addFiles(uris: List<Uri>, dir: File) {
        val f = files ?: return
        if (uris.isEmpty()) return
        io("Adding files", {
            val app = getApplication<Application>()
            uris.forEach { uri ->
                val picked = androidx.documentfile.provider.DocumentFile.fromSingleUri(app, uri)?.name
                val name = File(picked ?: "file").name.takeUnless { it == "." || it == ".." } ?: "file"
                val target = f.freeName(dir, name)
                if (!f.inside(target)) throw IdeException("Outside the project")
                (app.contentResolver.openInputStream(uri) ?: throw IdeException("Could not read $name"))
                    .use { input -> target.outputStream().use { input.copyTo(it) } }
            }
        }) { if (dir != f.root) expanded = expanded + f.rel(dir); refreshTree(); toast("Added ${uris.size} file(s)") }
    }

    fun folders(): List<File> = files?.folders().orEmpty()

    private fun remapTabs(old: File, new: File) {
        val f = files ?: return
        val oldPath = old.path
        val replaced = tabs.map { t ->
            if (t.file.path == oldPath || t.file.path.startsWith(oldPath + File.separator)) {
                val nf = File(new, t.file.path.removePrefix(oldPath).trimStart(File.separatorChar)).let { if (t.file.path == oldPath) new else it }
                val o = OpenFile(nf, f.rel(nf), t.value.text, t.language).also { n -> n.value = t.value; n.savedText = t.savedText; n.dirty = t.dirty }
                o
            } else t
        }
        val a = active
        tabs.clear(); tabs.addAll(replaced); active = a
    }

    // ---- tabs & editing ---------------------------------------------------------------------------------------

    fun openFile(file: File) {
        val f = files ?: return
        val existing = tabs.indexOfFirst { it.file.path == file.path }
        if (existing >= 0) { switchTab(existing); return }
        if (tabs.size >= MAX_OPEN_FILES) { toast(LIMIT_MESSAGE); return }
        viewModelScope.launch {
            when (val r = withContext(Dispatchers.IO) { ProjectFiles.read(file) }) {
                is ReadResult.Refused -> toast("${file.name}: ${r.reason}")
                is ReadResult.Ok -> {
                    val of = OpenFile(file, f.rel(file), r.text.replace("\r\n", "\n"), Language.fromFileName(file.name))
                    tabs.add(of); active = tabs.lastIndex
                    rpc(IdeEvent.File(FileAction.Opened, file.name, of.language))
                }
            }
        }
    }

    /** Opens several files as tabs, in the order picked, and shows the last one. */
    fun openFiles(picked: List<File>) {
        val f = files ?: return
        viewModelScope.launch {
            for (file in picked) {
                if (tabs.any { it.file.path == file.path }) continue
                if (tabs.size >= MAX_OPEN_FILES) { toast(LIMIT_MESSAGE); break }
                when (val r = withContext(Dispatchers.IO) { ProjectFiles.read(file) }) {
                    is ReadResult.Refused -> toast("${file.name}: ${r.reason}")
                    is ReadResult.Ok -> tabs.add(OpenFile(file, f.rel(file), r.text.replace("\r\n", "\n"), Language.fromFileName(file.name)))
                }
            }
            val last = tabs.indexOfFirst { it.file.path == picked.lastOrNull()?.path }
            if (last >= 0) switchTab(last)
        }
    }

    /** Opens a file that lives outside the project (a remote GitHub draft). The editor needs an open project to be shown. */
    fun openExternal(file: File, label: String, text: String, line: Int = 0): Boolean {
        if (current == null) { toast("Open a project first: the editor needs one."); return false }
        val existing = tabs.indexOfFirst { it.file.path == file.path }
        if (existing >= 0) { switchTab(existing); return true }
        if (tabs.size >= MAX_OPEN_FILES) { toast(LIMIT_MESSAGE); return false }
        val clean = text.replace("\r\n", "\n")
        val of = OpenFile(file, label, clean, Language.fromFileName(file.name))
        if (line > 1) {
            var off = 0; var n = 1
            while (n < line) { val i = clean.indexOf('\n', off); if (i < 0) break; off = i + 1; n++ }
            of.value = TextFieldValue(clean, TextRange(off)); of.revealTick++
        }
        tabs.add(of); active = tabs.lastIndex
        rpc(IdeEvent.File(FileAction.Opened, file.name, of.language))
        return true
    }

    fun switchTab(i: Int) {
        if (i !in tabs.indices || i == active) return
        active = i
        val of = tabs[i]
        rpc(IdeEvent.File(FileAction.Switched, of.name, of.language))
        if (find.visible) recomputeFind()
    }

    fun requestClose(i: Int) {
        val of = tabs.getOrNull(i) ?: return
        if (of.dirty) closePrompt = of else closeTab(of)
    }

    fun closeTab(of: OpenFile) {
        val i = tabs.indexOf(of); if (i < 0) return
        tabs.removeAt(i)
        active = when { tabs.isEmpty() -> -1; i <= active -> (active - 1).coerceAtLeast(0); else -> active }
        activeFile?.let { rpc(IdeEvent.File(FileAction.Switched, it.name, it.language)) }
    }

    fun resolveClose(save: Boolean?) {
        val of = closePrompt ?: return
        closePrompt = null
        when (save) { null -> {}; true -> viewModelScope.launch { saveNow(of); closeTab(of) }; false -> closeTab(of) }
    }

    fun onEdit(of: OpenFile, new: TextFieldValue) {
        val old = of.value
        if (new.text == old.text) {
            of.value = new
            cursorMoved(new.text, new.selection.start)
            return
        }
        val s = _settings.value
        val oldS = EditState(old.text, old.selection.start, old.selection.end)
        val newS = EditState(new.text, new.selection.start, new.selection.end)
        var result = newS
        if (new.composition == null) {
            val deleted = s.autoClose && new.text.length == old.text.length - 1 && old.selection.collapsed && new.selection.collapsed && new.selection.start == old.selection.start - 1
            result = (if (deleted) EditorEngine.smartBackspace(oldS) else null)
                ?: EditorEngine.onTyped(oldS, newS, of.language, s.indentUnit, s.autoIndent, s.autoClose)
        }
        of.undo.record(oldS, result, SystemClock.elapsedRealtime())
        of.value = if (result === newS) new else TextFieldValue(result.text, TextRange(result.selStart, result.selEnd))
        afterChange(of)
    }

    private fun cursorMoved(text: String, offset: Int) {
        val end = offset.coerceIn(0, text.length)
        var line = 1; var lineStart = 0
        for (i in 0 until end) if (text[i] == '\n') { line++; lineStart = i + 1 }
        rpc(IdeEvent.CursorMoved(line, end - lineStart + 1))
    }

    private fun afterChange(of: OpenFile) {
        of.rev++
        of.dirty = of.value.text != of.savedText
        rpc(IdeEvent.File(FileAction.Edited, of.name, of.language))
        cursorMoved(of.value.text, of.value.selection.start)
        if (find.visible) recomputeFind()
        if (_settings.value.autoSave && of.dirty) {
            autosaveJob?.cancel()
            autosaveJob = viewModelScope.launch { delay(1500); saveNow(of, announce = false) }
        }
    }

    /** Applies a programmatic edit (format, indent, replace…) as one undo step. */
    fun applyEdit(of: OpenFile, s: EditState) {
        of.undo.record(of.state(), s, 0L)
        of.set(s); of.revealTick++
        afterChange(of)
    }

    fun undo(of: OpenFile) { of.undo.undo(of.state())?.let { of.set(it); of.revealTick++; afterChange(of) } }
    fun redo(of: OpenFile) { of.undo.redo(of.state())?.let { of.set(it); of.revealTick++; afterChange(of) } }

    suspend fun saveNow(of: OpenFile, announce: Boolean = true): Boolean {
        val text = of.value.text
        return try {
            withContext(Dispatchers.IO) { ProjectFiles.write(of.file, text) }
            of.savedText = text; of.dirty = of.value.text != text
            if (announce) rpc(IdeEvent.File(FileAction.Saved, of.name, of.language))
            true
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { toast(e.message ?: "Could not save ${of.name}"); false }
    }

    fun save(of: OpenFile) { viewModelScope.launch { if (saveNow(of)) toast("Saved ${of.name}") } }
    private suspend fun saveAllNow() { tabs.filter { it.dirty }.forEach { saveNow(it) } }
    /** Saves every modified tab and returns when the files are written (used before commit & push). */
    suspend fun saveAllBlocking() { saveAllNow() }
    /** Re-reads open tabs (without unsaved edits) whose files were changed on disk, e.g. by a Termux sync. [rels] are project-relative paths. */
    fun reloadFromDisk(rels: Collection<String>) {
        val wanted = rels.map { it.replace('\\', '/') }.toSet()
        viewModelScope.launch {
            for (t in tabs.toList()) {
                if (t.rel !in wanted || t.dirty) continue
                val r = withContext(Dispatchers.IO) { ProjectFiles.read(t.file) }
                if (r is ReadResult.Ok) {
                    val text = r.text.replace("\r\n", "\n")
                    t.savedText = text
                    t.set(EditState(text, t.value.selection.start.coerceAtMost(text.length)))
                    t.rev++; t.dirty = false
                }
            }
            refreshTree()
        }
    }

    fun saveAll() { viewModelScope.launch { val n = tabs.count { it.dirty }; saveAllNow(); if (n > 0) toast("Saved $n file${if (n == 1) "" else "s"}") } }

    fun setLanguage(of: OpenFile, lang: Language) {
        if (of.language == lang) return
        of.language = lang; of.rev++
        rpc(IdeEvent.LanguageChanged(lang)); rpc(IdeEvent.File(FileAction.Switched, of.name, lang))
    }

    fun format(of: OpenFile) {
        val s = _settings.value
        val out = CodeFormatter.format(of.value.text, of.language, s.indentUnit)
        if (out == of.value.text) { toast("Nothing to format"); return }
        applyEdit(of, EditState(out, of.value.selection.start.coerceAtMost(out.length)))
        rpc(IdeEvent.Formatted)
    }

    // ---- find & replace ---------------------------------------------------------------------------------------

    fun openFind(replace: Boolean = false) {
        find.visible = true; find.showReplace = replace
        rpc(IdeEvent.SearchStarted)
        recomputeFind()
    }

    fun closeFind() { find.visible = false }

    fun recomputeFind() {
        val of = activeFile ?: return
        val r = FindEngine.find(of.value.text, FindOptions(find.query, find.caseSensitive, find.regex, find.wholeWord))
        find.matches = r.matches; find.error = r.error
        // keep the current match nearest to the caret
        val caret = of.value.selection.start
        find.index = r.matches.indexOfFirst { it.first >= caret }.let { if (it < 0) 0 else it }.coerceAtMost((r.matches.size - 1).coerceAtLeast(0))
    }

    fun findStep(forward: Boolean) {
        val of = activeFile ?: return
        if (find.matches.isEmpty()) return
        find.index = (find.index + if (forward) 1 else -1 + find.matches.size) % find.matches.size
        val m = find.matches[find.index]
        of.value = of.value.copy(selection = TextRange(m.first, m.last + 1)); of.revealTick++
    }

    private fun opts() = FindOptions(find.query, find.caseSensitive, find.regex, find.wholeWord)

    fun replaceCurrent() {
        val of = activeFile ?: return
        val m = find.matches.getOrNull(find.index) ?: return
        val (text, caret) = FindEngine.replaceOne(of.value.text, m, opts(), find.replacement)
        applyEdit(of, EditState(text, caret)); rpc(IdeEvent.Replaced)
    }

    fun replaceAll() {
        val of = activeFile ?: return
        val (text, n) = FindEngine.replaceAll(of.value.text, opts(), find.replacement)
        if (n == 0) { toast("No matches"); return }
        applyEdit(of, EditState(text, of.value.selection.start.coerceAtMost(text.length)))
        rpc(IdeEvent.Replaced); toast("Replaced $n match${if (n == 1) "" else "es"}")
    }

    // ---- completion -------------------------------------------------------------------------------------------

    fun applySuggestion(of: OpenFile, prefix: String, item: Suggestion) {
        val v = of.value
        val caret = v.selection.start
        val indent = EditorEngine.indentOf(v.text, caret)
        val (text, newCaret) = Completion.apply(v.text, caret, prefix, item, indent)
        applyEdit(of, EditState(text, newCaret))
    }
}
