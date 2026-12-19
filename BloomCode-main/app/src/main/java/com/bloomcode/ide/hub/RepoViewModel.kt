package com.bloomcode.ide.hub

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bloomcode.ide.BloomApp
import com.bloomcode.ide.rpc.HubAction
import com.bloomcode.ide.rpc.IdeEvent
import com.bloomcode.ide.rpc.RpcManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Repo browser and remote editing state for the Hub > Repos tab. */
class RepoViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as BloomApp).container
    val drafts = c.remoteDrafts

    var repos by mutableStateOf<List<Repo>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null)

    var repo by mutableStateOf<Repo?>(null); private set
    var branch by mutableStateOf(""); private set
    var branches by mutableStateOf<List<String>>(emptyList()); private set
    var path by mutableStateOf(""); private set
    var entries by mutableStateOf<List<Entry>>(emptyList()); private set

    var changes by mutableStateOf<List<Draft>>(emptyList()); private set
    val deselected = mutableStateListOf<String>()
    var committing by mutableStateOf(false); private set
    var blocked by mutableStateOf<SecretBlockedException?>(null)
    var commitResult by mutableStateOf<String?>(null)
    var guardOn by mutableStateOf(c.hubPrefs.guardEnabled); private set
    /** Commits of the open repo that are waiting in the offline queue. */
    var queuedCount by mutableStateOf(0); private set

    private var boundLogin: String? = null
    private var bound = false

    /** Called with the signed-in GitHub login. When the account changes (or signs out) the cached repos of the old one are dropped. */
    fun bindAccount(login: String?) {
        val changed = bound && boundLogin != login
        boundLogin = login; bound = true
        if (!changed) return
        repos = emptyList(); closeRepo(); branches = emptyList(); changes = emptyList(); deselected.clear(); error = null
        if (login != null) loadRepos()
    }

    fun setGuard(on: Boolean) { c.hubPrefs.guardEnabled = on; guardOn = on }

    private fun token() = c.secrets.gitToken()

    private fun <T> io(spin: Boolean = true, block: () -> T, ok: (T) -> Unit = {}) {
        if (spin) loading = true
        error = null
        viewModelScope.launch {
            try { ok(withContext(Dispatchers.IO) { block() }) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = GhHttp.friendly(e) }
            finally { if (spin) loading = false }
        }
    }

    fun loadRepos() = io(block = { GhRepos.listRepos(token()) }) { repos = it }

    fun openRepo(r: Repo) {
        repo = r; branch = r.defaultBranch; path = ""; entries = emptyList(); branches = listOf(r.defaultBranch)
        refreshChanges()
        io(false, { GhRepos.branches(token(), r.fullName, r.defaultBranch) }) { branches = it }
        loadDir("")
    }

    fun closeRepo() { repo = null; entries = emptyList(); path = ""; error = null }

    fun loadDir(p: String) {
        val r = repo ?: return
        io(block = { GhRepos.listDir(token(), r.fullName, p, branch) }) { path = p; entries = it }
    }

    fun up() { if (path.isNotEmpty()) loadDir(path.substringBeforeLast('/', "")) }

    fun switchBranch(b: String) { branch = b; loadDir(path) }

    /** Fetches [p], writes the draft and hands the file to the editor. [line] is 1-based, 0 = top. */
    fun openFile(p: String, line: Int, show: (File, String, String, Int) -> Unit) {
        val r = repo ?: return
        io(block = {
            val existing = drafts.get(r.fullName, p)
            val remote = if (existing != null && existing.op != "edit") null else GhRepos.getFile(token(), r.fullName, p, branch)
            val f = if (remote != null) drafts.open(r.fullName, p, branch, remote) else drafts.draftFile(r.fullName, p)
            Triple(f, "remote:${r.fullName}/$p", f.readText())
        }) { (f, label, text) -> show(f, label, text, line) }
    }

    fun newFile(p: String) {
        val r = repo ?: return
        try { drafts.newFile(r.fullName, p.trim().trim('/'), branch, "") ; refreshChanges() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = GhHttp.friendly(e) }
    }

    fun deleteFile(e: Entry) {
        val r = repo ?: return
        drafts.markDelete(r.fullName, e.path, branch, e.sha); refreshChanges()
        entries = entries.filter { it.path != e.path }
    }

    fun renameFile(e: Entry, newPath: String) {
        val r = repo ?: return
        io(block = {
            val np = newPath.trim().trim('/')
            val src = GhRepos.getFile(token(), r.fullName, e.path, branch)
            drafts.newFile(r.fullName, np, branch, src.text)
            drafts.markDelete(r.fullName, e.path, branch, src.sha)
        }) { refreshChanges(); loadDir(path) }
    }

    fun discard(d: Draft) { drafts.discard(d.repo, d.path); refreshChanges() }

    fun refreshChanges() {
        val r = repo ?: run { changes = emptyList(); queuedCount = 0; return }
        val queued = c.offlineQueue.pendingPaths(r.fullName)
        queuedCount = c.offlineQueue.list().count { it.repo == r.fullName }
        changes = drafts.changed(r.fullName).filter { it.path !in queued }
        deselected.retainAll(changes.map { it.path }.toSet())
    }

    fun addToGitignore(path: String) {
        val r = repo ?: return
        io(false, {
            val ex = try { GhRepos.getFile(token(), r.fullName, ".gitignore", branch) } catch (e: GhException) { if (e.code == 404) null else throw e }
            val line = path.trim()
            if (ex == null) drafts.newFile(r.fullName, ".gitignore", branch, line + "\n")
            else { val f = drafts.open(r.fullName, ".gitignore", branch, ex); val t = f.readText(); if (t.lines().none { it.trim() == line }) f.appendText((if (t.isNotEmpty() && !t.endsWith("\n")) "\n" else "") + line + "\n") }
            Unit
        }) { if (!deselected.contains(path)) deselected.add(path); blocked = null; refreshChanges() }
    }

    private var last: List<Any?>? = null
    fun rememberCommit(message: String, target: String, newBranch: String?, openPr: Boolean) { last = listOf(message, target, newBranch, openPr) }
    /** Repeats the last commit once with the secret guard skipped. */
    fun commitAnyway() {
        val l = last ?: return
        commit(l[0] as String, l[1] as String, l[2] as String?, l[3] as Boolean, true)
    }

    fun toggle(path: String) { if (!deselected.remove(path)) deselected.add(path) }

    /**
     * Commits the selected drafts to [target]. With [newBranch] the branch is created from [target] first and, if
     * [openPr], a pull request back into [target] is opened. [override] skips the secret guard for this commit only.
     */
    fun commit(message: String, target: String, newBranch: String?, openPr: Boolean, override: Boolean) {
        val r = repo ?: return
        val sel = changes.filter { it.path !in deselected }
        if (sel.isEmpty()) { error = "Select at least one file."; return }
        if (message.isBlank()) { error = "Write a commit message."; return }
        if (newBranch != null && !Regex("^[A-Za-z0-9._/-]+$").matches(newBranch)) { error = "Branch names can use letters, numbers, . _ - and /"; return }
        committing = true; error = null; commitResult = null
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val files = sel.map { d -> PendingFile(d.path, d.op, d.sha, if (d.op == "delete") null else drafts.text(d).toByteArray(Charsets.UTF_8)) }
                    // The guard runs BEFORE anything is sent or queued, so a blocked commit can never reach GitHub or the offline queue.
                    if (guardOn && !override) {
                        val found = files.flatMap { f -> f.content?.let { SecretGuard.scanBytes(f.path, it) } ?: emptyList() }
                        if (found.isNotEmpty()) throw SecretBlockedException(found)
                    }
                    try {
                        val out = CommitRunner.execute(token(), r.fullName, target, newBranch, openPr, message, files)
                        sel.forEach { drafts.markCommitted(it, out.shas[it.path].orEmpty(), out.dest) }
                        ActionsTracker.follow(getApplication<Application>(), r.fullName, out.dest)
                        RpcManager.post(IdeEvent.Hub(if (!out.prUrl.isNullOrEmpty()) HubAction.PullRequestOpened else HubAction.Committed))
                        out.summary
                    } catch (e: OfflineException) {
                        c.offlineQueue.add(QueuedCommit(
                            java.util.UUID.randomUUID().toString(), r.fullName, target, newBranch, openPr, message.trim(),
                            files.map { QueuedFile(it.path, it.op, it.sha, it.content?.let { b -> android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP) }) }, "pending", ""))
                        QueueWork.enqueue(getApplication<Application>())
                        "You are offline. The commit is saved in the queue and is sent automatically when a connection is back."
                    }
                }
                commitResult = result
            } catch (e: CancellationException) { throw e
            } catch (e: SecretBlockedException) {
                blocked = e
                HubNotifier.git(getApplication<Application>(), "Commit blocked", "Possible secrets in: " + e.findings.map { it.file }.distinct().take(3).joinToString(", "), "commit-blocked", "repos")
            } catch (e: ConflictException) { error = e.message + " Discard the draft and reopen the file to get the latest version, then redo your edit."
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = GhHttp.friendly(e)
            } finally { committing = false; refreshChanges() }
        }
    }

    /** Opens a code-search hit: makes its repo current, fetches the file and puts the caret on the first line that contains the term. */
    fun openHit(h: SearchHit, show: (File, String, String, Int) -> Unit) {
        loading = true; error = null
        viewModelScope.launch {
            try {
                val r = repos.firstOrNull { it.fullName == h.repo } ?: withContext(Dispatchers.IO) { GhMisc.repoInfo(token(), h.repo) }
                openRepo(r)
                val res = withContext(Dispatchers.IO) {
                    val existing = drafts.get(r.fullName, h.path)
                    val remote = if (existing != null && existing.op != "edit") null else GhRepos.getFile(token(), r.fullName, h.path, r.defaultBranch)
                    val f = if (remote != null) drafts.open(r.fullName, h.path, r.defaultBranch, remote) else drafts.draftFile(r.fullName, h.path)
                    Triple(f, "remote:${r.fullName}/${h.path}", f.readText())
                }
                show(res.first, res.second, res.third, lineOf(res.third, h.term))
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { error = GhHttp.friendly(e)
            } finally { loading = false }
        }
    }

    private fun lineOf(text: String, term: String): Int {
        val word = term.split(Regex("\\s+")).firstOrNull { it.isNotEmpty() && !it.contains(':') } ?: return 0
        val i = text.indexOf(word, ignoreCase = true)
        return if (i < 0) 0 else text.substring(0, i).count { it == '\n' } + 1
    }
}
