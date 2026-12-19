package com.bloomcode.ide.editor

/** `insert` may contain a single "$0" marking where the caret goes afterwards. */
data class Suggestion(val label: String, val insert: String, val detail: String)

/**
 * Dictionary-based completion: language keywords and snippets, well-known APIs for Node.js / discord.js,
 * and identifiers already present in the file. It does not understand types or imports.
 */
object Completion {
    data class Result(val prefix: String, val items: List<Suggestion>)

    private fun kw(words: String, detail: String = "keyword") = words.split(' ').filter { it.isNotEmpty() }.map { Suggestion(it, it, detail) }

    private val jsSnippets = listOf(
        Suggestion("function", "function \$0() {\n}", "snippet"),
        Suggestion("for", "for (let i = 0; i < \$0; i++) {\n}", "snippet"),
        Suggestion("forof", "for (const \$0 of ) {\n}", "snippet"),
        Suggestion("if", "if (\$0) {\n}", "snippet"),
        Suggestion("trycatch", "try {\n  \$0\n} catch (err) {\n  console.error(err);\n}", "snippet"),
        Suggestion("console.log", "console.log(\$0);", "Node / browser"),
        Suggestion("console.error", "console.error(\$0);", "Node / browser"),
        Suggestion("require", "const \$0 = require('');", "Node.js"),
        Suggestion("module.exports", "module.exports = \$0;", "Node.js"),
        Suggestion("process.env", "process.env.\$0", "Node.js"),
        Suggestion("setTimeout", "setTimeout(() => {\n  \$0\n}, 1000);", "global"),
        Suggestion("setInterval", "setInterval(() => {\n  \$0\n}, 1000);", "global"),
        Suggestion("async function", "async function \$0() {\n}", "snippet"),
        Suggestion("addEventListener", "addEventListener('\$0', (event) => {\n});", "DOM"),
        Suggestion("document.querySelector", "document.querySelector('\$0')", "DOM"),
        Suggestion("JSON.stringify", "JSON.stringify(\$0)", "global"),
        Suggestion("JSON.parse", "JSON.parse(\$0)", "global"),
        Suggestion("Promise", "new Promise((resolve, reject) => {\n  \$0\n})", "global"),
    )
    private val discordJs = listOf(
        "Client", "GatewayIntentBits", "Events", "EmbedBuilder", "SlashCommandBuilder", "REST", "Routes", "ActionRowBuilder",
        "ButtonBuilder", "ButtonStyle", "PermissionFlagsBits", "ActivityType", "Collection", "Partials", "ModalBuilder",
        "TextInputBuilder", "TextInputStyle", "StringSelectMenuBuilder", "MessageFlags", "ChannelType",
        "interaction.reply", "interaction.deferReply", "interaction.editReply", "interaction.followUp", "client.login",
        "client.once", "client.on", "client.user", "client.guilds", "client.channels", "message.reply", "message.content",
    ).map { Suggestion(it, it, "discord.js") }

    private val tsExtra = kw("interface type enum implements namespace readonly private protected public abstract keyof string number boolean unknown never any")
    private val py = kw("def class import from as if elif else for while try except finally with lambda return yield pass break continue raise assert global nonlocal async await in is not and or None True False print len range enumerate zip open") +
        listOf(Suggestion("def", "def \$0():\n    pass", "snippet"), Suggestion("class", "class \$0:\n    def __init__(self):\n        pass", "snippet"),
            Suggestion("ifmain", "if __name__ == \"__main__\":\n    \$0", "snippet"), Suggestion("for", "for \$0 in :\n    pass", "snippet"))
    private val java = kw("public private protected static final abstract class interface enum extends implements new return if else for while do switch case break continue try catch finally throw throws import package void int long double float boolean char byte short String this super null true false var") +
        listOf(Suggestion("main", "public static void main(String[] args) {\n    \$0\n}", "snippet"), Suggestion("sout", "System.out.println(\$0);", "snippet"))
    private val c = kw("int char float double void long short unsigned signed const static extern struct union enum typedef sizeof return if else for while do switch case break continue goto include define NULL printf scanf malloc free") +
        listOf(Suggestion("main", "int main(void) {\n    \$0\n    return 0;\n}", "snippet"), Suggestion("include", "#include <\$0>", "snippet"))
    private val cpp = c + kw("class namespace template typename using virtual override nullptr auto constexpr std::cout std::cin std::string std::vector std::endl new delete try catch throw public private protected") +
        listOf(Suggestion("cout", "std::cout << \$0 << std::endl;", "snippet"))
    private val kotlin = kw("fun val var class object interface data sealed enum when if else for while do return break continue try catch finally throw import package override open abstract private protected public internal suspend inline companion lateinit by is in as null true false this super") +
        listOf(Suggestion("main", "fun main() {\n    \$0\n}", "snippet"), Suggestion("println", "println(\$0)", "snippet"))

    private val htmlTags = kw("html head body div span p a img ul ol li h1 h2 h3 h4 h5 h6 section article nav header footer main button input form label textarea select option table tr td th thead tbody script style link meta title canvas video audio svg", "tag")
    private val htmlAttrs = kw("class id href src alt type value name placeholder style onclick rel content charset lang width height", "attribute")
    private val htmlSnippets = listOf(Suggestion("html5", "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n  <meta charset=\"UTF-8\">\n  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n  <title>\$0</title>\n</head>\n<body>\n\n</body>\n</html>", "snippet"))
    private val cssProps = kw("display position top right bottom left width height min-width max-width margin padding border border-radius background background-color color font-family font-size font-weight line-height text-align flex flex-direction justify-content align-items gap grid grid-template-columns overflow opacity transform transition animation box-shadow z-index cursor content", "property")

    private fun dictionary(lang: Language): List<Suggestion> = when (lang) {
        Language.JAVASCRIPT -> kw("const let var function return if else for while do switch case break continue class extends new this super import export default from async await try catch finally throw typeof instanceof null undefined true false") + jsSnippets + discordJs
        Language.TYPESCRIPT -> kw("const let var function return if else for while do switch case break continue class extends new this super import export default from async await try catch finally throw typeof instanceof null undefined true false") + tsExtra + jsSnippets
        Language.PYTHON -> py
        Language.JAVA -> java
        Language.C -> c
        Language.CPP -> cpp
        Language.KOTLIN -> kotlin
        Language.HTML -> htmlTags + htmlAttrs + htmlSnippets
        Language.CSS -> cssProps
        else -> emptyList()
    }

    private val dictCache = HashMap<Language, List<Suggestion>>()

    fun isWordChar(c: Char, lang: Language) = c.isLetterOrDigit() || c == '_' || c == '$' || (lang == Language.CSS && c == '-') || c == '.'

    /** Suggestions for the identifier prefix that ends at [cursor]; empty when completion does not apply. */
    fun suggest(text: String, cursor: Int, lang: Language, max: Int = 8): Result {
        if (!lang.completion || cursor <= 0 || cursor > text.length) return Result("", emptyList())
        var s = cursor
        while (s > 0 && isWordChar(text[s - 1], lang)) s--
        val prefix = text.substring(s, cursor)
        if (prefix.isEmpty() || prefix.length < 2) return Result(prefix, emptyList())
        if (prefix.all { it.isDigit() }) return Result(prefix, emptyList())
        val lower = prefix.lowercase()
        val dict = dictCache.getOrPut(lang) { dictionary(lang) }
        val seen = HashSet<String>()
        val out = ArrayList<Suggestion>()
        for (d in dict) if (d.label.lowercase().startsWith(lower) && d.label != prefix && seen.add(d.label)) out += d
        // identifiers from the file itself
        if (out.size < max) {
            val words = LinkedHashSet<String>()
            var i = 0
            val n = minOf(text.length, 300_000)
            while (i < n && words.size < 400) {
                if (text[i].isLetter() || text[i] == '_' || text[i] == '$') {
                    var e = i + 1; while (e < n && isWordChar(text[e], lang) && text[e] != '.') e++
                    if (e - i >= 3 && !(i == s)) words += text.substring(i, e)
                    i = e
                } else i++
            }
            for (w in words) if (w.lowercase().startsWith(lower) && w != prefix && seen.add(w)) { out += Suggestion(w, w, "in file"); if (out.size >= max * 2) break }
        }
        out.sortWith(compareBy<Suggestion>({ !it.label.startsWith(prefix) }, { it.label.length }))
        return Result(prefix, out.take(max))
    }

    /** Applies [item] in place of [prefix] at [cursor]; returns new text and caret. */
    fun apply(text: String, cursor: Int, prefix: String, item: Suggestion, indent: String): Pair<String, Int> {
        val start = cursor - prefix.length
        var ins = item.insert.replace("\n", "\n$indent")
        val marker = ins.indexOf("\$0")
        ins = ins.replace("\$0", "")
        val caret = start + (if (marker >= 0) marker else ins.length)
        return text.substring(0, start) + ins + text.substring(cursor) to caret
    }
}
