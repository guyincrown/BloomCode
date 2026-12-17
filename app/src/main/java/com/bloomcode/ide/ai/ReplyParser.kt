package com.bloomcode.ide.ai

import com.bloomcode.ide.data.ProjectFiles
import com.bloomcode.ide.data.ReadResult
import com.bloomcode.ide.editor.Language
import java.io.File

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
