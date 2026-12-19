import SwiftUI
import WebKit
import JavaScriptCore

struct WebPreview: UIViewRepresentable {
    let fileURL: URL
    let readRoot: URL

    func makeUIView(context: Context) -> WKWebView {
        let v = WKWebView(frame: .zero)
        v.loadFileURL(fileURL, allowingReadAccessTo: readRoot)
        return v
    }

    func updateUIView(_ v: WKWebView, context: Context) {}
}

struct PreviewItem: Identifiable {
    let id = UUID()
    let file: URL
    let root: URL
}

struct OutputItem: Identifiable {
    let id = UUID()
    let title: String
    let text: String
}

enum JSRunner {
    /// Runs [code] in a fresh JavaScriptCore context and returns what console.log printed.
    /// This is plain JavaScript: there is no `require`, no `fs` and no Node.js here.
    static func run(_ code: String) async -> String {
        await withCheckedContinuation { cont in
            DispatchQueue.global(qos: .userInitiated).async {
                var lines: [String] = []
                guard let ctx = JSContext() else { cont.resume(returning: "Could not start the JavaScript engine."); return }
                ctx.exceptionHandler = { _, e in
                    lines.append("Error: " + (e?.toString() ?? "unknown"))
                }
                let log: @convention(block) () -> Void = {
                    let args = JSContext.currentArguments() ?? []
                    lines.append(args.map { ($0 as? JSValue)?.toString() ?? "" }.joined(separator: " "))
                }
                let fn = unsafeBitCast(log, to: AnyObject.self)
                ctx.evaluateScript("var console = {};")
                if let console = ctx.objectForKeyedSubscript("console") {
                    for name in ["log", "info", "warn", "error", "debug"] {
                        console.setObject(fn, forKeyedSubscript: name as NSString)
                    }
                }
                ctx.evaluateScript(code)
                cont.resume(returning: lines.isEmpty ? "(no output)" : lines.joined(separator: "\n"))
            }
        }
    }
}
