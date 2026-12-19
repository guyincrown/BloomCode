package com.bloomcode.ide.hub

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bloomcode.ide.BloomApp
import com.bloomcode.ide.MainActivity
import com.bloomcode.ide.R

/** Notification channels and builders for the Hub. Text never contains secret values (only file names and run info). */
object HubNotifier {
    const val CH_ACTIONS = "hub_actions"
    const val CH_BOT = "hub_bot"
    const val CH_GIT = "hub_git"
    const val CH_PRESENCE = "hub_presence"

    const val ACTION_RERUN = "com.bloomcode.ide.hub.RERUN"
    const val ACTION_RESTART_BOT = "com.bloomcode.ide.hub.RESTART_BOT"

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannels(listOf(
            NotificationChannel(CH_ACTIONS, "GitHub Actions", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Progress and results of workflow runs" },
            NotificationChannel(CH_BOT, "Bot status", NotificationManager.IMPORTANCE_HIGH).apply { description = "Your bot crashed, restarted or went offline" },
            NotificationChannel(CH_GIT, "Git & Pages", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Rejected pushes, queued commits, Pages deploys, blocked commits" },
            NotificationChannel(CH_PRESENCE, "Background presence", NotificationManager.IMPORTANCE_MIN).apply { description = "Keeps Discord presence alive while BloomCode is in the background"; setShowBadge(false) },
        ))
    }

    private fun prefs(ctx: Context) = (ctx.applicationContext as BloomApp).container.hubPrefs
    private fun nm(ctx: Context) = NotificationManagerCompat.from(ctx)

    private fun openApp(ctx: Context, section: String, repo: String?, runId: Long?): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("hub_section", section)
            if (repo != null) putExtra("hub_repo", repo)
            if (runId != null) putExtra("hub_run", runId)
        }
        return PendingIntent.getActivity(ctx, "$section|$repo|$runId".hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun base(ctx: Context, channel: String, title: String, text: String, content: PendingIntent?) =
        NotificationCompat.Builder(ctx, channel).setSmallIcon(R.drawable.ic_stat_bloom).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).apply { if (content != null) setContentIntent(content) }.setAutoCancel(true)

    @SuppressLint("MissingPermission")
    private fun post(ctx: Context, id: Int, n: android.app.Notification) {
        try { if (nm(ctx).areNotificationsEnabled()) nm(ctx).notify(id, n) } catch (_: SecurityException) { /* permission not granted: nothing to show */ }
    }

    private fun runId(repo: String) = "run:$repo".hashCode()

    /** Ongoing, indeterminate progress for a workflow run. The final notification re-uses the same id and replaces it. */
    fun runProgress(ctx: Context, repo: String, text: String, run: Long? = null) {
        if (!prefs(ctx).notifyActions) return
        val n = base(ctx, CH_ACTIONS, "Actions running: $repo", text, openApp(ctx, "actions", repo, run))
            .setOngoing(true).setOnlyAlertOnce(true).setProgress(0, 0, true).setAutoCancel(false).build()
        post(ctx, runId(repo), n)
    }

    fun runFinished(ctx: Context, repo: String, run: Run) {
        if (!prefs(ctx).notifyActions) return
        val ok = run.passed
        val title = when { ok -> "Actions passed: $repo"; run.conclusion == "cancelled" -> "Actions cancelled: $repo"; else -> "Actions failed: $repo" }
        val text = "${run.name} · ${run.branch} · ${run.sha.take(7)}"
        val b = base(ctx, CH_ACTIONS, title, text, openApp(ctx, "actions", repo, run.id)).setOngoing(false).setProgress(0, 0, false)
            .addAction(0, "View logs", openApp(ctx, "actions", repo, run.id))
        if (run.failed) {
            val rerun = Intent(ctx, HubReceiver::class.java).setAction(ACTION_RERUN).putExtra("repo", repo).putExtra("run", run.id)
            b.addAction(0, "Re-run", PendingIntent.getBroadcast(ctx, "rerun|$repo|${run.id}".hashCode(), rerun, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        post(ctx, runId(repo), b.build())
    }

    /** "Git & Pages" channel: rejected push, queue flushed, Pages finished, commit blocked. [key] groups repeats of one kind. */
    fun git(ctx: Context, title: String, text: String, key: String = title, section: String = "repos", repo: String? = null) {
        if (!prefs(ctx).notifyGit) return
        post(ctx, "git:$key".hashCode(), base(ctx, CH_GIT, title, text, openApp(ctx, section, repo, null)).build())
    }

    /** Bot channel (used by bot hosting). Carries a [Restart] button handled by [HubReceiver]. */
    fun bot(ctx: Context, projectId: String, title: String, text: String) {
        if (!prefs(ctx).notifyBot) return
        val restart = Intent(ctx, HubReceiver::class.java).setAction(ACTION_RESTART_BOT).putExtra("project", projectId)
        val b = base(ctx, CH_BOT, title, text, openApp(ctx, "bot", null, null))
            .addAction(0, "Restart", PendingIntent.getBroadcast(ctx, "bot|$projectId".hashCode(), restart, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        post(ctx, "bot:$projectId".hashCode(), b.build())
    }
}
