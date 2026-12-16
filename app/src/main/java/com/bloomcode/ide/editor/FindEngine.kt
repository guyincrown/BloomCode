package com.bloomcode.ide.editor

class FindOptions(val query: String, val caseSensitive: Boolean = false, val regex: Boolean = false, val wholeWord: Boolean = false)

object FindEngine {
    const val MAX_MATCHES = 5000

    class Result(val matches: List<IntRange>, val error: String?)

    private fun build(o: FindOptions): Regex? {
        if (o.query.isEmpty()) return null
        var p = if (o.regex) o.query else Regex.escape(o.query)
        if (o.wholeWord) p = "\\b(?:$p)\\b"
        val opts = if (o.caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
        return Regex(p, opts + RegexOption.MULTILINE)
    }

    fun find(text: String, o: FindOptions): Result {
        val rx = try { build(o) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { return Result(emptyList(), "Invalid regular expression") } ?: return Result(emptyList(), null)
        val out = ArrayList<IntRange>()
        try {
            for (m in rx.findAll(text)) {
                if (m.value.isEmpty()) continue
                out += m.range
                if (out.size >= MAX_MATCHES) break
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { return Result(emptyList(), "Search failed") }
        return Result(out, null)
    }

    /** Replaces one match range. In regex mode, $1-style groups are honoured. */
    fun replaceOne(text: String, range: IntRange, o: FindOptions, replacement: String): Pair<String, Int> {
        val found = text.substring(range)
        val rep = if (o.regex) try { build(o)!!.replaceFirst(found, replacement) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { replacement } else replacement
        return text.replaceRange(range.first, range.last + 1, rep) to range.first + rep.length
    }

    fun replaceAll(text: String, o: FindOptions, replacement: String): Pair<String, Int> {
        val rx = try { build(o) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null } ?: return text to 0
        var count = 0
        val out = rx.replace(text) { m ->
            if (m.value.isEmpty()) m.value
            else { count++; if (o.regex) m.groupValues.let { g -> Regex("\\$(\\d)").replace(replacement) { r -> g.getOrNull(r.groupValues[1].toInt()) ?: "" } } else replacement }
        }
        return out to count
    }
}

/** Light formatting that is safe for every language: no semantic rewriting. */
object CodeFormatter {
    /** Re-indents brace-structured languages, trims trailing spaces and ensures a final newline. */
    fun format(text: String, lang: Language, indentUnit: String): String {
        val base = text.replace("\r\n", "\n").split("\n").joinToString("\n") { it.trimEnd() }
        val braced = lang in setOf(Language.JAVASCRIPT, Language.TYPESCRIPT, Language.JAVA, Language.C, Language.CPP, Language.KOTLIN, Language.CSS)
        if (lang == Language.JSON) return prettyJson(base, indentUnit) ?: (base.trimEnd() + "\n")
        val body = if (braced) reindent(base, indentUnit) else base.replace("\t", indentUnit.takeIf { it.isNotBlank() } ?: "    ").let { if (lang == Language.PYTHON || lang == Language.PLAIN || lang == Language.MARKDOWN) base else it }
        return body.trimEnd('\n') + "\n"
    }

    private fun reindent(text: String, unit: String): String {
        val sb = StringBuilder(); var depth = 0
        var inBlock = false
        for (raw in text.split("\n")) {
            val line = raw.trim()
            if (line.isEmpty()) { sb.append('\n'); continue }
            var opens = 0; var closes = 0; var leadingClose = 0
            var i = 0; var inStr: Char? = null; var seenNonClose = false
            while (i < line.length) {
                val c = line[i]
                if (inBlock) { if (c == '*' && line.getOrNull(i + 1) == '/') { inBlock = false; i++ } }
                else if (inStr != null) { if (c == '\\') i++ else if (c == inStr) inStr = null }
                else when {
                    c == '/' && line.getOrNull(i + 1) == '/' -> i = line.length
                    c == '/' && line.getOrNull(i + 1) == '*' -> { inBlock = true; i++ }
                    c == '"' || c == '\'' || c == '`' -> { inStr = c; seenNonClose = true }
                    c == '{' || c == '(' || c == '[' -> { opens++; seenNonClose = true }
                    c == '}' || c == ')' || c == ']' -> { closes++; if (!seenNonClose) leadingClose++ }
                    !c.isWhitespace() -> seenNonClose = true
                }
                i++
            }
            if (inStr == '`') inStr = null
            val d = (depth - leadingClose).coerceAtLeast(0)
            sb.append(unit.repeat(d)).append(line).append('\n')
            depth = (depth + opens - closes).coerceAtLeast(0)
        }
        return sb.toString().trimEnd('\n')
    }

    private fun prettyJson(text: String, unit: String): String? {
        // Minimal, dependency-free pretty printer; returns null when the text is not balanced JSON-like.
        val sb = StringBuilder(); var depth = 0; var inStr = false; var i = 0
        fun nl() { sb.append('\n').append(unit.repeat(depth)) }
        while (i < text.length) {
            val c = text[i]
            if (inStr) { sb.append(c); if (c == '\\' && i + 1 < text.length) { i++; sb.append(text[i]) } else if (c == '"') inStr = false }
            else when (c) {
                '"' -> { inStr = true; sb.append(c) }
                '{', '[' -> {
                    val close = if (c == '{') '}' else ']'
                    var j = i + 1; while (j < text.length && text[j].isWhitespace()) j++
                    if (j < text.length && text[j] == close) { sb.append(c).append(close); i = j } else { sb.append(c); depth++; nl() }
                }
                '}', ']' -> { depth--; if (depth < 0) return null; nl(); sb.append(c) }
                ',' -> { sb.append(c); nl() }
                ':' -> sb.append(": ")
                ' ', '\n', '\t', '\r' -> {}
                else -> sb.append(c)
            }
            i++
        }
        return if (depth == 0 && !inStr) sb.toString() + "\n" else null
    }
}
