package com.bloomcode.ide.forge.codegen

/** The part of Discord's markdown that changes how a message looks. No UI code here, so it can be unit tested. */
object DiscordMarkdown {
    enum class Kind { Text, H1, H2, H3, Subtext, Quote, Bullet, Code }

    data class Span(
        val text: String, val bold: Boolean = false, val italic: Boolean = false, val underline: Boolean = false,
        val strike: Boolean = false, val code: Boolean = false, val spoiler: Boolean = false, val link: String? = null,
    )

    data class Line(val kind: Kind, val spans: List<Span>, val indent: Int = 0)

    private val HEADING = Regex("""^(#{1,3}) +(.+)$""")
    private val BULLET = Regex("""^( *)[-*] +(.+)$""")
    private val NUMBER = Regex("""^( *)(\d+\.) +(.+)$""")
    private val URL = Regex("""^https?://[^\s<>]*[^\s<>.,:;"')\]*_~|]""")

    /** [blocks] = false for places where Discord only styles text, such as embed titles. */
    fun parse(text: String, blocks: Boolean = true): List<Line> {
        val out = ArrayList<Line>()
        val lines = text.replace("\r\n", "\n").split('\n')
        var i = 0
        var quoteRest = false
        while (i < lines.size) {
            var raw = lines[i]
            if (!blocks) { out += Line(Kind.Text, inline(raw)); i++; continue }
            if (raw.trimStart().startsWith("```")) {
                val close = (i + 1 until lines.size).firstOrNull { lines[it].trimEnd().endsWith("```") }
                if (close != null) {
                    val last = lines[close].trimEnd().removeSuffix("```")
                    val body = lines.subList(i + 1, close) + listOfNotNull(last.ifEmpty { null })
                    out += Line(Kind.Code, listOf(Span(body.joinToString("\n"), code = true)))
                    i = close + 1
                    continue
                }
            }
            if (raw.startsWith(">>> ")) { quoteRest = true; raw = raw.substring(4) }
            val heading = HEADING.find(raw)
            val bullet = BULLET.find(raw)
            val number = NUMBER.find(raw)
            out += when {
                quoteRest -> Line(Kind.Quote, inline(raw))
                raw.startsWith("> ") -> Line(Kind.Quote, inline(raw.substring(2)))
                raw.startsWith("-# ") -> Line(Kind.Subtext, inline(raw.substring(3)))
                heading != null -> Line(listOf(Kind.H1, Kind.H2, Kind.H3)[heading.groupValues[1].length - 1], inline(heading.groupValues[2]))
                bullet != null -> Line(Kind.Bullet, listOf(Span("• ")) + inline(bullet.groupValues[2]), bullet.groupValues[1].length / 2)
                number != null -> Line(Kind.Bullet, listOf(Span(number.groupValues[2] + " ")) + inline(number.groupValues[3]), number.groupValues[1].length / 2)
                else -> Line(Kind.Text, inline(raw))
            }
            i++
        }
        return out
    }

    fun inline(text: String, style: Span = Span("")): List<Span> {
        val out = ArrayList<Span>()
        val plain = StringBuilder()
        fun flush() { if (plain.isNotEmpty()) { out += style.copy(text = plain.toString()); plain.clear() } }

        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length && !text[i + 1].isLetterOrDigit() && !text[i + 1].isWhitespace()) {
                plain.append(text[i + 1]); i += 2; continue
            }
            if (c == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) { flush(); out += style.copy(text = text.substring(i + 1, end), code = true); i = end + 1; continue }
            }
            if (c == '[') {
                val link = maskedLink(text, i)
                if (link != null) { flush(); out += inline(link.first, style.copy(link = link.second)); i = link.third; continue }
            }
            if (c == '<' || c == 'h') {
                val start = if (c == '<') i + 1 else i
                val url = URL.find(text.substring(start))?.value
                if (url != null && (c == 'h' || text.getOrNull(start + url.length) == '>')) {
                    flush(); out += style.copy(text = url, link = style.link ?: url)
                    i = start + url.length + (if (c == '<') 1 else 0); continue
                }
            }
            val mark = listOf("***", "**", "__", "~~", "||", "*", "_").firstOrNull { text.startsWith(it, i) }
            if (mark != null) {
                val end = closing(text, i, mark)
                if (end > 0) {
                    flush()
                    val next = when (mark) {
                        "***" -> style.copy(bold = true, italic = true)
                        "**" -> style.copy(bold = true)
                        "__" -> style.copy(underline = true)
                        "~~" -> style.copy(strike = true)
                        "||" -> style.copy(spoiler = true)
                        else -> style.copy(italic = true)
                    }
                    out += inline(text.substring(i + mark.length, end), next)
                    i = end + mark.length
                } else {
                    plain.append(mark); i += mark.length
                }
                continue
            }
            plain.append(c); i++
        }
        flush()
        return out
    }

    /** Where [mark], opened at [at], closes. -1 when it is just ordinary text (like the _ in snake_case). */
    private fun closing(text: String, at: Int, mark: String): Int {
        val from = at + mark.length
        if (mark == "_" && at > 0 && text[at - 1].isLetterOrDigit()) return -1
        if (mark == "*" && text.getOrNull(from)?.isWhitespace() != false) return -1
        var end = text.indexOf(mark, from + 1)
        while (end >= 0 && mark == "_" && text.getOrNull(end + 1)?.isLetterOrDigit() == true) end = text.indexOf(mark, end + 1)
        // In "**a *b***" the bold closes at the end of the run of stars, not the start of it.
        while (end >= 0 && mark.length == 2 && text.getOrNull(end + 2) == mark[0]) end++
        return end
    }

    /** [label](url) starting at [at]: label, url and the index just after it. */
    private fun maskedLink(text: String, at: Int): Triple<String, String, Int>? {
        val mid = text.indexOf("](", at + 1)
        if (mid <= at + 1) return null
        var depth = 0
        var i = mid + 2
        while (i < text.length && !(text[i] == ')' && depth == 0)) {
            if (text[i] == '(') depth++ else if (text[i] == ')') depth--
            i++
        }
        if (i >= text.length) return null
        val url = text.substring(mid + 2, i).trim().removeSurrounding("<", ">")
        if (!url.startsWith("http://") && !url.startsWith("https://")) return null
        return Triple(text.substring(at + 1, mid), url, i + 1)
    }
}
