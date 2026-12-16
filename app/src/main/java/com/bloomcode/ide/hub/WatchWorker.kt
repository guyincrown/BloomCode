package com.bloomcode.ide.hub

import android.content.Context
import androidx.work.*
import com.bloomcode.ide.BloomApp
import java.util.concurrent.TimeUnit

/** Periodic check (Android allows 15 minutes at the shortest) of the latest run of every watched repository. */
class WatchWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as BloomApp).container
        val token = c.secrets.gitToken() ?: return Result.success()
        for (repo in c.hubPrefs.watched) {
            val latest: Run? = try { GhActions.latest(token, repo) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
            val run = latest ?: continue
            val sig = "${run.id}|${run.status}|${run.conclusion}"
            val prev = c.hubPrefs.lastSeen(repo)
            c.hubPrefs.setLastSeen(repo, sig)
            if (prev != null && prev != sig && run.completed) HubNotifier.runFinished(applicationContext, repo, run)
        }
        return Result.success()
    }
}

object HubWork {
    private const val WATCH = "hub_watch"

    /** Schedules the watcher while at least one repo is watched, and cancels it otherwise. */
    fun sync(ctx: Context, prefs: HubPrefs) {
        val wm = WorkManager.getInstance(ctx.applicationContext)
        if (prefs.watched.isEmpty() || !prefs.notifyActions) { wm.cancelUniqueWork(WATCH); return }
        val req = PeriodicWorkRequestBuilder<WatchWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        wm.enqueueUniquePeriodicWork(WATCH, ExistingPeriodicWorkPolicy.KEEP, req)
    }
}
