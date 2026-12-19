import Foundation

enum Tok { case keyword, type, string, number, comment, function, constant, annotation, tag, attribute, property, op, heading }

struct Span {
    let start: Int
    let end: Int
    let kind: Tok
}

struct CSpec {
    var keywords: Set<String>
    var types: Set<String> = []
    var constants: Set<String> = []
    var lineComments: [String] = ["//"]
    var block = true
    var quotes = "\"'"
    var triple = false
    var backtick = false
    var annotations = false
    var preprocessor = false
    var capitalIsType = true
}

private func words(_ s: String) -> Set<String> {
    Set(s.split(whereSeparator: { $0 == " " || $0 == "\n" }).map(String.init))
}

private let jsKeywords = words("break case catch class const continue debugger default delete do else export extends finally for function if import in instanceof let new of return super switch this throw try typeof var void while with yield async await static get set from as")
private let tsKeywords = jsKeywords.union(words("interface type enum implements namespace declare abstract readonly private protected public keyof infer is satisfies override"))
private let tsTypes = words("string number boolean any unknown never object symbol bigint void Promise Array Record Partial Required Readonly Pick Omit Map Set")
private let jsConsts = words("true false null undefined NaN Infinity")
private let pyKeywords = words("and as assert async await break class continue def del elif else except finally for from global if import in is lambda nonlocal not or pass raise return try while with yield match case")
private let pyConsts = words("True False None self cls")
private let pyTypes = words("int str float bool list dict set tuple bytes object type range len print")
private let javaKeywords = words("abstract assert break case catch class continue default do else enum extends final finally for if implements import instanceof interface native new package private protected public return static strictfp super switch synchronized this throw throws transient try volatile while var record sealed permits yield")
private let javaTypes = words("int long short byte char float double boolean void String Object List Map Set Integer Long Double Boolean")
private let cKeywords = words("auto break case const continue default do else enum extern for goto if inline register restrict return sizeof static struct switch typedef union volatile while")
private let cTypes = words("int long short char float double void unsigned signed size_t bool FILE uint8_t uint16_t uint32_t uint64_t int8_t int16_t int32_t int64_t")
private let cppKeywords = cKeywords.union(words("alignas alignof catch class constexpr const_cast decltype delete dynamic_cast explicit export final friend mutable namespace new noexcept nullptr operator override private protected public reinterpret_cast static_assert static_cast template this throw try typeid typename using virtual concept requires co_await co_return co_yield"))
private let cppTypes = cTypes.union(words("string vector map set unordered_map unique_ptr shared_ptr auto wchar_t"))
private let ktKeywords = words("abstract annotation as break by catch class companion const constructor continue crossinline data do else enum expect external final finally for fun get if import in infix init inline inner interface internal is lateinit noinline object open operator out override package private protected public reified return sealed set super suspend tailrec this throw try typealias val var vararg when where while actual")
private let ktTypes = words("Int Long Short Byte Char Float Double Boolean String Unit Any Nothing List Map Set Array MutableList MutableMap MutableSet")
private let ktConsts = words("true false null")
private let cConsts = words("true false NULL nullptr")

private func specFor(_ lang: Language) -> CSpec {
    switch lang {
    case .javascript: return CSpec(keywords: jsKeywords, constants: jsConsts, backtick: true)
    case .typescript: return CSpec(keywords: tsKeywords, types: tsTypes, constants: jsConsts, backtick: true, annotations: true)
    case .python: return CSpec(keywords: pyKeywords, types: pyTypes, constants: pyConsts, lineComments: ["#"], block: false, triple: true, annotations: true)
    case .java: return CSpec(keywords: javaKeywords, types: javaTypes, constants: words("true false null"), annotations: true)
    case .c: return CSpec(keywords: cKeywords, types: cTypes, constants: cConsts, preprocessor: true, capitalIsType: false)
    case .cpp: return CSpec(keywords: cppKeywords, types: cppTypes, constants: cConsts, preprocessor: true)
    case .kotlin: return CSpec(keywords: ktKeywords, types: ktTypes, constants: ktConsts, triple: true, annotations: true)
    case .json: return CSpec(keywords: [], constants: words("true false null"), lineComments: [], block: false, quotes: "\"", capitalIsType: false)
    default: return CSpec(keywords: [])
    }
}

// UTF-16 code unit constants
private let NL: UInt16 = 10, CR: UInt16 = 13, SP: UInt16 = 32, TAB: UInt16 = 9
private let DQ: UInt16 = 34, SQ: UInt16 = 39, BT: UInt16 = 96, BS: UInt16 = 92
private let SLASH: UInt16 = 47, STAR: UInt16 = 42, LT: UInt16 = 60, GT: UInt16 = 62
private let AMP: UInt16 = 38, EXCL: UInt16 = 33, QUEST: UInt16 = 63, DASH: UInt16 = 45
private let UNDER: UInt16 = 95, DOLLAR: UInt16 = 36, AT: UInt16 = 64, COLON: UInt16 = 58
private let DOT: UInt16 = 46, HASH: UInt16 = 35, LBRACE: UInt16 = 123, RBRACE: UInt16 = 125
private let SEMI: UInt16 = 59, LPAREN: UInt16 = 40, PCT: UInt16 = 37

private func isDigit(_ c: UInt16) -> Bool { c >= 48 && c <= 57 }
private func isLetter(_ c: UInt16) -> Bool { (c >= 65 && c <= 90) || (c >= 97 && c <= 122) || c > 127 }
private func isAlnum(_ c: UInt16) -> Bool { isDigit(c) || isLetter(c) }
private func isIdStart(_ c: UInt16) -> Bool { isLetter(c) || c == UNDER || c == DOLLAR }
private func isIdPart(_ c: UInt16) -> Bool { isAlnum(c) || c == UNDER || c == DOLLAR }
private func isUpper(_ c: UInt16) -> Bool { c >= 65 && c <= 90 }
private func isLower(_ c: UInt16) -> Bool { c >= 97 && c <= 122 }

/// Hand-written lexical highlighter. It produces colour spans, it is not a parser and never reports errors.
final class Lexer {
    let t: [UInt16]
    var out: [Span] = []

    init(_ s: String) {
        t = Array(s.utf16)
        out.reserveCapacity(t.count / 6 + 8)
    }

    private func starts(_ a: [UInt16], _ i: Int, _ to: Int) -> Bool {
        if a.isEmpty || i + a.count > to { return false }
        for k in 0..<a.count where t[i + k] != a[k] { return false }
        return true
    }

    private func find(_ a: [UInt16], from: Int, to: Int, ignoreCase: Bool = false) -> Int? {
        if a.isEmpty || from < 0 { return nil }
        var i = from
        while i + a.count <= to {
            var ok = true
            for k in 0..<a.count {
                var x = t[i + k], y = a[k]
                if ignoreCase {
                    if isUpper(x) { x += 32 }
                    if isUpper(y) { y += 32 }
                }
                if x != y { ok = false; break }
            }
            if ok { return i }
            i += 1
        }
        return nil
    }

    private func word(_ s: Int, _ e: Int) -> String {
        String(decoding: t[s..<e], as: UTF16.self)
    }

    private func nextNonSpace(_ from: Int, _ to: Int) -> UInt16 {
        var i = from
        while i < to && (t[i] == SP || t[i] == TAB) { i += 1 }
        return i < to ? t[i] : 0
    }

    private func add(_ s: Int, _ e: Int, _ k: Tok) { if e > s { out.append(Span(start: s, end: e, kind: k)) } }

    // MARK: C-like

    func clike(_ from: Int, _ to: Int, _ sp: CSpec) {
        let lcs = sp.lineComments.map { Array($0.utf16) }
        let quotes = Set(sp.quotes.utf16)
        var i = from
        var lineStart = true
        while i < to {
            let c = t[i]
            if c == NL { lineStart = true; i += 1; continue }
            if c == SP || c == TAB || c == CR { i += 1; continue }
            let wasLineStart = lineStart
            lineStart = false

            var handled = false
            for lc in lcs where starts(lc, i, to) {
                var e = i
                while e < to && t[e] != NL { e += 1 }
                add(i, e, .comment); i = e; handled = true
                break
            }
            if handled { continue }
            if sp.block && c == SLASH && i + 1 < to && t[i + 1] == STAR {
                let e = find([STAR, SLASH], from: i + 2, to: to).map { $0 + 2 } ?? to
                add(i, e, .comment); i = e; continue
            }
            if sp.preprocessor && c == HASH && wasLineStart {
                var e = i
                while e < to && t[e] != NL { e += 1 }
                add(i, e, .annotation); i = e; continue
            }
            if sp.triple && (c == DQ || c == SQ) && i + 2 < to && t[i + 1] == c && t[i + 2] == c {
                let e = find([c, c, c], from: i + 3, to: to).map { $0 + 3 } ?? to
                add(i, e, .string); i = e; continue
            }
            if quotes.contains(c) || (sp.backtick && c == BT) {
                var e = i + 1
                let multi = c == BT
                while e < to {
                    let d = t[e]
                    if d == BS { e += 2; continue }
                    if d == c { e += 1; break }
                    if d == NL && !multi { break }
                    e += 1
                }
                if e > to { e = to }
                add(i, e, .string); i = e; continue
            }
            if isDigit(c) || (c == DOT && i + 1 < to && isDigit(t[i + 1])) {
                var e = i + 1
                while e < to && (isAlnum(t[e]) || t[e] == DOT || t[e] == UNDER) { e += 1 }
                add(i, e, .number); i = e; continue
            }
            if sp.annotations && c == AT && i + 1 < to && isIdStart(t[i + 1]) {
                var e = i + 1
                while e < to && (isIdPart(t[e]) || t[e] == DOT) { e += 1 }
                add(i, e, .annotation); i = e; continue
            }
            if isIdStart(c) {
                var e = i + 1
                while e < to && isIdPart(t[e]) { e += 1 }
                let w = word(i, e)
                var kind: Tok? = nil
                if sp.keywords.contains(w) { kind = .keyword }
                else if sp.constants.contains(w) { kind = .constant }
                else if sp.types.contains(w) { kind = .type }
                else if nextNonSpace(e, to) == LPAREN { kind = .function }
                else if sp.capitalIsType && isUpper(t[i]) && e - i > 1 && (i + 1..<e).contains(where: { isLower(t[$0]) }) { kind = .type }
                if let k = kind { add(i, e, k) }
                i = e; continue
            }
            i += 1
        }
    }

    // MARK: HTML

    func html(_ from: Int, _ to: Int) {
        var i = from
        while i < to {
            let c = t[i]
            if c != LT {
                if c == AMP, let e = find([SEMI], from: i, to: to), e >= i + 2, e <= min(to - 1, i + 10) {
                    add(i, e + 1, .constant); i = e + 1; continue
                }
                i += 1; continue
            }
            if starts(Array("<!--".utf16), i, to) {
                let e = find(Array("-->".utf16), from: i + 4, to: to).map { $0 + 3 } ?? to
                add(i, e, .comment); i = e; continue
            }
            if i + 1 >= to { break }
            let n = t[i + 1]
            if n == EXCL || n == QUEST {
                var e = i
                while e < to && t[e] != GT { e += 1 }
                if e < to { e += 1 }
                add(i, e, .annotation); i = e; continue
            }
            if !(isLetter(n) || n == SLASH) { i += 1; continue }
            var p = i + 1
            if t[p] == SLASH { p += 1 }
            let nameStart = p
            while p < to && (isAlnum(t[p]) || t[p] == DASH || t[p] == COLON || t[p] == DOT) { p += 1 }
            add(i, p, .tag)
            let name = word(nameStart, p).lowercased()
            while p < to && t[p] != GT {
                let ch = t[p]
                if ch == DQ || ch == SQ {
                    var e = p + 1
                    while e < to && t[e] != ch { e += 1 }
                    if e < to { e += 1 }
                    add(p, e, .string); p = e
                } else if isLetter(ch) || ch == AT || ch == COLON || ch == UNDER {
                    var e = p + 1
                    while e < to && (isAlnum(t[e]) || t[e] == DASH || t[e] == UNDER || t[e] == COLON || t[e] == DOT) { e += 1 }
                    add(p, e, .attribute); p = e
                } else {
                    p += 1
                }
            }
            if p < to { add(p, p + 1, .tag); p += 1 }
            i = p
            let closing = t[nameStart - 1] == SLASH
            let selfClosed = i >= 2 && t[i - 2] == SLASH
            if !closing && !selfClosed && (name == "script" || name == "style") {
                var e = find(Array("</\(name)".utf16), from: i, to: to, ignoreCase: true) ?? to
                if e > to { e = to }
                if name == "script" { clike(i, e, specFor(.javascript)) } else { css(i, e) }
                i = e
            }
        }
    }

    // MARK: CSS

    func css(_ from: Int, _ to: Int) {
        var i = from
        var depth = 0
        var inValue = false
        while i < to {
            let c = t[i]
            if c == SLASH && i + 1 < to && t[i + 1] == STAR {
                let e = find([STAR, SLASH], from: i + 2, to: to).map { $0 + 2 } ?? to
                add(i, e, .comment); i = e
            } else if c == DQ || c == SQ {
                var e = i + 1
                while e < to && t[e] != c && t[e] != NL {
                    if t[e] == BS { e += 1 }
                    e += 1
                }
                if e < to && t[e] == c { e += 1 }
                e = min(e, to)
                add(i, e, .string); i = e
            } else if c == LBRACE {
                depth += 1; inValue = false; i += 1
            } else if c == RBRACE {
                depth = max(0, depth - 1); inValue = false; i += 1
            } else if c == SEMI {
                inValue = false; i += 1
            } else if c == COLON && depth > 0 && !inValue {
                inValue = true; i += 1
            } else if c == AT {
                var e = i + 1
                while e < to && (isLetter(t[e]) || t[e] == DASH) { e += 1 }
                add(i, e, .keyword); i = e
            } else if c == HASH && inValue {
                var e = i + 1
                while e < to && isAlnum(t[e]) { e += 1 }
                add(i, e, .number); i = e
            } else if (isDigit(c) || (c == DOT && i + 1 < to && isDigit(t[i + 1]))) && inValue {
                var e = i + 1
                while e < to && (isAlnum(t[e]) || t[e] == DOT || t[e] == PCT) { e += 1 }
                add(i, e, .number); i = e
            } else if isLetter(c) || c == DASH || c == UNDER || ((c == DOT || c == HASH) && depth == 0) {
                var e = i + 1
                while e < to && (isAlnum(t[e]) || t[e] == DASH || t[e] == UNDER) { e += 1 }
                var kind: Tok? = nil
                if depth > 0 && inValue { kind = nextNonSpace(e, to) == LPAREN ? .function : nil }
                else if depth > 0 { kind = .property }
                else if c == DOT || c == HASH { kind = .type }
                else { kind = .tag }
                if let k = kind { add(i, e, k) }
                i = e
            } else {
                i += 1
            }
        }
    }

    // MARK: Markdown

    func markdown() {
        var i = 0
        var inFence = false
        let n = t.count
        while i < n {
            var e = i
            while e < n && t[e] != NL { e += 1 }
            let isFence = e - i >= 3 && t[i] == BT && t[i + 1] == BT && t[i + 2] == BT
            if isFence { inFence.toggle(); add(i, e, .comment) }
            else if inFence { add(i, e, .string) }
            else if e > i && t[i] == HASH { add(i, e, .heading) }
            else if e - i >= 2 && t[i] == GT && t[i + 1] == SP { add(i, e, .comment) }
            i = e + 1
        }
    }
}

enum Highlighter {
    /// Above this size highlighting is skipped to keep typing responsive.
    static let maxChars = 200_000

    static func highlight(_ text: String, _ lang: Language) -> [Span] {
        let lx = Lexer(text)
        if lx.t.count > maxChars { return [] }
        let n = lx.t.count
        switch lang {
        case .html: lx.html(0, n)
        case .css: lx.css(0, n)
        case .markdown: lx.markdown()
        case .plain: break
        default: lx.clike(0, n, specFor(lang))
        }
        return lx.out
    }
}
