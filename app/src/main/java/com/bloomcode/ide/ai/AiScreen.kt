package com.bloomcode.ide.ai

import com.bloomcode.ide.ui.components.BloomAlert
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bloomcode.ide.BloomApp
import com.bloomcode.ide.R
import com.bloomcode.ide.data.ProjectFiles
import com.bloomcode.ide.data.ReadResult
import com.bloomcode.ide.editor.Highlighter
import com.bloomcode.ide.editor.Language
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.theme.Bloom
import com.bloomcode.ide.ui.theme.LocalIsDark
import com.bloomcode.ide.ui.theme.syntaxColor
import kotlinx.coroutines.*
import java.io.File

data class Msg(val text: String, val edits: Map<String, String> = emptyMap(), val seen: Map<String, String> = emptyMap(), val notes: Map<String, String> = emptyMap())

/** Replies brought back from the ChatGPT app, ready to review and apply. */
class AiViewModel(app: Application) : AndroidViewModel(app) {
    var chat by mutableStateOf(listOf<Msg>()); private set
    var error by mutableStateOf<String?>(null)
    var notice by mutableStateOf<String?>(null); private set
    var undo by mutableStateOf<Map<File, String?>?>(null); private set
    private var project: String? = null

    init {
        // Older versions saved an OpenAI sign-in or API key. Nothing uses it now, so delete it.
        (app as BloomApp).container.secrets.removeOldChatGptLogin()
    }

    fun bind(ide: IdeViewModel) {
        if (project != ide.current?.id) { project = ide.current?.id; chat = emptyList(); undo = null; error = null; notice = null }
    }

    private suspend fun attempt(block: suspend () -> Unit) {
        try { error = null; block() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "Something went wrong." }
    }

    /** Reads ChatGPT's reply (from the clipboard), finds the files in it and lines them up with the project, ready to apply. */
    fun importReply(ide: IdeViewModel, raw: String) {
        val files = ide.files ?: return
        notice = null; error = null
        if (raw.isBlank() || ProjectBundle.NOTE in raw) { error = "Copy ChatGPT's reply first, then tap Import."; return }
        viewModelScope.launch {
            ide.saveAllBlocking()
            val r = withContext(Dispatchers.IO) { ReplyParser.parse(raw, files, ide.activeFile?.rel) }
            if (r.edits.isEmpty()) {
                chat = chat + Msg(raw.trim())
                error = r.problem ?: "No files found in that reply. Copy ChatGPT's whole answer and try again."
            } else show(r)
        }
    }

    /** Same review step for a zip downloaded from ChatGPT. */
    fun importZip(ide: IdeViewModel, uri: Uri) {
        val files = ide.files ?: return
        notice = null; error = null
        viewModelScope.launch {
            attempt {
                ide.saveAllBlocking()
                val r = withContext(Dispatchers.IO) {
                    val input = getApplication<Application>().contentResolver.openInputStream(uri) ?: error("Could not open that file.")
                    input.use { ZipReply.parse(it, files) }
                }
                check(r.edits.isNotEmpty()) { r.problem.orEmpty() }
                show(r)
            }
        }
    }

    private fun show(r: ReplyParser.Parsed) {
        val text = buildString {
            if (r.prose.isNotBlank()) append(r.prose.trim()).append("\n\n")
            r.edits.forEach { (rel, body) -> append("<<<FILE ").append(rel).append(">>>\n").append(body).append("<<<END>>>\n") }
        }
        chat = chat + Msg(text, r.edits, r.seen, r.notes)
        notice = "Found ${r.edits.size} file${if (r.edits.size == 1) "" else "s"}. Check the notes, then tap Apply." + (r.problem?.let { " $it" } ?: "")
    }

    /** Writes the proposed files into the open project. Refuses anything unsafe or changed since it was read. */
    fun apply(ide: IdeViewModel, m: Msg, only: String? = null) = viewModelScope.launch {
        attempt {
            val files = ide.files ?: return@attempt
            ide.saveAllBlocking()
            val old = withContext(Dispatchers.IO) {
                val picked = if (only == null) m.edits else m.edits.filterKeys { it == only }
                val targets = picked.map { (rel, text) ->
                    val f = File(files.root, rel)
                    check(files.inside(f) && !Secret.containsMatchIn(rel) && rel.split('/').none { it == ".git" || it == ".." }) { "Blocked path: $rel" }
                    val now = if (f.exists()) (ProjectFiles.read(f) as? ReadResult.Ok)?.text ?: error("Cannot edit $rel") else null
                    check(now == null || now == m.seen[rel]) { "$rel changed or was not shared with the AI. Ask again." }
                    Triple(f, now, text)
                }
                targets.forEach { (f, _, text) -> f.parentFile?.mkdirs(); ProjectFiles.write(f, text) }
                targets.associate { it.first to it.second }
            }
            undo = old
            chat = chat.map { if (it === m) it.copy(edits = if (only == null) emptyMap() else it.edits - only) else it }
            ide.reloadFromDisk(old.keys.map { files.rel(it) }); ide.refreshTree()
        }
    }

    fun undoLast(ide: IdeViewModel) = viewModelScope.launch {
        attempt {
            val files = ide.files ?: return@attempt
            val old = undo ?: return@attempt
            ide.saveAllBlocking()
            withContext(Dispatchers.IO) { old.forEach { (f, text) -> if (text == null) f.delete() else ProjectFiles.write(f, text) } }
            undo = null
            ide.reloadFromDisk(old.keys.map { files.rel(it) }); ide.refreshTree()
        }
    }
}

private sealed class Part {
    class Prose(val text: String) : Part()
    /** [edit] = a project file the AI wants to write; otherwise a plain code snippet from the reply. */
    class Code(val path: String, val body: String, val done: Boolean, val edit: Boolean) : Part()
}
private val OpenTag = Regex("<<<FILE (.+?)>>>\\r?\\n")
private val Fence = Regex("```([\\w+#.-]*)[ \\t]*\\r?\\n")
private val FenceAlias = mapOf("kotlin" to "kt", "javascript" to "js", "typescript" to "ts", "python" to "py", "markdown" to "md", "c++" to "cpp", "shell" to "sh", "bash" to "sh")

/** Splits ordinary text into prose and ``` fenced snippets (an unclosed fence is a snippet still streaming). */
private fun fences(text: String, out: MutableList<Part>) {
    var i = 0
    while (true) {
        val m = Fence.find(text, i) ?: break
        if (m.range.first > i) out += Part.Prose(text.substring(i, m.range.first))
        val tag = m.groupValues[1].lowercase()
        val name = "snippet." + (FenceAlias[tag] ?: tag.ifEmpty { "txt" })
        val start = m.range.last + 1
        val end = text.indexOf("```", start)
        if (end < 0) { out += Part.Code(name, text.substring(start), false, false); return }
        out += Part.Code(name, text.substring(start, end).trimEnd(), true, false)
        i = end + 3
    }
    if (i < text.length) out += Part.Prose(text.substring(i))
}

/** Splits a reply into prose, snippets and file blocks (including one that is still streaming). */
private fun parts(text: String): List<Part> {
    val out = mutableListOf<Part>()
    var i = 0
    while (true) {
        val m = OpenTag.find(text, i) ?: break
        if (m.range.first > i) fences(text.substring(i, m.range.first), out)
        val start = m.range.last + 1
        val end = text.indexOf("<<<END>>>", start)
        val path = m.groupValues[1].trim()
        if (end < 0) { out += Part.Code(path, text.substring(start), false, true); i = text.length; break }
        out += Part.Code(path, text.substring(start, end).trimEnd(), true, true)
        i = end + "<<<END>>>".length
    }
    if (i < text.length) fences(text.substring(i), out)
    return out.filter { it !is Part.Prose || it.text.isNotBlank() }
}

private const val PREVIEW_LINES = 10

@Composable
private fun CodeCard(p: Part.Code, note: String?, canApply: Boolean, canOpen: Boolean, onApply: () -> Unit, onOpen: () -> Unit) {
    val context = LocalContext.current
    val dark = LocalIsDark.current
    val lang = remember(p.path) { Language.fromFileName(p.path.substringAfterLast('/')) }
    var expanded by remember { mutableStateOf(false) }
    var wrap by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    val lineCount = remember(p.body) { p.body.count { it == '\n' } + 1 }
    val collapsible = p.done && lineCount > PREVIEW_LINES + 2

    // Colours come from BloomCode's own editor highlighter, only once the block is complete.
    val styled = remember(p.body, lang, dark, p.done) {
        if (!p.done || !lang.highlighted) AnnotatedString(p.body) else {
            val spans = Highlighter.highlight(p.body, lang)
            buildAnnotatedString {
                append(p.body)
                for (s in spans) if (s.end <= p.body.length && s.start < s.end) addStyle(SpanStyle(color = syntaxColor(s.kind, dark)), s.start, s.end)
            }
        }
    }
    val shown = remember(styled, expanded, collapsible, p.done) {
        when {
            !p.done -> AnnotatedString(p.body.split('\n').takeLast(8).joinToString("\n"))   // live tail while it types
            collapsible && !expanded -> {
                var cut = 0
                repeat(PREVIEW_LINES) { cut = styled.text.indexOf('\n', cut) + 1 }
                styled.subSequence(0, (cut - 1).coerceAtLeast(0))
            }
            else -> styled
        }
    }
    val pad = PaddingValues(horizontal = 10.dp)
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Bloom.colors.editorBg, border = BorderStroke(1.dp, Bloom.colors.divider)) {
        Column {
            Row(Modifier.fillMaxWidth().background(Bloom.colors.tile).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(if (p.edit) p.path else lang.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (p.done) "${lang.label} · $lineCount lines" else "Writing… $lineCount lines", style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
                    if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = if (note.contains("⚠")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
                if (p.done) TextButton({
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("code", p.body)); copied = true
                }, contentPadding = pad) { Text(if (copied) "Copied" else "Copy") }
            }
            if (!p.done) LinearProgressIndicator(Modifier.fillMaxWidth())
            SelectionContainer {
                Text(
                    shown, Modifier.padding(12.dp).then(if (wrap) Modifier else Modifier.horizontalScroll(rememberScrollState())),
                    color = MaterialTheme.colorScheme.onSurface, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp, softWrap = wrap,
                )
            }
            if (p.done) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (collapsible) TextButton({ expanded = !expanded }, contentPadding = pad) { Text(if (expanded) "Collapse" else "Show all $lineCount lines") }
                TextButton({ wrap = !wrap }, contentPadding = pad) { Text(if (wrap) "No wrap" else "Wrap") }
                TextButton({
                    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, p.body) }
                    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }, contentPadding = pad) { Text("Share") }
                if (canOpen) TextButton(onOpen, contentPadding = pad) { Text("Open in editor") }
                if (canApply) Button(onApply, contentPadding = pad) { Text("Apply") }
            }
        }
    }
}

@Composable
fun AiScreen(ide: IdeViewModel, onDismiss: () -> Unit, ai: AiViewModel = viewModel()) {
    LaunchedEffect(ide.current?.id) { ai.bind(ide) }
    val pendingReply = HandoffBus.pending
    LaunchedEffect(pendingReply) {
        if (pendingReply != null) { ai.importReply(ide, pendingReply); HandoffBus.pending = null; HandoffBus.openRequested = false }
    }
    var askOverlay by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf<PickerState?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) ai.importZip(ide, uri) }
    fun pickZip() = zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
    val zipWanted = HandoffBus.pickZip
    LaunchedEffect(zipWanted) {
        if (zipWanted) { HandoffBus.pickZip = false; HandoffBus.openRequested = false; ai.bind(ide); pickZip() }
    }
    LaunchedEffect(ai.chat.size) { if (ai.chat.isNotEmpty()) list.animateScrollToItem(ai.chat.lastIndex) }

    /** Saves first so the zip has the latest edits, then either floats the logo over ChatGPT or picks files right here. */
    fun openChatGpt(overlay: Boolean) {
        val root = ide.files?.root ?: return
        if (!ProjectBundle.installed(context)) { ai.error = "Install the ChatGPT app first."; return }
        scope.launch {
            ide.saveAllBlocking()
            ai.error = null
            if (overlay) { HandoffService.start(context, root, ide.activeFile?.rel); ProjectBundle.open(context) }
            else picker = PickerState(root, ide.activeFile?.rel)
        }
    }

    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.bloom_logo), null, Modifier.size(40.dp).clip(CircleShape))
                    Spacer(Modifier.width(10.dp))
                    Text(if (picker == null) "Code with AI" else "Attach files", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton({ if (picker == null) onDismiss() else picker = null }) { Text(if (picker == null) "Close" else "Back") }
                }
                val p = picker
                if (p != null) {
                    BackHandler { picker = null }
                    FilePicker(p, onSent = { picker = null }, Modifier.verticalScroll(rememberScrollState()))
                    return@Column
                }
                ai.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                ai.notice?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
                if (ai.chat.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Image(painterResource(R.drawable.logo_chatgpt), "ChatGPT", Modifier.size(128.dp).clip(CircleShape))
                        Text("Your project, in ChatGPT", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "1. Open ChatGPT\n2. Tap the BloomCode logo and attach files\n3. Download its zip and tap Import zip",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Start,
                        )
                        Text("No sign-in. No API key.", style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
                    }
                } else LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(ai.chat) { m ->
                        Column {
                            Text("ChatGPT", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            parts(m.text).forEach { part ->
                                when (part) {
                                    is Part.Prose -> SelectionContainer { Text(part.text.trim()) }
                                    is Part.Code -> CodeCard(
                                        part,
                                        note = if (!part.edit) null else if (m.edits.containsKey(part.path)) m.notes[part.path] else if (m.notes.containsKey(part.path)) "Applied" else null,
                                        canApply = part.edit && m.edits.containsKey(part.path),
                                        canOpen = part.edit && ide.files?.let { f -> File(f.root, part.path).let { x -> f.inside(x) && x.isFile } } == true,
                                        onApply = { ai.apply(ide, m, part.path) },
                                        onOpen = { ide.files?.let { f -> ide.openFile(File(f.root, part.path)); onDismiss() } },
                                    )
                                }
                            }
                            if (m.edits.isNotEmpty()) Button({ ai.apply(ide, m) }) { Text("Apply changes to ${m.edits.keys.joinToString()}") }
                        }
                    }
                }
                if (ai.undo != null) TextButton({ ai.undoLast(ide) }) { Text("Undo last apply") }
                Button({ if (Settings.canDrawOverlays(context)) openChatGpt(true) else askOverlay = true }, Modifier.fillMaxWidth().height(52.dp)) { Text("Open ChatGPT") }
                OutlinedButton({ pickZip() }, Modifier.fillMaxWidth()) { Text("Import zip") }
                TextButton({
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    ai.importReply(ide, cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty())
                }, Modifier.fillMaxWidth()) { Text("Import copied text") }
                if (askOverlay) BloomAlert(
                    onDismissRequest = { askOverlay = false },
                    title = { Text("Float BloomCode over ChatGPT?") },
                    text = { Text("Allow “Display over other apps”, then tap Open ChatGPT again. Or pick your files here without it.") },
                    confirmButton = { TextButton({ askOverlay = false; context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))) }) { Text("Allow") } },
                    dismissButton = { TextButton({ askOverlay = false; openChatGpt(false) }) { Text("Pick files here") } },
                )
            }
        }
    }
}
