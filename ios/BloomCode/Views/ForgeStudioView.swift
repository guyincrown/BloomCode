import SwiftUI
import UIKit

/// Design one Discord message, preview it, and copy the JSON payload (for webhooks or the API).
struct ForgeStudioView: View {
    @AppStorage("studio.type") private var type = "embed"
    @AppStorage("studio.title") private var title = ""
    @AppStorage("studio.text") private var text = ""
    @State private var copied = false

    var body: some View {
        Form {
            Picker("Style", selection: $type) {
                Text("Message").tag("message")
                Text("Embed").tag("embed")
                Text("Components v2").tag("card")
            }
            .pickerStyle(.segmented)
            if type != "message" { TextField("Title", text: $title) }
            TextField("Text", text: $text, axis: .vertical).lineLimit(3...10)
            Section("Preview") { ForgePreview(step: ForgeStep(type: type, text: text, title: title)) }
            Button(copied ? "Copied" : "Copy JSON") {
                UIPasteboard.general.string = json
                copied = true
            }
        }
        .navigationTitle("Studio")
        .onChange(of: json) { _ in copied = false }
    }

    private var json: String {
        let body = text.isEmpty ? "..." : text
        let head = title.isEmpty ? "Title" : title
        var payload: [String: Any]
        switch type {
        case "embed": payload = ["embeds": [["title": head, "description": body, "color": 0x8FB4FF] as [String: Any]]]
        case "card":
            let parts: [[String: Any]] = [["type": 10, "content": "## " + head], ["type": 14], ["type": 10, "content": body]]
            payload = ["flags": 32768, "components": [["type": 17, "accent_color": 0x8FB4FF, "components": parts] as [String: Any]]]
        default: payload = ["content": body]
        }
        let data = try? JSONSerialization.data(withJSONObject: payload, options: [.prettyPrinted, .sortedKeys])
        return data.map { String(decoding: $0, as: UTF8.self) } ?? "{}"
    }
}
