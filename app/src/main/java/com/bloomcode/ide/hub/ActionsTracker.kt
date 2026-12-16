package com.bloomcode.ide.hub

import android.content.Context
import android.os.SystemClock
import com.bloomcode.ide.BloomApp
import com.bloomcode.ide.git.GitManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * Follows the workflow run that a push started: an ongoing progress notification (10 s polling), then passed/failed.
 * It lives in the app process, so it is reliable while BloomCode is open; for the background see [WatchWorker].
 */
object ActionsTracker {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val active = ConcurrentHashMap<String, Job>()

    fun millis(iso: String): Long = try { Instant.parse(iso).toEpochMilli() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { 0L }

    /** After a push through [GitManager]: find the repo from the remote URL, then follow. */
    fun followLocal(ctx: Context, git: GitManager, dir: File) {
        scope.launch {
            try {
                val st = git.status(dir)
                val repo = GhMisc.parseRemote(st.remoteUrl) ?: return@launch
                follow(ctx, repo, st.branch?.takeIf { !it.contains(' ') })
            } catch (e: CancellationException) { throw e } catch (e: Exception) { /* status failed: nothing to follow */ }
        }
    }

    /** [runId] follows one known run (re-run); otherwise the newest run on [branch] created from now on. */
    fun follow(ctx: Context, repo: String, branch: String?, runId: Long? = null) {
        val app = ctx.applicationContext
        val key = repo
        active.remove(key)?.cancel()
        val since = System.currentTimeMillis() - 90_000
        active[key] = scope.launch {
            val c = (app as BloomApp).container
            if (!c.hubPrefs.notifyActions) return@launch
            val token = c.secrets.gitToken() ?: return@launch
            var tracked: Long? = runId
            val started = SystemClock.elapsedRealtime()
            var seen = false
            while (SystemClock.elapsedRealtime() - started < 15 * 60_000L) {
                delay(if (seen) 10_000L else 5_000L)
                val known = tracked
                val run: Run? = try {
                    if (known != null) GhActions.run(token, repo, known)
                    else GhActions.runs(token, repo, 10, branch).firstOrNull { millis(it.createdAt) >= since }
                } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
                if (run == null) {
                    // No workflow reacted to this push (or the network dropped): give up quietly after 75 s.
                    if (tracked == null && SystemClock.elapsedRealtime() - started > 75_000L) break
                    continue
                }
                tracked = run.id; seen = true
                if (!run.completed) HubNotifier.runProgress(app, repo, "${run.name} · ${run.status.replace('_', ' ')}", run.id)
                else {
                    HubNotifier.runFinished(app, repo, run)
                    if (run.passed) watchPages(app, token, repo, since)
                    break
                }
            }
            active.remove(key)
        }
    }

    /** Notifies once when a Pages build that started after [since] has finished (built or errored). */
    private suspend fun watchPages(app: Context, token: String, repo: String, since: Long) {
        try {
            if (!GhPages.get(token, repo).enabled) return
            val start = SystemClock.elapsedRealtime()
            while (SystemClock.elapsedRealtime() - start < 5 * 60_000L) {
                val b = GhPages.latestBuild(token, repo)
                if (b != null && millis(b.updatedAt) >= since && (b.status == "built" || b.status == "errored")) {
                    if (b.status == "built") HubNotifier.git(app, "Pages deploy finished", "$repo is live.", "pages:$repo", "pages", repo)
                    else HubNotifier.git(app, "Pages build failed", b.error.ifEmpty { "GitHub could not build $repo." }, "pages:$repo", "pages", repo)
                    return
                }
                if (b == null || (SystemClock.elapsedRealtime() - start > 90_000L && millis(b.updatedAt) < since)) return
                delay(10_000L)
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { /* Pages status is optional information */ }
    }
}
