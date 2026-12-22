package com.bloomcode.ide.bots

import android.app.*
import android.content.*
import android.os.*

class BotService : Service() {
    private var lock: PowerManager.WakeLock? = null
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("bots", "Running bots", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, packageManager.getLaunchIntentForPackage(packageName), PendingIntent.FLAG_IMMUTABLE)
        startForeground(77, Notification.Builder(this, "bots").setContentTitle("BloomCode bots are running").setContentText("Tap to open")
            .setSmallIcon(android.R.drawable.ic_media_play).setContentIntent(open).setOngoing(true).build())
        if (lock == null) lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bloomcode:bots").apply { acquire() }
        return START_STICKY
    }
    override fun onDestroy() { lock?.release(); lock = null }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_BOOT_COMPLETED) BotManager.bootIds(c).forEach { BotManager.start(c, it) } }
}
