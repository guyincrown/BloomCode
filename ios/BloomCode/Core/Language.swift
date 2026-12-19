import Foundation

enum RunSupport {
    case javascript, preview, none

    var label: String {
        switch self {
        case .javascript: return "Runs in-app (JavaScriptCore)"
        case .preview: return "Preview only"
        case .none: return "No runtime"
        }
    }
}

enum Language: CaseIterable {
    case html, css, javascript, typescript, python, java, c, cpp, kotlin, json, markdown, plain

    var label: String {
        switch self {
        case .html: return "HTML"
        case .css: return "CSS"
        case .javascript: return "JavaScript"
        case .typescript: return "TypeScript"
        case .python: return "Python"
        case .java: return "Java"
        case .c: return "C"
        case .cpp: return "C++"
        case .kotlin: return "Kotlin"
        case .json: return "JSON"
        case .markdown: return "Markdown"
        case .plain: return "Plain text"
        }
    }

    var extensions: [String] {
        switch self {
        case .html: return ["html", "htm"]
        case .css: return ["css"]
        case .javascript: return ["js", "mjs", "cjs", "jsx"]
        case .typescript: return ["ts", "tsx", "mts", "cts"]
        case .python: return ["py", "pyw"]
        case .java: return ["java"]
        case .c: return ["c", "h"]
        case .cpp: return ["cpp", "cc", "cxx", "hpp", "hh", "hxx"]
        case .kotlin: return ["kt", "kts"]
        case .json: return ["json", "jsonc"]
        case .markdown: return ["md", "markdown"]
        case .plain: return []
        }
    }

    var run: RunSupport {
        switch self {
        case .html: return .preview
        case .javascript: return .javascript
        default: return .none
        }
    }

    var badge: String {
        switch self {
        case .html: return "HT"
        case .css: return "CS"
        case .javascript: return "JS"
        case .typescript: return "TS"
        case .python: return "PY"
        case .java: return "JV"
        case .c: return "C"
        case .cpp: return "C+"
        case .kotlin: return "KT"
        case .json: return "{}"
        case .markdown: return "MD"
        case .plain: return "TXT"
        }
    }

    var badgeColor: UInt32 {
        switch self {
        case .html: return 0xE44D26
        case .css: return 0x2965F1
        case .javascript: return 0xF0DB4F
        case .typescript: return 0x3178C6
        case .python: return 0x3776AB
        case .java: return 0xE76F00
        case .c: return 0x5C6BC0
        case .cpp: return 0x00599C
        case .kotlin: return 0x7F52FF
        case .json: return 0x6B7280
        case .markdown: return 0x4B5563
        case .plain: return 0x52525B
        }
    }

    static func fromFileName(_ name: String) -> Language {
        let lower = name.lowercased()
        if lower == "dockerfile" || lower == ".gitignore" || lower == ".env" { return .plain }
        guard let dot = lower.lastIndex(of: "."), dot != lower.startIndex else { return .plain }
        let ext = String(lower[lower.index(after: dot)...])
        return Language.allCases.first { $0.extensions.contains(ext) } ?? .plain
    }
}
