package com.bloomcode.ide.rpc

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
import androidx.core.app.NotificationCompat
import com.bloomcode.ide.MainActivity
import com.bloomcode.ide.R

/** Keeps the process alive so Discord keeps showing "Idle" while BloomCode is in the background. */
class IdleService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Background presence", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_bloom).setContentTitle("BloomCode is idle - Discord presence is on")
            .setPriority(NotificationCompat.PRIORITY_MIN).setOngoing(true).setContentIntent(open).build()
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(ID, n)
        } catch (_: Throwable) { stopSelf() }
        return START_NOT_STICKY
    }

    /** The app was swiped away from recents: remove the Discord presence completely and stop. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        running = false
        try { RpcManager.shutdown() } catch (_: Throwable) {}
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() { running = false; super.onDestroy() }

    companion object {
        private const val CHANNEL = "bg_presence"
        private const val ID = 4107
        @Volatile var running = false
            private set
        fun start(ctx: Context) {
            try { ctx.startForegroundService(Intent(ctx, IdleService::class.java)); running = true } catch (_: Throwable) { running = false }
        }
        fun stop(ctx: Context) { running = false; try { ctx.stopService(Intent(ctx, IdleService::class.java)) } catch (_: Throwable) {} }
    }
}
