package com.bloomcode.ide.runtime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.bloomcode.ide.MainActivity
import com.bloomcode.ide.R

/**
 * Keeps the IDE process (and the bound Node.js host processes) at foreground priority while something is running.
 * This is the only background guarantee Android gives a normal app: it lowers the chance the system stops the process,
 * it does not make hosting permanent (Doze, OEM battery managers and the user can still stop it).
 */
object RuntimeKeeper {
    private val active = LinkedHashMap<Long, String>()
    @Volatile var stopAll: () -> Unit = {}
    @Volatile var wakeLockWanted = false

    @Synchronized fun begin(ctx: Context, id: Long, label: String, useService: Boolean, wakeLock: Boolean) {
        active[id] = label
        wakeLockWanted = wakeLock
        if (useService) {
            try { ContextCompat.startForegroundService(ctx, Intent(ctx, RuntimeService::class.java).setAction(RuntimeService.ACTION_REFRESH)) } catch (_: Exception) {}
        }
    }

    @Synchronized fun end(ctx: Context, id: Long) {
        active.remove(id)
        if (active.isEmpty()) ctx.stopService(Intent(ctx, RuntimeService::class.java))
        else try { ctx.startService(Intent(ctx, RuntimeService::class.java).setAction(RuntimeService.ACTION_REFRESH)) } catch (_: Exception) {}
    }

    @Synchronized fun labels(): List<String> = active.values.toList()
    @Synchronized fun count() = active.size
}

class RuntimeService : Service() {
    companion object {
        const val ACTION_REFRESH = "com.bloomcode.ide.REFRESH"
        const val ACTION_STOP_ALL = "com.bloomcode.ide.STOP_ALL"
        const val CHANNEL = "runtime"
        const val NOTIF_ID = 4101
    }
    private var wl: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_ALL) { RuntimeKeeper.stopAll(); return START_NOT_STICKY }
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Running processes", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while BloomCode runs a Node.js script, npm command or Discord bot"
            })
        }
        val n = RuntimeKeeper.count()
        val labels = RuntimeKeeper.labels()
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, RuntimeService::class.java).setAction(ACTION_STOP_ALL), PendingIntent.FLAG_IMMUTABLE)
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_bloom)
            .setContentTitle(if (n == 1) labels.first() else "$n processes running")
            .setContentText("BloomCode keeps these running while it is in the background")
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
            .addAction(0, "Stop all", stop).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTIF_ID, notif)
        if (RuntimeKeeper.wakeLockWanted && wl == null) {
            wl = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bloomcode:runtime").apply { acquire(6 * 60 * 60 * 1000L) }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() { wl?.let { if (it.isHeld) it.release() }; wl = null; super.onDestroy() }
}
