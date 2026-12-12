package com.bloomcode.ide.runtime

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bloomcode.ide.core.Redactor
import java.util.concurrent.ConcurrentLinkedQueue

enum class LineKind { Input, Out, Err, Info, Success }

class LogLine(val id: Long, val text: String, val kind: LineKind)

/**
 * Observable log shared by terminal sessions and the bot console. Chunks arrive on any thread, are assembled into lines,
 * stripped of ANSI codes, redacted for secrets, and published to the UI in batches so heavy output never floods Compose.
 */
class LogBuffer(private val maxLines: Int = 3000) {
    val lines = mutableStateListOf<LogLine>()
    /** Incomplete last line (e.g. a prompt); shown live until the newline arrives. */
    var tail by mutableStateOf("")
        private set
    var truncated by mutableStateOf(false)
        private set

    private class Pending(val kind: LineKind, val text: String)
    private val queue = ConcurrentLinkedQueue<Pending>()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var scheduled = false
    private var nextId = 0L
    private val partial = HashMap<LineKind, StringBuilder>()

    private val ansi = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]|\u001B\\][^\u0007]*\u0007")

    /** Thread-safe. [text] may contain several lines or a fragment of one. */
    fun write(kind: LineKind, text: String) {
        queue.add(Pending(kind, text))
        if (!scheduled) { scheduled = true; main.postDelayed(::drain, 50) }
    }

    fun line(kind: LineKind, text: String) = write(kind, text + "\n")

    private fun drain() {
        scheduled = false
        var n = 0
        while (n < 2000) {
            val p = queue.poll() ?: break
            n++
            val sb = partial.getOrPut(p.kind) { StringBuilder() }
            sb.append(p.text)
            var idx = sb.indexOf("\n")
            while (idx >= 0) {
                emit(p.kind, sb.substring(0, idx))
                sb.delete(0, idx + 1)
                idx = sb.indexOf("\n")
            }
        }
        val out = partial[LineKind.Out]; val err = partial[LineKind.Err]
        tail = Redactor.redact(clean((out?.toString().orEmpty()) + (err?.toString().orEmpty())))
        if (!queue.isEmpty()) { scheduled = true; main.postDelayed(::drain, 30) }
    }

    private fun clean(raw: String): String {
        var s = ansi.replace(raw, "")
        val cr = s.lastIndexOf('\r')
        if (cr >= 0) s = if (cr == s.length - 1) s.dropLast(1).substringAfterLast('\r') else s.substring(cr + 1)
        return s.filter { it == '\t' || !it.isISOControl() }
    }

    private fun emit(kind: LineKind, raw: String) {
        val text = Redactor.redact(clean(raw))
        lines.add(LogLine(nextId++, text, kind))
        if (lines.size > maxLines) { lines.removeRange(0, lines.size - maxLines); truncated = true }
    }

    /** Flushes a trailing partial line (call when a process ends). */
    fun flushPartial() {
        main.post {
            drain()
            for ((k, sb) in partial) if (sb.isNotEmpty()) { emit(k, sb.toString()); sb.clear() }
            tail = ""
        }
    }

    fun clear() { main.post { lines.clear(); partial.values.forEach { it.setLength(0) }; tail = ""; truncated = false } }

    fun plainText(): String = lines.joinToString("\n") { it.text }
}
