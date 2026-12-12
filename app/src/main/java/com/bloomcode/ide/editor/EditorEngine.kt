package com.bloomcode.ide.editor

/** Plain text + selection, independent of Compose so the editing rules can be unit-tested. */
data class EditState(val text: String, val selStart: Int, val selEnd: Int = selStart) {
    val collapsed get() = selStart == selEnd
}

object EditorEngine {
    private const val OPEN = "([{"
    private const val CLOSE = ")]}"

    fun lineStart(t: String, pos: Int): Int { var i = pos.coerceIn(0, t.length); while (i > 0 && t[i - 1] != '\n') i--; return i }
    fun lineEnd(t: String, pos: Int): Int { var i = pos.coerceIn(0, t.length); while (i < t.length && t[i] != '\n') i++; return i }
    fun indentOf(t: String, pos: Int): String {
        val s = lineStart(t, pos); var e = s
        while (e < t.length && (t[e] == ' ' || t[e] == '\t')) e++
        return t.substring(s, e)
    }

    /**
     * Applies smart-typing rules after the user (or IME) turned [old] into [new].
     * Only a single typed character at a collapsed caret is rewritten; every other edit (paste, delete, IME
     * composition) is passed through untouched.
     */
    fun onTyped(old: EditState, new: EditState, lang: Language, indentUnit: String, autoIndent: Boolean, autoClose: Boolean): EditState {
        if (!old.collapsed || !new.collapsed) return new
        if (new.text.length != old.text.length + 1) return new
        val pos = old.selStart
        if (new.selStart != pos + 1 || pos >= new.text.length) return new
        if (new.text.substring(0, pos) != old.text.substring(0, pos) || new.text.substring(pos + 1) != old.text.substring(pos)) return new
        val ch = new.text[pos]
        val t = old.text
        val next = t.getOrNull(pos)
        val prev = t.getOrNull(pos - 1)

        if (ch == '\n' && autoIndent) {
            val base = indentOf(t, pos)
            val before = t.substring(lineStart(t, pos), pos).trimEnd()
            val opens = before.lastOrNull()?.let { it in OPEN || (it == ':' && lang == Language.PYTHON) } == true
            val between = before.lastOrNull()?.let { it in OPEN } == true && next != null && next in CLOSE && CLOSE.indexOf(next) == OPEN.indexOf(before.last())
            return when {
                between -> {
                    val mid = base + indentUnit
                    val s = t.substring(0, pos) + "\n" + mid + "\n" + base + t.substring(pos)
                    EditState(s, pos + 1 + mid.length)
                }
                opens -> {
                    val ins = "\n" + base + indentUnit
                    EditState(t.substring(0, pos) + ins + t.substring(pos), pos + ins.length)
                }
                else -> {
                    val ins = "\n" + base
                    EditState(t.substring(0, pos) + ins + t.substring(pos), pos + ins.length)
                }
            }
        }
        if (!autoClose) return new
        if (ch in OPEN && lang != Language.PLAIN && lang != Language.MARKDOWN) {
            if (next == null || next.isWhitespace() || next in CLOSE || next == ',' || next == ';') {
                val close = CLOSE[OPEN.indexOf(ch)]
                return EditState(t.substring(0, pos) + ch + close + t.substring(pos), pos + 1)
            }
            return new
        }
        if (ch in CLOSE && next == ch) return EditState(t, pos + 1)
        if (ch == '"' || ch == '\'' || ch == '`') {
            if (next == ch) return EditState(t, pos + 1)
            val wordBefore = prev != null && (prev.isLetterOrDigit() || prev == '_')
            if (wordBefore) return new
            if (ch == '\'' && (lang == Language.PLAIN || lang == Language.MARKDOWN)) return new
            if (next == null || next.isWhitespace() || next in CLOSE || next == ',' || next == ';') {
                return EditState(t.substring(0, pos) + ch + ch + t.substring(pos), pos + 1)
            }
        }
        return new
    }

    /** Backspace between an empty pair "()" removes both characters. Returns null when the rule does not apply. */
    fun smartBackspace(s: EditState): EditState? {
        if (!s.collapsed || s.selStart == 0 || s.selStart >= s.text.length) return null
        val a = s.text[s.selStart - 1]; val b = s.text[s.selStart]
        val pair = (a in OPEN && b == CLOSE[OPEN.indexOf(a)]) || (a == b && (a == '"' || a == '\'' || a == '`'))
        if (!pair) return null
        return EditState(s.text.removeRange(s.selStart - 1, s.selStart + 1), s.selStart - 1)
    }

    /** Index of the bracket matching the one at [pos], or -1. Skips nothing: purely structural, ignoring strings. */
    fun matchBracket(t: String, pos: Int): Int {
        if (pos !in t.indices) return -1
        val c = t[pos]
        val o = OPEN.indexOf(c); val cl = CLOSE.indexOf(c)
        if (o < 0 && cl < 0) return -1
        val limit = 200_000
        if (o >= 0) {
            var depth = 0; var i = pos
            val end = minOf(t.length, pos + limit)
            while (i < end) {
                val d = t[i]
                if (d == c) depth++ else if (d == CLOSE[o]) { depth--; if (depth == 0) return i }
                i++
            }
        } else {
            var depth = 0; var i = pos
            val start = maxOf(0, pos - limit)
            while (i >= start) {
                val d = t[i]
                if (d == c) depth++ else if (d == OPEN[cl]) { depth--; if (depth == 0) return i }
                i--
            }
        }
        return -1
    }

    /** Position of the bracket to highlight for the caret at [caret] (the one before, else the one after). */
    fun bracketAtCaret(t: String, caret: Int): Int {
        if (caret > 0 && caret - 1 < t.length && (t[caret - 1] in OPEN || t[caret - 1] in CLOSE)) return caret - 1
        if (caret < t.length && (t[caret] in OPEN || t[caret] in CLOSE)) return caret
        return -1
    }

    /** Indents or outdents every line touched by the selection. */
    fun indentSelection(s: EditState, unit: String, outdent: Boolean): EditState {
        val t = s.text
        val a = lineStart(t, minOf(s.selStart, s.selEnd))
        val bPos = maxOf(s.selStart, s.selEnd)
        val b = lineEnd(t, if (bPos > a && bPos > 0 && t.getOrNull(bPos - 1) == '\n') bPos - 1 else bPos)
        val lines = t.substring(a, b).split("\n")
        var startDelta = 0; var totalDelta = 0
        val out = lines.mapIndexed { idx, line ->
            val nl: String
            if (!outdent) nl = unit + line
            else {
                var r = 0
                while (r < unit.length && r < line.length && (line[r] == ' ' || line[r] == '\t')) r++
                nl = line.substring(r)
            }
            val d = nl.length - line.length
            if (idx == 0) startDelta = d
            totalDelta += d
            nl
        }
        val newText = t.substring(0, a) + out.joinToString("\n") + t.substring(b)
        val ns = (s.selStart + (if (s.selStart >= a) startDelta else 0)).coerceAtLeast(a)
        val ne = (s.selEnd + totalDelta).coerceAtLeast(ns)
        return if (s.collapsed) EditState(newText, ns) else EditState(newText, ns, ne)
    }

    /** Toggles a line comment on every line touched by the selection. */
    fun toggleComment(s: EditState, lang: Language): EditState {
        val marker = when (lang) {
            Language.PYTHON -> "#"
            Language.JAVASCRIPT, Language.TYPESCRIPT, Language.JAVA, Language.C, Language.CPP, Language.KOTLIN -> "//"
            else -> return s
        }
        val t = s.text
        val a = lineStart(t, minOf(s.selStart, s.selEnd))
        val b = lineEnd(t, maxOf(s.selStart, s.selEnd))
        val lines = t.substring(a, b).split("\n")
        val allCommented = lines.filter { it.isNotBlank() }.all { it.trimStart().startsWith(marker) }
        val out = lines.map { l ->
            if (l.isBlank()) l
            else if (allCommented) { val i = l.indexOf(marker); val rest = l.substring(i + marker.length); l.substring(0, i) + rest.removePrefix(" ") }
            else { val ind = l.length - l.trimStart().length; l.substring(0, ind) + marker + " " + l.substring(ind) }
        }
        val nt = t.substring(0, a) + out.joinToString("\n") + t.substring(b)
        return EditState(nt, a, a + out.joinToString("\n").length)
    }
}

/** Snapshot-based undo/redo with typing coalescing and a memory budget. */
class UndoStack(private val maxChars: Long = 12_000_000L) {
    private val past = ArrayDeque<EditState>()
    private val future = ArrayDeque<EditState>()
    private var lastPushAt = 0L
    private var budget = 0L

    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    /** Call BEFORE replacing [before] with a different text. [now] is a monotonic clock in ms. */
    fun record(before: EditState, after: EditState, now: Long) {
        if (before.text == after.text) return
        val typing = kotlin.math.abs(after.text.length - before.text.length) <= 1 && !after.text.endsWith("\n") &&
            after.text.getOrNull(after.selStart - 1) != '\n'
        if (!(typing && past.isNotEmpty() && now - lastPushAt < 800)) {
            past.addLast(before); budget += before.text.length
            while (past.size > 400 || (budget > maxChars && past.size > 1)) budget -= past.removeFirst().text.length
        }
        // A newline (or any non-typing edit) closes the group: the next keystroke starts a new undo step.
        lastPushAt = if (typing) now else Long.MIN_VALUE / 2
        future.clear()
    }

    fun undo(current: EditState): EditState? {
        val prev = past.removeLastOrNull() ?: return null
        budget -= prev.text.length
        future.addLast(current)
        lastPushAt = 0
        return prev
    }

    fun redo(current: EditState): EditState? {
        val next = future.removeLastOrNull() ?: return null
        past.addLast(current); budget += current.text.length
        lastPushAt = 0
        return next
    }

    fun clear() { past.clear(); future.clear(); budget = 0 }
}
