package com.bloomcode.ide.hub

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import com.bloomcode.ide.BloomApp
import com.bloomcode.ide.rpc.HubAction
import com.bloomcode.ide.rpc.IdeEvent
import com.bloomcode.ide.rpc.RpcManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** State for the Hub's repo-scoped tools: Actions, Pages, Releases, Secrets, plus cross-repo search and the offline queue. */
class ToolsViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as BloomApp).container
    private fun token() = c.secrets.gitToken()
    private fun rpc(a: HubAction) = RpcManager.post(IdeEvent.Hub(a))

    /** The repository ("owner/name") the Actions, Pages, Releases and Secrets tabs work on. */
    var repo by mutableStateOf<String?>(null); private set
    var error by mutableStateOf<String?>(null)
    var info by mutableStateOf<String?>(null)
    var loading by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set

    private fun <T> io(spin: Boolean = true, forRepo: String? = repo, block: () -> T, ok: (T) -> Unit = {}) {
        if (spin) loading = true
        error = null
        viewModelScope.launch {
            try {
                val r = withContext(Dispatchers.IO) { block() }
                if (forRepo == null || forRepo == repo) ok(r)   // ignore answers for a repo the user already left
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { if (forRepo == null || forRepo == repo) error = GhHttp.friendly(e)
            } finally { if (spin) loading = false }
        }
    }

    private fun <T> action(block: () -> T, ok: (T) -> Unit = {}) {
        busy = true; error = null; info = null
        val forRepo = repo
        viewModelScope.launch {
            try {
                val r = withContext(Dispatchers.IO) { block() }
                if (forRepo == repo) ok(r)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { error = GhHttp.friendly(e)
            } finally { busy = false }
        }
    }

    private var boundLogin: String? = null
    private var bound = false

    /** Drops the repo, runs, secrets and search results of the previous account when the GitHub account changes or signs out. */
    fun bindAccount(login: String?) {
        val changed = bound && boundLogin != login
        boundLogin = login; bound = true
        if (!changed) return
        selectRepo(null); hits = emptyList(); searched = false
    }

    fun selectRepo(r: String?) {
        repo = r; error = null; info = null
        runs = emptyList(); run = null; jobs = emptyList(); log = null
        pages = null; pagesBuild = ""; secrets = emptyList(); releaseUrl = null
    }

    // ---------------- Actions ----------------
    var runs by mutableStateOf<List<Run>>(emptyList()); private set
    var run by mutableStateOf<Run?>(null); private set
    var jobs by mutableStateOf<List<ActionJob>>(emptyList()); private set
    var log by mutableStateOf<String?>(null); private set
    var logTitle by mutableStateOf(""); private set
    var logLoading by mutableStateOf(false); private set
    var watched by mutableStateOf(c.hubPrefs.watched); private set
    private var pendingRun: Long? = null

    fun openRunLater(id: Long) { pendingRun = id }

    fun loadRuns(silent: Boolean = false) {
        val r = repo ?: return
        io(!silent, r, { GhActions.runs(token(), r, 25) }) { list ->
            runs = list
            run?.let { cur -> list.firstOrNull { it.id == cur.id }?.let { run = it } }
            pendingRun?.let { id -> list.firstOrNull { it.id == id }?.let { openRun(it) }; pendingRun = null }
        }
    }

    fun openRun(r: Run) {
        run = r; jobs = emptyList(); log = null
        refreshJobs(true)
    }

    fun refreshJobs(spin: Boolean = false) {
        val repoName = repo ?: return
        val cur = run ?: return
        io(spin, repoName, { GhActions.jobs(token(), repoName, cur.id) }) { jobs = it }
    }

    fun closeRun() { stopLive(); run = null; jobs = emptyList(); log = null }
    fun closeLog() { stopLive(); log = null; logLoading = false; logLive = false }

    var logLive by mutableStateOf(false); private set
    private var liveJob: kotlinx.coroutines.Job? = null
    private fun stopLive() { liveJob?.cancel(); liveJob = null; logLive = false }

    /** Re-reads a running job's log every few seconds until the job finishes or the viewer closes. Transient errors are skipped. */
    private fun startLive(repoName: String, runId: Long, jobId: Long) {
        stopLive(); logLive = true
        liveJob = viewModelScope.launch {
            var failures = 0
            while (true) {
                delay(4_000)
                if (log == null || repo != repoName) break
                try {
                    val (text, finished) = withContext(Dispatchers.IO) {
                        val t = GhActions.jobLog(token(), repoName, jobId, lenient = true)
                        val done = GhActions.jobs(token(), repoName, runId).firstOrNull { it.id == jobId }?.completed ?: true
                        t to done
                    }
                    if (log == null) break
                    if (text.isNotEmpty()) log = text
                    failures = 0
                    if (finished) break
                } catch (e: CancellationException) { throw e
                } catch (e: Exception) { if (++failures >= 5) break }
            }
            logLive = false
        }
    }

    private fun loadLog(title: String, emptyText: String = "(empty log)", block: () -> String) {
        stopLive()
        logTitle = title; log = ""; logLoading = true; error = null
        val forRepo = repo
        viewModelScope.launch {
            try {
                val text = withContext(Dispatchers.IO) { block() }
                if (forRepo == repo && log != null) log = text.ifEmpty { emptyText }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { error = GhHttp.friendly(e); log = null
            } finally { logLoading = false }
        }
    }

    fun openJobLog(j: ActionJob) {
        val r = repo ?: return
        val live = !j.completed
        loadLog(j.name, if (live) "Waiting for the job to write its first lines…" else "(empty log)") { GhActions.jobLog(token(), r, j.id, lenient = live) }
        val runId = run?.id
        if (live && runId != null) startLive(r, runId, j.id)
    }
    fun openRunLog() { val r = repo ?: return; val cur = run ?: return; loadLog("${cur.name} (all jobs)") { GhActions.runLog(token(), r, cur.id) } }

    fun rerunFailed() {
        val r = repo ?: return; val cur = run ?: return
        action({ GhActions.rerunFailed(token(), r, cur.id) }) {
            info = "Re-running the failed jobs."; rpc(HubAction.RunRerun)
            ActionsTracker.follow(getApplication<Application>(), r, null, cur.id)
            loadRuns(true); refreshJobs()
        }
    }

    fun cancelRun() {
        val r = repo ?: return; val cur = run ?: return
        action({ GhActions.cancel(token(), r, cur.id) }) { info = "Cancel requested."; rpc(HubAction.RunCancelled); loadRuns(true) }
    }

    fun toggleWatch(name: String) {
        val next = watched.toMutableSet().apply { if (!remove(name)) add(name) }
        c.hubPrefs.watched = next; watched = next
        HubWork.sync(getApplication<Application>(), c.hubPrefs)
    }

    // ---------------- Pages ----------------
    var pages by mutableStateOf<PagesInfo?>(null); private set
    var pagesBuild by mutableStateOf(""); private set

    fun loadPages() {
        val r = repo ?: return
        io(true, r, {
            val i = GhPages.get(token(), r)
            val b = if (i.enabled) GhPages.latestBuild(token(), r) else null
            i to (b?.let { if (it.status == "errored" && it.error.isNotEmpty()) "errored: ${it.error}" else it.status } ?: "")
        }) { (i, b) -> pages = i; pagesBuild = b }
    }

    fun enablePages(branch: String, path: String) {
        val r = repo ?: return
        action({ GhPages.enable(token(), r, branch.trim(), path) }) { info = "Pages is enabled. The first build can take a minute."; rpc(HubAction.PagesEnabled); loadPages() }
    }
    fun setCname(domain: String) {
        val r = repo ?: return
        val d = domain.trim().lowercase()
        if (d.isNotEmpty() && !Regex("^([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,}$").matches(d)) { error = "That does not look like a domain name (example: www.example.com)."; return }
        action({ GhPages.setCname(token(), r, d) }) { info = if (d.isEmpty()) "Custom domain removed." else "Custom domain saved. Add the DNS records below, then enforce HTTPS once GitHub issues the certificate."; loadPages() }
    }
    fun setHttps(on: Boolean) {
        val r = repo ?: return
        action({ GhPages.setHttps(token(), r, on) }) { info = if (on) "HTTPS is enforced." else "HTTPS enforcement is off."; loadPages() }
    }
    fun disablePages() {
        val r = repo ?: return
        action({ GhPages.disable(token(), r) }) { info = "Pages is turned off."; rpc(HubAction.PagesDisabled); loadPages() }
    }

    // ---------------- Releases ----------------
    var releaseUrl by mutableStateOf<String?>(null); private set

    fun createRelease(tag: String, name: String, notes: String, auto: Boolean, prerelease: Boolean, target: String) {
        val r = repo ?: return
        if (tag.isBlank() || tag.any { it.isWhitespace() }) { error = "Write a tag name without spaces (for example v1.2.0)."; return }
        releaseUrl = null
        action({ GhMisc.createRelease(token(), r, tag.trim(), name.trim(), notes, auto, prerelease, target.trim()) }) { releaseUrl = it; info = "Release created."; rpc(HubAction.ReleaseCreated) }
    }

    // ---------------- Secrets ----------------
    var secrets by mutableStateOf<List<String>>(emptyList()); private set

    fun loadSecrets() {
        val r = repo ?: return
        io(true, r, { GhMisc.listSecrets(token(), r) }) { secrets = it }
    }
    fun saveSecret(name: String, value: String) {
        val r = repo ?: return
        action({ GhMisc.putSecret(token(), r, name.trim(), value) }) { info = "Secret ${name.trim()} saved (encrypted on this device before upload)."; rpc(HubAction.SecretSaved); loadSecrets() }
    }
    fun deleteSecret(name: String) {
        val r = repo ?: return
        action({ GhMisc.deleteSecret(token(), r, name) }) { info = "Secret $name deleted."; rpc(HubAction.SecretDeleted); loadSecrets() }
    }

    // ---------------- Search ----------------
    var hits by mutableStateOf<List<SearchHit>>(emptyList()); private set
    var searched by mutableStateOf(false); private set
    var searching by mutableStateOf(false); private set

    fun search(term: String) {
        if (term.isBlank()) return
        searching = true; error = null
        viewModelScope.launch {
            try {
                hits = withContext(Dispatchers.IO) { GhMisc.searchCode(token(), c.secrets.githubLogin(), term) }
                searched = true
                rpc(HubAction.Searched)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { error = GhHttp.friendly(e)
            } finally { searching = false }
        }
    }

    // ---------------- Offline queue + notification switches ----------------
    var queue by mutableStateOf(c.offlineQueue.list()); private set
    fun refreshQueue() { queue = c.offlineQueue.list() }

    /** Sends every queued commit that stopped on a conflict or error once more (after the user fixed the cause). */
    fun retryQueue() {
        c.offlineQueue.list().filter { it.state != "pending" }.forEach { c.offlineQueue.replace(it.with("pending", "")) }
        QueueWork.enqueue(getApplication<Application>()); refreshQueue()
    }
    fun discardQueued(id: String) { c.offlineQueue.remove(id); refreshQueue() }

    var notifyActions by mutableStateOf(c.hubPrefs.notifyActions); private set
    var notifyGit by mutableStateOf(c.hubPrefs.notifyGit); private set
    var notifyBot by mutableStateOf(c.hubPrefs.notifyBot); private set
    fun changeNotifyActions(on: Boolean) { c.hubPrefs.notifyActions = on; notifyActions = on; HubWork.sync(getApplication<Application>(), c.hubPrefs) }
    fun changeNotifyGit(on: Boolean) { c.hubPrefs.notifyGit = on; notifyGit = on }
    fun changeNotifyBot(on: Boolean) { c.hubPrefs.notifyBot = on; notifyBot = on }
}
