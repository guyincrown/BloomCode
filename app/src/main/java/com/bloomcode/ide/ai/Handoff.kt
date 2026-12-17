package com.bloomcode.ide.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import com.bloomcode.ide.MainActivity
import com.bloomcode.ide.R
import com.bloomcode.ide.data.ProjectFiles
import com.bloomcode.ide.data.ReadResult
import com.bloomcode.ide.editor.Language
import java.io.File
import kotlin.math.abs

/** "Ask in the ChatGPT app": no API and no sign-in. The prompt goes to the app, the reply comes back through the clipboard. */
object Handoff {
    private const val PKG = "com.openai.chatgpt"

    /** Copies the prompt and opens the ChatGPT app with it. Returns a short message for the user. */
    fun launch(ctx: Context, prompt: String): String {
        try {
            (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("BloomCode prompt", prompt))
        } catch (_: Throwable) {}
        val installed = try { ctx.packageManager.getPackageInfo(PKG, 0); true } catch (_: Throwable) { false }
        if (installed) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, prompt).setPackage(PKG).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return "Sent to ChatGPT. When it finishes, copy its reply and tap Import."
            } catch (_: Throwable) {}
            try {
                ctx.packageManager.getLaunchIntentForPackage(PKG)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return "Prompt copied. Paste it into ChatGPT, then copy its reply and tap Import." }
            } catch (_: Throwable) {}
        }
        return try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://chatgpt.com/")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "Prompt copied. Paste it into ChatGPT, then copy its reply and tap Import."
        } catch (_: Throwable) { "Prompt copied. Open ChatGPT, paste it, then copy the reply and tap Import." }
    }
}

/** Carries "the user came back from ChatGPT with a reply on the clipboard" from the activity to the AI screen. */
object HandoffBus {
    var pending by mutableStateOf<String?>(null)
    var openRequested by mutableStateOf(false)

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

/** Floats an "Import" button over other apps (and posts a notification with the same button) while the user is in ChatGPT. */
class HandoffService : Service() {
    private var bubble: View? = null
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { stopSelf() }
    private val wm get() = getSystemService(WINDOW_SERVICE) as WindowManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "ChatGPT hand-off", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val pf = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val importPi = PendingIntent.getActivity(this, 1, importIntent(this), pf)
        val stopPi = PendingIntent.getService(this, 2, Intent(this, HandoffService::class.java).setAction(ACTION_STOP), pf)
        val n = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_bloom)
            .setContentTitle("Waiting for ChatGPT")
            .setContentText("Copy ChatGPT's reply, then tap Import to bring it into BloomCode.")
            .setOngoing(true).setContentIntent(importPi)
            .addAction(0, "Import reply", importPi).addAction(0, "Cancel", stopPi).build()
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(ID, n)
        } catch (_: Throwable) { stopSelf(); return START_NOT_STICKY }
        showBubble()
        handler.removeCallbacks(timeout); handler.postDelayed(timeout, 30 * 60_000L)
        return START_NOT_STICKY
    }

    private fun showBubble() {
        if (bubble != null || !Settings.canDrawOverlays(this)) return
        val size = (68 * resources.displayMetrics.density).toInt()
        val tv = TextView(this).apply {
            text = "Import\nreply"; textSize = 11f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xF02F6BFF.toInt()) }
        }
        val lp = WindowManager.LayoutParams(
            size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 24; y = 420 }
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        tv.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - sx).toInt(); val dy = (e.rawY - sy).toInt()
                    if (abs(dx) + abs(dy) > 12) moved = true
                    lp.x = ox + dx; lp.y = oy + dy
                    try { wm.updateViewLayout(v, lp) } catch (_: Throwable) {}
                    true
                }
                MotionEvent.ACTION_UP -> { if (!moved) try { startActivity(importIntent(this@HandoffService)) } catch (_: Throwable) {}; true }
                else -> false
            }
        }
        try { wm.addView(tv, lp); bubble = tv } catch (_: Throwable) {}
    }

    override fun onDestroy() {
        handler.removeCallbacks(timeout)
        bubble?.let { try { wm.removeView(it) } catch (_: Throwable) {} }
        bubble = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_IMPORT = "com.bloomcode.ide.IMPORT_REPLY"
        private const val ACTION_STOP = "com.bloomcode.ide.STOP_HANDOFF"
        private const val CHANNEL = "chatgpt_handoff"
        private const val ID = 4108
        private fun importIntent(ctx: Context) = Intent(ctx, MainActivity::class.java).setAction(ACTION_IMPORT)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        fun start(ctx: Context) { try { ctx.startForegroundService(Intent(ctx, HandoffService::class.java)) } catch (_: Throwable) {} }
        fun stop(ctx: Context) { try { ctx.stopService(Intent(ctx, HandoffService::class.java)) } catch (_: Throwable) {} }
    }
}

/**
 * Turns whatever ChatGPT wrote into files for this project. It understands BloomCode's own <<<FILE>>> blocks first, then falls back to
 * ordinary code fences labelled by a path line above them or a path comment on their first line, and matches paths against the project.
 */
object ReplyParser {
    class Parsed(val prose: String, val edits: Map<String, String>, val seen: Map<String, String>, val notes: Map<String, String>, val problem: String?)

    private val Blocks = Regex("<<<FILE (.+?)>>>\\r?\\n(.*?)\\r?\\n?<<<END>>>", RegexOption.DOT_MATCHES_ALL)
    private val Fence = Regex("```([\\w+#.-]*)[ \\t]*\\n(.*?)\\n?```", RegexOption.DOT_MATCHES_ALL)
    private val FirstLinePath = Regex("^\\s*(?://|#|<!--|/\\*|--)\\s*(?:file(?:name)?\\s*[:=]?\\s*)?([\\w./\\\\-]+\\.[A-Za-z0-9]{1,8})\\s*(?:-->|\\*/)?\\s*$", RegexOption.IGNORE_CASE)
    private val PathToken = Regex("[\\w./\\\\-]+\\.[A-Za-z]{1,8}")
    private val Placeholder = Regex("(?i)(\\.{3}|…)\\s*\\(?\\s*(rest|existing|unchanged|remaining|same|other|previous)|(rest|remainder) of (the )?(file|code|class|function)")
    private val KnownExt = setOf("xml", "gradle", "kts", "yml", "yaml", "toml", "txt", "properties", "sh", "sql", "svg", "csv", "cfg", "ini", "pro", "gitignore", "env")
    private val Alias = mapOf("kotlin" to "kt", "javascript" to "js", "typescript" to "ts", "python" to "py", "markdown" to "md", "c++" to "cpp")

    private fun index(root: File): List<String> = root.walkTopDown().onEnter { it == root || it.name !in Skip }
        .filter { it.isFile }.map { it.relativeTo(root).path.replace(File.separatorChar, '/') }.take(5000).toList()

    private fun knownExt(p: String): Boolean {
        val ext = p.substringAfterLast('.', "").lowercase()
        return Language.fromFileName(p).highlighted || ext in KnownExt
    }

    /** Maps a path from the reply to a project path: exact, then unique suffix or file name, otherwise a new file. Null = unsafe or ambiguous. */
    private fun resolve(raw: String, files: ProjectFiles, idx: List<String>, strict: Boolean): String? {
        val p = raw.trim().trim('`', '*', '"', '\'', ':', '(', ')', ',').replace('\\', '/').removePrefix("./").trimStart('/')
        if (p.isEmpty() || p.split('/').any { it == ".." || it == ".git" } || Secret.containsMatchIn(p)) return null
        if (File(files.root, p).isFile) return p
        val suffix = idx.filter { it.endsWith("/$p") }
        if (suffix.size == 1) return suffix[0]
        if (suffix.size > 1) return null
        if (!p.contains('/')) {
            val same = idx.filter { it.substringAfterLast('/') == p }
            if (same.size == 1) return same[0]
            if (same.size > 1) return null
        }
        if (strict && !knownExt(p)) return null
        return if (files.inside(File(files.root, p))) p else null
    }

    private fun oldText(files: ProjectFiles, rel: String): String? = (ProjectFiles.read(File(files.root, rel)) as? ReadResult.Ok)?.text

    private fun sameKind(tag: String, active: String): Boolean {
        val t = tag.lowercase()
        if (t.isEmpty()) return false
        val l = Language.fromFileName("x." + (Alias[t] ?: t))
        return l.highlighted && l == Language.fromFileName(active)
    }

    fun parse(raw: String, files: ProjectFiles, active: String?): Parsed {
        val text = raw.replace("\r\n", "\n")
        val idx = index(files.root)
        val found = LinkedHashMap<String, String>()
        val prose = StringBuilder()
        var problem: String? = null

        val blocks = Blocks.findAll(text).toList()
        if (blocks.isNotEmpty()) {
            var last = 0
            for (m in blocks) {
                prose.append(text, last, m.range.first); last = m.range.last + 1
                val rel = resolve(m.groupValues[1], files, idx, strict = false)
                if (rel == null) { problem = "Skipped a file with an unsafe or ambiguous path: ${m.groupValues[1].trim()}"; continue }
                found[rel] = m.groupValues[2]
            }
            prose.append(text, last, text.length)
        } else {
            val fences = Fence.findAll(text).toList()
            var last = 0
            for (m in fences) {
                val between = text.substring(last, m.range.first)
                var body = m.groupValues[2]
                val lines = body.split('\n')
                var hint = FirstLinePath.matchEntire(lines[0])?.groupValues?.get(1)
                val fromComment = hint != null
                if (hint == null) {
                    val before = between.trimEnd().split('\n').lastOrNull().orEmpty()
                    if (before.length in 1..200) hint = PathToken.findAll(before).lastOrNull()?.value
                }
                var rel = hint?.let { resolve(it, files, idx, strict = true) }
                if (rel == null && hint == null && fences.size == 1 && active != null && sameKind(m.groupValues[1], active)) rel = active
                if (rel == null) { prose.append(text, last, m.range.last + 1); last = m.range.last + 1; continue }
                if (fromComment && oldText(files, rel)?.startsWith(lines[0]) != true) body = lines.drop(1).joinToString("\n")
                prose.append(between); last = m.range.last + 1
                found[rel] = body
            }
            prose.append(text, last, text.length)
        }

        val edits = LinkedHashMap<String, String>()
        val seen = LinkedHashMap<String, String>()
        val notes = LinkedHashMap<String, String>()
        var unchanged = 0
        for ((rel, body0) in found) {
            val body = if (body0.endsWith("\n")) body0 else body0 + "\n"
            val f = File(files.root, rel)
            if (f.isFile) {
                val old = oldText(files, rel)
                if (old == null) { problem = "$rel can't be edited here (too large or not text)."; continue }
                if (old == body) { unchanged++; continue }
                seen[rel] = old
            }
            edits[rel] = body
            notes[rel] = noteFor(files.root, rel, body)
        }
        if (edits.isEmpty() && unchanged > 0 && problem == null) problem = "That reply matches your current files, so there is nothing to apply."
        return Parsed(prose.toString(), edits, seen, notes, problem)
    }

    /** "New file", or what changed, plus warnings when applying could damage the file. */
    fun noteFor(root: File, rel: String, new: String): String {
        val f = File(root, rel)
        val b = new.split('\n')
        if (!f.isFile) return "New file · ${b.size - if (new.endsWith("\n")) 1 else 0} lines"
        val old = (ProjectFiles.read(f) as? ReadResult.Ok)?.text ?: return "Modified"
        val a = old.split('\n')
        var s = 0
        while (s < a.size && s < b.size && a[s] == b[s]) s++
        var e = 0
        while (e < a.size - s && e < b.size - s && a[a.size - 1 - e] == b[b.size - 1 - e]) e++
        var out = "Modified · +${b.size - s - e} −${a.size - s - e} lines"
        val warn = mutableListOf<String>()
        if (a.size > 30 && b.size < a.size * 0.5) warn += "much shorter than your file, so it may be a partial snippet"
        if (Placeholder.containsMatchIn(new) && !Placeholder.containsMatchIn(old)) warn += "has a “rest unchanged” placeholder, so applying would delete code"
        if (warn.isNotEmpty()) out += "\n⚠ " + warn.joinToString("; ")
        return out
    }
}
