package com.bloomcode.ide.hub

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.bloomcode.ide.BloomApp

/** Handles notification buttons. "View logs" is a direct activity intent (a broadcast cannot start an activity from the background). */
class HubReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            HubNotifier.ACTION_RERUN -> {
                val repo = intent.getStringExtra("repo") ?: return
                val run = intent.getLongExtra("run", 0L)
                if (run == 0L) return
                val pending = goAsync()
                Thread {
                    try {
                        val token = (app as BloomApp).container.secrets.gitToken()
                        GhActions.rerunFailed(token, repo, run)
                        HubNotifier.runProgress(app, repo, "Re-running failed jobs…", run)
                        ActionsTracker.follow(app, repo, null, run)
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                        HubNotifier.git(app, "Re-run failed", GhHttp.friendly(e), key = "rerun:$repo", section = "actions", repo = repo)
                    } finally { pending.finish() }
                }.start()
            }
            // Bot hosting (restart from the notification) is not implemented yet; the button is only ever posted by HubNotifier.bot.
            HubNotifier.ACTION_RESTART_BOT -> Unit
        }
    }
}
