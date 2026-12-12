package com.bloomcode.ide.editor

enum class Tok { Keyword, Type, String, Number, Comment, Function, Constant, Annotation, Tag, Attribute, Property, Operator, Heading }

class Span(val start: Int, val end: Int, val kind: Tok)

/**
 * Hand-written lexers (no regex backtracking) that return colour spans for a document.
 * C-like languages share one table-driven lexer; HTML and CSS have dedicated ones. This is lexical highlighting,
 * not a parser, so it will never flag errors.
 */
object Highlighter {
    /** Above this size highlighting is skipped to keep typing responsive. */
    const val MAX_CHARS = 200_000

    fun highlight(text: String, lang: Language): List<Span> {
        if (text.length > MAX_CHARS) return emptyList()
        val out = ArrayList<Span>(text.length / 6 + 8)
        when (lang) {
            Language.HTML -> html(text, 0, text.length, out)
            Language.CSS -> css(text, 0, text.length, out)
            Language.MARKDOWN -> markdown(text, out)
            Language.PLAIN -> {}
            else -> clike(text, 0, text.length, specFor(lang), out)
        }
        return out
    }

    // ---- C-like -----------------------------------------------------------------------------------------------

    class Spec(
        val keywords: Set<String>,
        val types: Set<String> = emptySet(),
        val constants: Set<String> = emptySet(),
        val lineComments: List<String> = listOf("//"),
        val block: Boolean = true,
        val quotes: String = "\"'",
        val triple: Boolean = false,
        val backtick: Boolean = false,
        val annotations: Boolean = false,
        val preprocessor: Boolean = false,
        val capitalIsType: Boolean = true,
    )

    private fun set(s: String) = s.split(' ', '\n').filter { it.isNotEmpty() }.toSet()

    private val jsKeywords = set("""break case catch class const continue debugger default delete do else export extends finally for function if import in instanceof let new of return super switch this throw try typeof var void while with yield async await static get set from as""")
    private val tsKeywords = jsKeywords + set("""interface type enum implements namespace declare abstract readonly private protected public keyof infer is satisfies override""")
    private val tsTypes = set("string number boolean any unknown never object symbol bigint void Promise Array Record Partial Required Readonly Pick Omit Map Set")
    private val jsConsts = set("true false null undefined NaN Infinity")
    private val pyKeywords = set("""and as assert async await break class continue def del elif else except finally for from global if import in is lambda nonlocal not or pass raise return try while with yield match case""")
    private val pyConsts = set("True False None self cls")
    private val pyTypes = set("int str float bool list dict set tuple bytes object type range len print")
    private val javaKeywords = set("""abstract assert break case catch class continue default do else enum extends final finally for if implements import instanceof interface native new package private protected public return static strictfp super switch synchronized this throw throws transient try volatile while var record sealed permits yield""")
    private val javaTypes = set("int long short byte char float double boolean void String Object List Map Set Integer Long Double Boolean")
    private val cKeywords = set("""auto break case const continue default do else enum extern for goto if inline register restrict return sizeof static struct switch typedef union volatile while""")
    private val cTypes = set("int long short char float double void unsigned signed size_t bool FILE uint8_t uint16_t uint32_t uint64_t int8_t int16_t int32_t int64_t")
    private val cppKeywords = cKeywords + set("""alignas alignof catch class constexpr const_cast decltype delete dynamic_cast explicit export final friend mutable namespace new noexcept nullptr operator override private protected public reinterpret_cast static_assert static_cast template this throw try typeid typename using virtual concept requires co_await co_return co_yield""")
    private val cppTypes = cTypes + set("string vector map set unordered_map unique_ptr shared_ptr auto wchar_t")
    private val ktKeywords = set("""abstract annotation as break by catch class companion const constructor continue crossinline data do else enum expect external final finally for fun get if import in infix init inline inner interface internal is lateinit noinline object open operator out override package private protected public reified return sealed set super suspend tailrec this throw try typealias val var vararg when where while actual""")
    private val ktTypes = set("Int Long Short Byte Char Float Double Boolean String Unit Any Nothing List Map Set Array MutableList MutableMap MutableSet")
    private val ktConsts = set("true false null")
    private val cConsts = set("true false NULL nullptr")

    private val specs = HashMap<Language, Spec>()
    private fun specFor(lang: Language): Spec = specs.getOrPut(lang) {
        when (lang) {
            Language.JAVASCRIPT -> Spec(jsKeywords, constants = jsConsts, backtick = true)
            Language.TYPESCRIPT -> Spec(tsKeywords, tsTypes, jsConsts, backtick = true, annotations = true)
            Language.PYTHON -> Spec(pyKeywords, pyTypes, pyConsts, lineComments = listOf("#"), block = false, triple = true, annotations = true)
            Language.JAVA -> Spec(javaKeywords, javaTypes, set("true false null"), annotations = true)
            Language.C -> Spec(cKeywords, cTypes, cConsts, preprocessor = true, capitalIsType = false)
            Language.CPP -> Spec(cppKeywords, cppTypes, cConsts, preprocessor = true)
            Language.KOTLIN -> Spec(ktKeywords, ktTypes, ktConsts, triple = true, annotations = true)
            Language.JSON -> Spec(emptySet(), constants = set("true false null"), lineComments = emptyList(), block = false, quotes = "\"", capitalIsType = false)
            else -> Spec(emptySet())
        }
    }

    private fun isIdStart(c: Char) = c.isLetter() || c == '_' || c == '$'
    private fun isIdPart(c: Char) = c.isLetterOrDigit() || c == '_' || c == '$'

    fun clike(t: String, from: Int, to: Int, sp: Spec, out: MutableList<Span>) {
        var i = from
        var lineStart = true
        while (i < to) {
            val c = t[i]
            if (c == '\n') { lineStart = true; i++; continue }
            if (c == ' ' || c == '\t' || c == '\r') { i++; continue }
            val wasLineStart = lineStart
            lineStart = false

            // comments
            var handled = false
            for (lc in sp.lineComments) {
                if (t.startsWith(lc, i) && i + lc.length <= to) {
                    var e = i; while (e < to && t[e] != '\n') e++
                    out += Span(i, e, Tok.Comment); i = e; handled = true; break
                }
            }
            if (handled) continue
            if (sp.block && c == '/' && i + 1 < to && t[i + 1] == '*') {
                val e = t.indexOf("*/", i + 2).let { if (it < 0 || it + 2 > to) to else it + 2 }
                out += Span(i, e, Tok.Comment); i = e; continue
            }
            if (sp.preprocessor && c == '#' && wasLineStart) {
                var e = i; while (e < to && t[e] != '\n') e++
                out += Span(i, e, Tok.Annotation); i = e; continue
            }
            // strings
            if (sp.triple && (c == '"' || c == '\'') && t.startsWith("$c$c$c", i)) {
                val q = "$c$c$c"
                val e = t.indexOf(q, i + 3).let { if (it < 0 || it + 3 > to) to else it + 3 }
                out += Span(i, e, Tok.String); i = e; continue
            }
            if (c in sp.quotes || (sp.backtick && c == '`')) {
                var e = i + 1
                val multi = c == '`'
                while (e < to) {
                    val d = t[e]
                    if (d == '\\') { e += 2; continue }
                    if (d == c) { e++; break }
                    if (d == '\n' && !multi) break
                    e++
                }
                if (e > to) e = to
                out += Span(i, e, Tok.String); i = e; continue
            }
            // numbers
            if (c.isDigit() || (c == '.' && i + 1 < to && t[i + 1].isDigit())) {
                var e = i + 1
                while (e < to && (t[e].isLetterOrDigit() || t[e] == '.' || t[e] == '_')) e++
                out += Span(i, e, Tok.Number); i = e; continue
            }
            // annotations
            if (sp.annotations && c == '@' && i + 1 < to && isIdStart(t[i + 1])) {
                var e = i + 1; while (e < to && (isIdPart(t[e]) || t[e] == '.')) e++
                out += Span(i, e, Tok.Annotation); i = e; continue
            }
            // identifiers
            if (isIdStart(c)) {
                var e = i + 1
                while (e < to && isIdPart(t[e])) e++
                val w = t.substring(i, e)
                val kind = when {
                    w in sp.keywords -> Tok.Keyword
                    w in sp.constants -> Tok.Constant
                    w in sp.types -> Tok.Type
                    nextNonSpace(t, e, to) == '(' -> Tok.Function
                    sp.capitalIsType && w[0].isUpperCase() && w.length > 1 && w.any { it.isLowerCase() } -> Tok.Type
                    else -> null
                }
                if (kind != null) out += Span(i, e, kind)
                i = e; continue
            }
            i++
        }
    }

    private fun nextNonSpace(t: String, from: Int, to: Int): Char {
        var i = from
        while (i < to && (t[i] == ' ' || t[i] == '\t')) i++
        return if (i < to) t[i] else '\u0000'
    }

    // ---- HTML -------------------------------------------------------------------------------------------------

    fun html(t: String, from: Int, to: Int, out: MutableList<Span>) {
        var i = from
        while (i < to) {
            val c = t[i]
            if (c != '<') {
                if (c == '&') {
                    val e = t.indexOf(';', i)
                    if (e in (i + 2)..minOf(to - 1, i + 10)) { out += Span(i, e + 1, Tok.Constant); i = e + 1; continue }
                }
                i++; continue
            }
            if (t.startsWith("<!--", i)) {
                val e = t.indexOf("-->", i + 4).let { if (it < 0 || it + 3 > to) to else it + 3 }
                out += Span(i, e, Tok.Comment); i = e; continue
            }
            if (i + 1 >= to) break
            val n = t[i + 1]
            if (n == '!' || n == '?') {
                var e = i; while (e < to && t[e] != '>') e++
                if (e < to) e++
                out += Span(i, e, Tok.Annotation); i = e; continue
            }
            if (!(n.isLetter() || n == '/')) { i++; continue }
            // tag name
            var p = i + 1
            if (t[p] == '/') p++
            val nameStart = p
            while (p < to && (t[p].isLetterOrDigit() || t[p] == '-' || t[p] == ':' || t[p] == '.')) p++
            out += Span(i, p, Tok.Tag)
            val name = t.substring(nameStart, p).lowercase()
            // attributes
            while (p < to && t[p] != '>') {
                val ch = t[p]
                when {
                    ch == '"' || ch == '\'' -> {
                        var e = p + 1; while (e < to && t[e] != ch) e++
                        if (e < to) e++
                        out += Span(p, e, Tok.String); p = e
                    }
                    ch.isLetter() || ch == '@' || ch == ':' || ch == '_' -> {
                        var e = p + 1; while (e < to && (t[e].isLetterOrDigit() || t[e] == '-' || t[e] == '_' || t[e] == ':' || t[e] == '.')) e++
                        out += Span(p, e, Tok.Attribute); p = e
                    }
                    else -> p++
                }
            }
            if (p < to) { out += Span(p, p + 1, Tok.Tag); p++ }
            i = p
            // embedded <script> / <style>
            val closing = t[nameStart - 1] == '/'
            val selfClosed = i >= 2 && t[i - 2] == '/'
            if (!closing && !selfClosed && (name == "script" || name == "style")) {
                val closeTag = "</$name"
                var e = t.indexOf(closeTag, i, ignoreCase = true)
                if (e < 0 || e > to) e = to
                if (name == "script") clike(t, i, e, specFor(Language.JAVASCRIPT), out) else css(t, i, e, out)
                i = e
            }
        }
    }

    // ---- CSS --------------------------------------------------------------------------------------------------

    fun css(t: String, from: Int, to: Int, out: MutableList<Span>) {
        var i = from
        var depth = 0
        var inValue = false
        while (i < to) {
            val c = t[i]
            when {
                c == '/' && i + 1 < to && t[i + 1] == '*' -> {
                    val e = t.indexOf("*/", i + 2).let { if (it < 0 || it + 2 > to) to else it + 2 }
                    out += Span(i, e, Tok.Comment); i = e
                }
                c == '"' || c == '\'' -> {
                    var e = i + 1; while (e < to && t[e] != c && t[e] != '\n') { if (t[e] == '\\') e++; e++ }
                    if (e < to && t[e] == c) e++
                    e = minOf(e, to)
                    out += Span(i, e, Tok.String); i = e
                }
                c == '{' -> { depth++; inValue = false; i++ }
                c == '}' -> { depth = maxOf(0, depth - 1); inValue = false; i++ }
                c == ';' -> { inValue = false; i++ }
                c == ':' && depth > 0 && !inValue -> { inValue = true; i++ }
                c == '@' -> {
                    var e = i + 1; while (e < to && (t[e].isLetter() || t[e] == '-')) e++
                    out += Span(i, e, Tok.Keyword); i = e
                }
                c == '#' && inValue -> {
                    var e = i + 1; while (e < to && t[e].isLetterOrDigit()) e++
                    out += Span(i, e, Tok.Number); i = e
                }
                (c.isDigit() || (c == '.' && i + 1 < to && t[i + 1].isDigit())) && (inValue) -> {
                    var e = i + 1; while (e < to && (t[e].isLetterOrDigit() || t[e] == '.' || t[e] == '%')) e++
                    out += Span(i, e, Tok.Number); i = e
                }
                c.isLetter() || c == '-' || c == '_' || ((c == '.' || c == '#') && depth == 0) -> {
                    var e = i + 1
                    while (e < to && (t[e].isLetterOrDigit() || t[e] == '-' || t[e] == '_')) e++
                    val kind = when {
                        depth > 0 && inValue -> if (nextNonSpace(t, e, to) == '(') Tok.Function else null
                        depth > 0 -> Tok.Property
                        c == '.' || c == '#' -> Tok.Type
                        else -> Tok.Tag
                    }
                    if (kind != null) out += Span(i, e, kind)
                    i = e
                }
                else -> i++
            }
        }
    }

    // ---- Markdown ---------------------------------------------------------------------------------------------

    private fun markdown(t: String, out: MutableList<Span>) {
        var i = 0
        var inFence = false
        while (i < t.length) {
            var e = t.indexOf('\n', i); if (e < 0) e = t.length
            val line = t.substring(i, e)
            if (line.startsWith("```")) { inFence = !inFence; out += Span(i, e, Tok.Comment) }
            else if (inFence) out += Span(i, e, Tok.String)
            else if (line.startsWith("#")) out += Span(i, e, Tok.Heading)
            else if (line.startsWith("> ")) out += Span(i, e, Tok.Comment)
            i = e + 1
        }
    }
}
