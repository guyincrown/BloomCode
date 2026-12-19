package com.bloomcode.ide.hub

import android.content.Context
import android.util.Base64
import androidx.work.*
import com.bloomcode.ide.BloomApp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

class QueuedFile(val path: String, val op: String, val sha: String, val contentB64: String?)

/** [state]: "pending" (will be sent), "conflict" (GitHub changed underneath) or "failed" (see [note]). */
class QueuedCommit(
    val id: String, val repo: String, val target: String, val newBranch: String?, val openPr: Boolean, val message: String,
    val files: List<QueuedFile>, val state: String, val note: String,
) {
    fun with(state: String, note: String) = QueuedCommit(id, repo, target, newBranch, openPr, message, files, state, note)
    fun pending() = files.map { PendingFile(it.path, it.op, it.sha, it.contentB64?.let { b -> Base64.decode(b, Base64.NO_WRAP) }) }
}

/** Remote commits made without a network. Persisted as JSON in filesDir so they survive restarts. */
class OfflineQueue(ctx: Context) {
    private val file = File(ctx.filesDir, "offline_queue.json")

    @Synchronized fun list(): List<QueuedCommit> = try {
        if (!file.exists()) emptyList() else {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { read(arr.getJSONObject(it)) }
        }
    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { emptyList() }

    @Synchronized private fun save(items: List<QueuedCommit>) {
        val arr = JSONArray(); items.forEach { arr.put(write(it)) }
        val tmp = File(file.parentFile, "offline_queue.tmp"); tmp.writeText(arr.toString())
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    @Synchronized fun add(c: QueuedCommit) = save(list() + c)
    @Synchronized fun remove(id: String) = save(list().filter { it.id != id })
    @Synchronized fun replace(c: QueuedCommit) = save(list().map { if (it.id == c.id) c else it })

    /** Paths of [repo] that are waiting in a queued commit (so the commit sheet does not offer them twice). */
    fun pendingPaths(repo: String): Set<String> = list().filter { it.repo == repo }.flatMap { q -> q.files.map { it.path } }.toSet()

    private fun write(c: QueuedCommit) = JSONObject().put("id", c.id).put("repo", c.repo).put("target", c.target)
        .put("newBranch", c.newBranch ?: JSONObject.NULL).put("openPr", c.openPr).put("message", c.message).put("state", c.state).put("note", c.note)
        .put("files", JSONArray().also { a -> c.files.forEach { f -> a.put(JSONObject().put("path", f.path).put("op", f.op).put("sha", f.sha).put("content", f.contentB64 ?: JSONObject.NULL)) } })

    private fun read(o: JSONObject): QueuedCommit {
        val fa = o.getJSONArray("files")
        val files = (0 until fa.length()).map { val f = fa.getJSONObject(it); QueuedFile(f.getString("path"), f.getString("op"), f.optString("sha"), if (f.isNull("content")) null else f.getString("content")) }
        return QueuedCommit(o.getString("id"), o.getString("repo"), o.getString("target"), if (o.isNull("newBranch")) null else o.getString("newBranch"),
            o.optBoolean("openPr"), o.getString("message"), files, o.optString("state", "pending"), o.optString("note"))
    }
}

/** Runs when a network is available (WorkManager CONNECTED constraint): sends every pending queued commit. */
class FlushWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as BloomApp).container
        val token = c.secrets.gitToken() ?: return Result.success()
        var done = 0; var conflicts = 0; var failed = 0
        for (item in c.offlineQueue.list().filter { it.state == "pending" }) {
            try {
                val out = CommitRunner.execute(token, item.repo, item.target, item.newBranch, item.openPr, item.message, item.pending())
                // The queued text becomes the new base. Edits made after queuing stay visible as changes.
                for (f in item.files) c.remoteDrafts.markSent(item.repo, f.path, f.contentB64?.let { String(Base64.decode(it, Base64.NO_WRAP), Charsets.UTF_8) }, out.shas[f.path].orEmpty(), out.dest)
                c.offlineQueue.remove(item.id); done++
            } catch (e: OfflineException) { return Result.retry()
            } catch (e: ConflictException) { c.offlineQueue.replace(item.with("conflict", e.message.orEmpty())); conflicts++
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { c.offlineQueue.replace(item.with("failed", GhHttp.friendly(e))); failed++ }
        }
        if (done > 0) HubNotifier.git(applicationContext, "Queued commits sent", "$done commit${if (done == 1) "" else "s"} reached GitHub.", "queue-done")
        if (conflicts > 0) HubNotifier.git(applicationContext, "Queued commit needs attention", "GitHub changed since you made $conflicts queued commit${if (conflicts == 1) "" else "s"}. Open Hub settings to review.", "queue-conflict", "settings")
        if (failed > 0) HubNotifier.git(applicationContext, "Queued commit failed", "$failed queued commit${if (failed == 1) "" else "s"} could not be sent. Open Hub settings to review.", "queue-failed", "settings")
        return Result.success()
    }
}

object QueueWork {
    fun enqueue(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<FlushWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(ctx.applicationContext).enqueueUniqueWork("hub_flush", ExistingWorkPolicy.REPLACE, req)
    }
}
