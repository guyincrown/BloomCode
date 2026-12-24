package com.bloomcode.ide.data

/** Reads and edits .env text while keeping comments, blank lines and order. Pure Kotlin. */
object EnvFile {
    class Entry(val key: String, val value: String, val first: Int, val last: Int, val exported: Boolean)

    private val KEY = Regex("[A-Za-z_][A-Za-z0-9_]*")
    private val INLINE_COMMENT = Regex("\\s+#.*$")

    fun isValidKey(key: String) = KEY.matches(key)
    fun isEnvName(name: String) = name == ".env" || name.startsWith(".env.") || name.endsWith(".env")

    private fun lines(text: String): List<String> =
        text.removePrefix("\uFEFF").replace("\r\n", "\n").removeSuffix("\n").let { if (it.isEmpty()) emptyList() else it.split("\n") }

    fun entries(text: String): List<Entry> {
        val all = lines(text)
        val out = ArrayList<Entry>()
        var i = 0
        while (i < all.size) {
            val start = i
            var s = all[i].trimStart()
            i++
            if (s.isEmpty() || s.startsWith("#")) continue
            val exported = s.startsWith("export ")
            if (exported) s = s.removePrefix("export ").trimStart()
            val eq = s.indexOf('=')
            if (eq <= 0) continue
            val key = s.substring(0, eq).trim()
            if (!isValidKey(key)) continue
            val raw = s.substring(eq + 1).trimStart()
            val quote = raw.firstOrNull()
            var value: String? = null
            if (quote == '"' || quote == '\'' || quote == '`') {
                var body = raw.substring(1)
                var end = closing(body, quote)
                var next = i
                // A quoted value may run over several lines (private keys, for example).
                while (end < 0 && next < all.size) {
                    body += "\n" + all[next]
                    next++
                    end = closing(body, quote)
                }
                if (end >= 0) {
                    val inner = body.substring(0, end)
                    value = if (quote == '"') unescape(inner) else inner
                    i = next
                }
            }
            out += Entry(key, value ?: raw.replace(INLINE_COMMENT, "").trim(), start, i - 1, exported)
        }
        return out
    }

    private fun closing(body: String, quote: Char): Int {
        var k = 0
        while (k < body.length) {
            if (quote == '"' && body[k] == '\\') { k += 2; continue }
            if (body[k] == quote) return k
            k++
        }
        return -1
    }

    private fun unescape(s: String): String {
        val out = StringBuilder()
        var k = 0
        while (k < s.length) {
            val c = s[k]
            if (c == '\\' && k + 1 < s.length) {
                when (val n = s[k + 1]) {
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    't' -> out.append('\t')
                    '"', '\\' -> out.append(n)
                    else -> out.append(c).append(n)
                }
                k += 2
            } else { out.append(c); k++ }
        }
        return out.toString()
    }

    fun encode(value: String): String {
        if (value.none { it.isWhitespace() || it in "#\"'`\\" }) return value
        if ('\n' !in value && '\r' !in value && '\'' !in value) return "'$value'"
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r") + "\""
    }

    /** The variables in the file. When a key is repeated, the last one wins. */
    fun toMap(text: String): Map<String, String> = entries(text).associate { it.key to it.value }

    /** Adds [key] or replaces it where it already stands. */
    fun set(text: String, key: String, value: String): String {
        require(isValidKey(key)) { "Invalid variable name: $key" }
        val all = lines(text).toMutableList()
        val hits = entries(text).filter { it.key == key }
        val keep = hits.lastOrNull()
        val line = (if (keep?.exported == true) "export " else "") + "$key=${encode(value)}"
        if (keep == null) all.add(line) else hits.asReversed().forEach { h ->
            repeat(h.last - h.first + 1) { all.removeAt(h.first) }
            if (h === keep) all.add(h.first, line)
        }
        return all.joinToString("\n") + "\n"
    }

    fun remove(text: String, key: String): String {
        val all = lines(text).toMutableList()
        entries(text).filter { it.key == key }.asReversed().forEach { h -> repeat(h.last - h.first + 1) { all.removeAt(h.first) } }
        return if (all.isEmpty()) "" else all.joinToString("\n") + "\n"
    }
}
