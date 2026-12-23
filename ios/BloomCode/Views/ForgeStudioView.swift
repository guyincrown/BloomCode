import SwiftUI
import UIKit

/// Design one Discord message, preview it, and copy the JSON payload (for webhooks or the API).
struct ForgeStudioView: View {
    @AppStorage("studio.type") private var type = "embed"
    @AppStorage("studio.title") private var title = ""
    @AppStorage("studio.text") private var text = ""
    @State private var copied = false
    @AppStorage("studio.webhook") private var webhook = ""
    @State private var status = ""
    @State private var sending = false
    @State private var hookName = ""
    @State private var hookAvatar: URL?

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
            Section("Send to Discord") {
                SecureField("Webhook link", text: $webhook)
                if !hookName.isEmpty {
                    HStack(spacing: 12) {
                        AsyncImage(url: hookAvatar) { $0.resizable().scaledToFill() } placeholder: { Color.gray.opacity(0.3) }
                            .frame(width: 40, height: 40).clipShape(Circle())
                        Text(hookName).font(.headline)
                    }
                }
                Button(sending ? "Sending..." : "Send") { Task { await send() } }
                    .disabled(sending || webhook.isEmpty)
                if !status.isEmpty { Text(status) }
            }
        }
        .navigationTitle("Studio")
        .task(id: webhook) { await loadHook() }
        .onChange(of: json) { _ in copied = false }
    }

    /// Reads the webhook's name and picture from Discord.
    @MainActor private func loadHook() async {
        hookName = ""
        hookAvatar = nil
        let link = webhook.trimmingCharacters(in: .whitespacesAndNewlines)
        let pattern = #"^https://((canary|ptb)\.)?discord(app)?\.com/api/(v\d+/)?webhooks/\d+/[\w-]+(\?thread_id=\d+)?$"#
        guard link.range(of: pattern, options: .regularExpression) != nil,
              let url = URL(string: String(link.prefix { $0 != "?" })) else { return }
        try? await Task.sleep(nanoseconds: 400_000_000)
        guard !Task.isCancelled,
              let (data, response) = try? await URLSession.shared.data(from: url),
              (response as? HTTPURLResponse)?.statusCode == 200,
              let info = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              !Task.isCancelled else { return }
        hookName = info["name"] as? String ?? "Webhook"
        if let id = info["id"] as? String, let avatar = info["avatar"] as? String {
            hookAvatar = URL(string: "https://cdn.discordapp.com/avatars/\(id)/\(avatar).png?size=128")
        } else {
            hookAvatar = URL(string: "https://cdn.discordapp.com/embed/avatars/0.png")
        }
    }

    @MainActor private func send() async {
        let link = webhook.trimmingCharacters(in: .whitespacesAndNewlines)
        let pattern = #"^https://((canary|ptb)\.)?discord(app)?\.com/api/(v\d+/)?webhooks/\d+/[\w-]+(\?thread_id=\d+)?$"#
        guard link.range(of: pattern, options: .regularExpression) != nil, var parts = URLComponents(string: link) else {
            status = "That is not a Discord webhook link."
            return
        }
        if type == "card" { parts.queryItems = (parts.queryItems ?? []) + [URLQueryItem(name: "with_components", value: "true")] }
        guard let url = parts.url else { return }
        var request = URLRequest(url: url, timeoutInterval: 15)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = Data(json.utf8)
        sending = true
        defer { sending = false }
        do {
            let (_, response) = try await URLSession.shared.data(for: request)
            let code = (response as? HTTPURLResponse)?.statusCode ?? 0
            status = (200..<300).contains(code) ? "Sent" : "Discord refused it (\(code))."
        } catch {
            status = "Could not send. Check your connection."
        }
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
