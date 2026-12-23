import Foundation

/// Swift port of Android's editor/Completion.kt. `insert` may contain one "$0" marking the caret.
struct Suggestion {
    let label: String
    let insert: String
    let detail: String
    init(_ label: String, _ insert: String, _ detail: String) {
        self.label = label; self.insert = insert; self.detail = detail
    }
}

enum Completion {
    private static func kw(_ words: String, _ detail: String = "keyword") -> [Suggestion] {
        words.split(separator: " ").map { Suggestion(String($0), String($0), detail) }
    }

    private static let jsWords = "const let var function return if else for while do switch case break continue class extends new this super import export default from async await try catch finally throw typeof instanceof null undefined true false"

    private static let jsSnippets: [Suggestion] = [
        Suggestion("function", "function $0() {\n}", "snippet"),
        Suggestion("for", "for (let i = 0; i < $0; i++) {\n}", "snippet"),
        Suggestion("forof", "for (const $0 of ) {\n}", "snippet"),
        Suggestion("if", "if ($0) {\n}", "snippet"),
        Suggestion("trycatch", "try {\n  $0\n} catch (err) {\n  console.error(err);\n}", "snippet"),
        Suggestion("console.log", "console.log($0);", "Node / browser"),
        Suggestion("console.error", "console.error($0);", "Node / browser"),
        Suggestion("require", "const $0 = require('');", "Node.js"),
        Suggestion("module.exports", "module.exports = $0;", "Node.js"),
        Suggestion("process.env", "process.env.$0", "Node.js"),
        Suggestion("setTimeout", "setTimeout(() => {\n  $0\n}, 1000);", "global"),
        Suggestion("setInterval", "setInterval(() => {\n  $0\n}, 1000);", "global"),
        Suggestion("async function", "async function $0() {\n}", "snippet"),
        Suggestion("addEventListener", "addEventListener('$0', (event) => {\n});", "DOM"),
        Suggestion("document.querySelector", "document.querySelector('$0')", "DOM"),
        Suggestion("JSON.stringify", "JSON.stringify($0)", "global"),
        Suggestion("JSON.parse", "JSON.parse($0)", "global"),
        Suggestion("Promise", "new Promise((resolve, reject) => {\n  $0\n})", "global"),
    ]

    private static let discordJs: [Suggestion] = kw("Client GatewayIntentBits Events EmbedBuilder SlashCommandBuilder REST Routes ActionRowBuilder ButtonBuilder ButtonStyle PermissionFlagsBits ActivityType Collection Partials ModalBuilder TextInputBuilder TextInputStyle StringSelectMenuBuilder MessageFlags ChannelType interaction.reply interaction.deferReply interaction.editReply interaction.followUp client.login client.once client.on client.user client.guilds client.channels message.reply message.content", "discord.js")

    private static let tsExtra: [Suggestion] = kw("interface type enum implements namespace readonly private protected public abstract keyof string number boolean unknown never any")

    private static let py: [Suggestion] = kw("def class import from as if elif else for while try except finally with lambda return yield pass break continue raise assert global nonlocal async await in is not and or None True False print len range enumerate zip open") + [
        Suggestion("def", "def $0():\n    pass", "snippet"),
        Suggestion("class", "class $0:\n    def __init__(self):\n        pass", "snippet"),
        Suggestion("ifmain", "if __name__ == \"__main__\":\n    $0", "snippet"),
        Suggestion("for", "for $0 in :\n    pass", "snippet"),
    ]

    private static let java: [Suggestion] = kw("public private protected static final abstract class interface enum extends implements new return if else for while do switch case break continue try catch finally throw throws import package void int long double float boolean char byte short String this super null true false var") + [
        Suggestion("main", "public static void main(String[] args) {\n    $0\n}", "snippet"),
        Suggestion("sout", "System.out.println($0);", "snippet"),
    ]

    private static let c: [Suggestion] = kw("int char float double void long short unsigned signed const static extern struct union enum typedef sizeof return if else for while do switch case break continue goto include define NULL printf scanf malloc free") + [
        Suggestion("main", "int main(void) {\n    $0\n    return 0;\n}", "snippet"),
        Suggestion("include", "#include <$0>", "snippet"),
    ]

    private static let cpp: [Suggestion] = c + kw("class namespace template typename using virtual override nullptr auto constexpr std::cout std::cin std::string std::vector std::endl new delete try catch throw public private protected") + [
        Suggestion("cout", "std::cout << $0 << std::endl;", "snippet"),
    ]

    private static let kotlin: [Suggestion] = kw("fun val var class object interface data sealed enum when if else for while do return break continue try catch finally throw import package override open abstract private protected public internal suspend inline companion lateinit by is in as null true false this super") + [
        Suggestion("main", "fun main() {\n    $0\n}", "snippet"),
        Suggestion("println", "println($0)", "snippet"),
    ]

    private static let html: [Suggestion] = kw("html head body div span p a img ul ol li h1 h2 h3 h4 h5 h6 section article nav header footer main button input form label textarea select option table tr td th thead tbody script style link meta title canvas video audio svg", "tag")
        + kw("class id href src alt type value name placeholder style onclick rel content charset lang width height", "attribute")
        + [Suggestion("html5", "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n  <meta charset=\"UTF-8\">\n  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n  <title>$0</title>\n</head>\n<body>\n\n</body>\n</html>", "snippet")]

    private static let css: [Suggestion] = kw("display position top right bottom left width height min-width max-width margin padding border border-radius background background-color color font-family font-size font-weight line-height text-align flex flex-direction justify-content align-items gap grid grid-template-columns overflow opacity transform transition animation box-shadow z-index cursor content", "property")

    private static func dictionary(_ lang: Language) -> [Suggestion] {
        switch lang {
        case .javascript: return kw(jsWords) + jsSnippets + discordJs
        case .typescript: return kw(jsWords) + tsExtra + jsSnippets
        case .python: return py
        case .java: return java
        case .c: return c
        case .cpp: return cpp
        case .kotlin: return kotlin
        case .html: return html
        case .css: return css
        default: return []
        }
    }

    private static func isWordChar(_ u: unichar, _ lang: Language) -> Bool {
        if u == 95 || u == 36 || u == 46 { return true }          // _ $ .
        if u == 45 && lang == .css { return true }                // -
        guard let s = Unicode.Scalar(u) else { return false }
        return CharacterSet.alphanumerics.contains(s)
    }

    /// Suggestions for the prefix ending at `cursor` (a UTF-16 offset, as UITextView uses).
    static func suggest(_ text: String, cursor: Int, language: Language, max: Int = 8) -> (prefix: String, items: [Suggestion]) {
        let ns = text as NSString
        let dict = dictionary(language)
        guard !dict.isEmpty, cursor > 0, cursor <= ns.length else { return ("", []) }
        var start = cursor
        while start > 0 && isWordChar(ns.character(at: start - 1), language) { start -= 1 }
        let prefix = ns.substring(with: NSRange(location: start, length: cursor - start))
        guard prefix.utf16.count >= 2, !prefix.allSatisfy({ $0.isNumber }) else { return (prefix, []) }
        let lower = prefix.lowercased()
        var seen = Set<String>()
        var out = dict.filter { $0.label.lowercased().hasPrefix(lower) && $0.label != prefix && seen.insert($0.label).inserted }

        // Identifiers already in the file.
        if out.count < max {
            let n = Swift.min(ns.length, 300_000)
            var i = 0
            while i < n && out.count < max * 2 {
                let u = ns.character(at: i)
                if u == 46 || !isWordChar(u, language) || (u >= 48 && u <= 57) { i += 1; continue }
                var e = i + 1
                while e < n && ns.character(at: e) != 46 && isWordChar(ns.character(at: e), language) { e += 1 }
                if e - i >= 3 && i != start {
                    let w = ns.substring(with: NSRange(location: i, length: e - i))
                    if w.lowercased().hasPrefix(lower) && w != prefix && seen.insert(w).inserted {
                        out.append(Suggestion(w, w, "in file"))
                    }
                }
                i = e
            }
        }
        out.sort {
            let a = $0.label.hasPrefix(prefix), b = $1.label.hasPrefix(prefix)
            return a != b ? a : $0.label.utf16.count < $1.label.utf16.count
        }
        return (prefix, Array(out.prefix(max)))
    }
}
