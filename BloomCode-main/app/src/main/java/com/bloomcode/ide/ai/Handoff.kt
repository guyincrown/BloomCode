package com.bloomcode.ide.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.bloomcode.ide.BloomApp
import com.bloomcode.ide.MainActivity
import com.bloomcode.ide.R
import com.bloomcode.ide.ui.theme.Bloom
import com.bloomcode.ide.ui.theme.BloomTheme
import java.io.File
import kotlin.math.abs

/** Carries "the user came back from ChatGPT with a reply on the clipboard" from the activity to the AI screen. */
object HandoffBus {
    var pending by mutableStateOf<String?>(null)
    var openRequested by mutableStateOf(false)
    var pickZip by mutableStateOf(false)

    /** Opens Code with AI and its file chooser, for the zip downloaded from ChatGPT. */
    fun chooseZip(ctx: Context) {
        pickZip = true
        openRequested = true
        HandoffService.stop(ctx)
    }

    /** Must run while BloomCode has window focus; Android only lets the focused app read the clipboard. */
    fun take(ctx: Context) {
        val text = try {
            (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()
        } catch (_: Throwable) { null }
        pending = text.orEmpty()
        openRequested = true
        HandoffService.stop(ctx)
    }
}

/**
 * The BloomCode logo floating over ChatGPT. Tapping it opens a panel to attach project files, import the reply,
 * go back or close. A notification offers Import and Close too.
 */
class HandoffService : Service(), LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    private var bubble: View? = null
    private var panel: View? = null
    private var picker by mutableStateOf<PickerState?>(null)
    private var picking by mutableStateOf(false)
    private var bubbleX = -1
    private var bubbleY = -1
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { stopSelf() }
    private val wm get() = getSystemService(WINDOW_SERVICE) as WindowManager
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "ChatGPT hand-off", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val pf = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val importPi = PendingIntent.getActivity(this, 1, importIntent(this), pf)
        val stopPi = PendingIntent.getService(this, 2, Intent(this, HandoffService::class.java).setAction(ACTION_STOP), pf)
        val n = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_bloom)
            .setContentTitle("BloomCode + ChatGPT")
            .setContentText("Download ChatGPT's zip, then tap Import zip.")
            .setOngoing(true).setContentIntent(importPi)
            .addAction(0, "Import zip", PendingIntent.getActivity(this, 3, importIntent(this).setAction(ACTION_IMPORT_ZIP), pf)).addAction(0, "Close", stopPi).build()
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(ID, n)
        } catch (_: Throwable) { stopSelf(); return START_NOT_STICKY }
        val root = intent?.getStringExtra(EXTRA_ROOT)?.let(::File)
        if (root != null && picker?.root != root) picker = PickerState(root, intent.getStringExtra(EXTRA_ACTIVE))
        if (panel == null) showBubble()
        keepAlive()
        return START_NOT_STICKY
    }

    private fun keepAlive() { handler.removeCallbacks(timeout); handler.postDelayed(timeout, 30 * 60_000L) }

    private fun remove(v: View?) { if (v != null) try { wm.removeView(v) } catch (_: Throwable) {} }

    private fun showBubble() {
        remove(panel); panel = null
        if (bubble != null || !Settings.canDrawOverlays(this)) return
        val size = dp(58)
        val screenW = resources.displayMetrics.widthPixels
        if (bubbleX < 0) { bubbleX = screenW - size - dp(8); bubbleY = resources.displayMetrics.heightPixels / 3 }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.bloom_logo)
            contentDescription = "Open BloomCode tools"
            scaleType = ImageView.ScaleType.CENTER_CROP
            outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setOval(0, 0, v.width, v.height) }
            clipToOutline = true
            elevation = dp(8).toFloat()
            foreground = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.TRANSPARENT); setStroke(dp(2), 0x66FFFFFF) }
        }
        val lp = WindowManager.LayoutParams(
            size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; x = bubbleX; y = bubbleY }
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        logo.setOnClickListener { showPanel() }
        logo.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - sx).toInt(); val dy = (e.rawY - sy).toInt()
                    if (abs(dx) + abs(dy) > dp(8)) moved = true
                    if (moved) { lp.x = ox + dx; lp.y = oy + dy; try { wm.updateViewLayout(v, lp) } catch (_: Throwable) {} }
                }
                MotionEvent.ACTION_UP -> if (!moved) v.performClick() else {
                    // Rest against the nearest side so it does not cover the chat.
                    lp.x = if (lp.x + size / 2 < screenW / 2) dp(8) else screenW - size - dp(8)
                    bubbleX = lp.x; bubbleY = lp.y
                    try { wm.updateViewLayout(v, lp) } catch (_: Throwable) {}
                }
            }
            true
        }
        try { wm.addView(logo, lp); bubble = logo } catch (_: Throwable) {}
    }

    private fun showPanel() {
        keepAlive()
        remove(bubble); bubble = null
        val frame = object : FrameLayout(this) {
            override fun dispatchKeyEvent(e: KeyEvent): Boolean {
                if (e.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e)
                if (e.action == KeyEvent.ACTION_UP) { if (picking) picking = false else showBubble() }
                return true
            }
        }
        frame.setViewTreeLifecycleOwner(this)
        frame.setViewTreeSavedStateRegistryOwner(this)
        frame.setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_OUTSIDE) { showBubble(); true } else false }
        val theme = (application as BloomApp).container.settings
        frame.addView(ComposeView(this).apply { setContent { BloomTheme(theme) { Panel() } } })
        val lp = WindowManager.LayoutParams(
            minOf(dp(380), resources.displayMetrics.widthPixels - dp(20)), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH, PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = dp(24)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        try { wm.addView(frame, lp); panel = frame } catch (_: Throwable) { showBubble() }
    }

    @Composable
    private fun Panel() {
        val state = picker
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (picking) IconButton({ picking = false }) { Icon(Icons.Rounded.ArrowBack, "Back") }
                    Image(painterResource(R.drawable.bloom_logo), null, Modifier.size(34.dp).clip(CircleShape))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (picking) "Attach files" else "BloomCode", style = MaterialTheme.typography.titleMedium)
                        Text(state?.root?.name ?: "No project", style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
                    }
                    IconButton({ showBubble() }) { Icon(Icons.Rounded.Remove, "Minimise") }
                }
                if (picking && state != null) FilePicker(state, onSent = { picking = false; showBubble() })
                else {
                    Option(Icons.Rounded.AttachFile, "Attach files", "Pick files or folders, sent as a zip", state != null) { picking = true }
                    Option(Icons.Rounded.FolderZip, "Import zip", "Download ChatGPT's zip first", true) { launch(importIntent(this@HandoffService).setAction(ACTION_IMPORT_ZIP)) }
                    Option(Icons.Rounded.ContentPaste, "Import copied text", "If ChatGPT replied with code", true) { launch(importIntent(this@HandoffService)) }
                    Option(Icons.Rounded.Code, "Back to BloomCode", "Return to your editor", true) {
                        launch(Intent(this@HandoffService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                        stopSelf()
                    }
                    Option(Icons.Rounded.Close, "Close", "Remove the floating logo", true) { stopSelf() }
                }
            }
        }
    }

    @Composable
    private fun Option(icon: ImageVector, title: String, subtitle: String, enabled: Boolean, onClick: () -> Unit) {
        Surface(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(enabled = enabled, onClick = onClick), color = Bloom.colors.tileHigh) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.bodyLarge)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
                }
            }
        }
    }

    private fun launch(i: Intent) { showBubble(); try { startActivity(i) } catch (_: Throwable) {} }

    override fun onDestroy() {
        handler.removeCallbacks(timeout)
        remove(panel); remove(bubble); panel = null; bubble = null
        registry.currentState = Lifecycle.State.DESTROYED
        super.onDestroy()
    }

    companion object {
        const val ACTION_IMPORT = "com.bloomcode.ide.IMPORT_REPLY"
        const val ACTION_IMPORT_ZIP = "com.bloomcode.ide.IMPORT_ZIP"
        private const val ACTION_STOP = "com.bloomcode.ide.STOP_HANDOFF"
        private const val EXTRA_ROOT = "root"
        private const val EXTRA_ACTIVE = "active"
        private const val CHANNEL = "chatgpt_handoff"
        private const val ID = 4108
        private fun importIntent(ctx: Context) = Intent(ctx, MainActivity::class.java).setAction(ACTION_IMPORT)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        fun start(ctx: Context, root: File, active: String?) {
            try { ctx.startForegroundService(Intent(ctx, HandoffService::class.java).putExtra(EXTRA_ROOT, root.path).putExtra(EXTRA_ACTIVE, active)) } catch (_: Throwable) {}
        }
        fun stop(ctx: Context) { try { ctx.stopService(Intent(ctx, HandoffService::class.java)) } catch (_: Throwable) {} }
    }
}
