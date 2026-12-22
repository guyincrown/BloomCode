import SwiftUI
import JavaScriptCore

// Same file and JSON shape as the desktop BotForge (botforge-desktop.json).
struct ForgeStep: Codable, Identifiable, Equatable {
    var uid = UUID()
    var type: String
    var id_: String?
    var text: String?, title: String?, reply: String?, ifRole: String?
    var id: UUID { uid }
    enum CodingKeys: String, CodingKey { case type, id_ = "id", text, title, reply, ifRole }
}

struct ForgeFlow: Codable, Identifiable, Equatable {
    var uid = UUID()
    var kind: String
    var name: String
    var channel: String?
    var steps: [ForgeStep]
    var id: UUID { uid }
    enum CodingKeys: String, CodingKey { case kind, name, channel, steps }
}

private let forgeKinds = [("slash", "Slash command"), ("prefix", "Prefix command"), ("contains", "Message contains"), ("join", "Member joins"), ("leave", "Member leaves")]
private let forgeSteps = [("message", "Send message"), ("embed", "Send embed"), ("card", "Components v2 card"), ("wait", "Wait"), ("role", "Add role"), ("button", "Button")]

/// Runs the desktop generators in JavaScriptCore, so both apps export identical code.
enum ForgeExport {
    static func code(_ flows: [ForgeFlow], python: Bool) throws -> String {
        func fail(_ m: String) -> NSError { NSError(domain: "BotForge", code: 1, userInfo: [NSLocalizedDescriptionKey: m]) }
        func source(_ name: String) throws -> String {
            guard let u = Bundle.main.url(forResource: name, withExtension: "js") else { throw fail("\(name).js is missing from the app") }
            return try String(contentsOf: u, encoding: .utf8)
        }
        guard let ctx = JSContext() else { throw fail("Could not start JavaScript") }
        let js = try source("forge-gen")
        let pyjs = try source("forge-gen-py")
        ctx.evaluateScript("var gen = (function(){var module={exports:{}};\n\(js)\nreturn module.exports})();")
        ctx.evaluateScript("var py = (function(){var module={exports:{}};var require=function(){return gen};\n\(pyjs)\nreturn module.exports})();")
        ctx.setObject(String(decoding: try JSONEncoder().encode(flows), as: UTF8.self), forKeyedSubscript: "input" as NSString)
        let out = ctx.evaluateScript(python ? "py.generatePy(JSON.parse(input))" : "gen.generate(JSON.parse(input))")
        if let e = ctx.exception { throw fail(e.toString()) }
        guard let s = out?.toString() else { throw fail("Nothing was generated") }
        return s
    }
}

/// Discord-style preview with sample values.
struct ForgePreview: View {
    let step: ForgeStep

    private func sample(_ v: String?, _ fallback: String) -> String {
        let text = (v ?? "").isEmpty ? fallback : (v ?? "")
        return text.replacingOccurrences(of: "{user}", with: "@Div").replacingOccurrences(of: "{server}", with: "My Server")
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("My Bot").font(.subheadline.weight(.semibold))
            if step.type == "embed" || step.type == "card" {
                VStack(alignment: .leading, spacing: 4) {
                    Text(sample(step.title, "Title")).font(.subheadline.weight(.bold))
                    Text(sample(step.text, "...")).font(.subheadline)
                }
                .padding(10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color(hex: 0x2B2D31))
                .overlay(alignment: .leading) { Color(hex: 0x8FB4FF).frame(width: 4) }
                .clipShape(RoundedRectangle(cornerRadius: 4))
            } else {
                Text(sample(step.text, step.type == "button" ? "Press the button" : "...")).font(.subheadline)
            }
            if step.type == "button" {
                Text(sample(step.title, "Click")).font(.subheadline.weight(.medium))
                    .padding(.horizontal, 14).padding(.vertical, 6)
                    .background(Color(hex: 0x5865F2)).clipShape(RoundedRectangle(cornerRadius: 4))
            }
        }
        .foregroundColor(Color(hex: 0xDBDEE1))
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color(hex: 0x313338))
        .clipShape(RoundedRectangle(cornerRadius: 8))
    }
}

struct BotForgeView: View {
    @EnvironmentObject var store: ProjectStore
    @Environment(\.dismiss) var dismiss
    @State private var project: Project?
    @State private var flows: [ForgeFlow] = []
    @State private var message = ""
    @State private var share: ShareItem?

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Picker("Project", selection: Binding(get: { project }, set: { open($0) })) {
                        Text("Choose").tag(Project?.none)
                        ForEach(store.projects) { Text($0.name).tag(Project?.some($0)) }
                    }
                    if !message.isEmpty { Text(message).font(.footnote) }
                } footer: { Text("Use {user} and {server} in messages and embeds.") }

                if project != nil {
                    ForEach($flows) { $flow in
                        Section(forgeKinds.first { $0.0 == flow.kind }?.1 ?? flow.kind) {
                            if flow.kind == "join" || flow.kind == "leave" { field("Channel ID", opt($flow.channel)) }
                            else { field(flow.kind == "slash" ? "ping" : flow.kind == "prefix" ? "!ping" : "hello", $flow.name) }
                            ForEach($flow.steps) { $step in
                                stepView($step) { flow.steps.removeAll { $0.uid == step.uid } }
                            }
                            Menu("Add step") {
                                ForEach(forgeSteps, id: \.0) { s in
                                    Button(s.1) { flow.steps.append(ForgeStep(type: s.0, id_: String(UUID().uuidString.lowercased().prefix(8)))) }
                                }
                            }
                            Button("Delete flow", role: .destructive) { flows.removeAll { $0.uid == flow.uid } }
                        }
                    }
                    Section {
                        Menu("New flow") { ForEach(forgeKinds, id: \.0) { k in Button(k.1) { flows.append(ForgeFlow(kind: k.0, name: "", steps: [])) } } }
                        Button("Export to discord.js") { export(python: false) }
                        Button("Export to Python") { export(python: true) }
                    }
                }
            }
            .navigationTitle("BotForge")
            .toolbar {
                NavigationLink("Studio") { ForgeStudioView() }
                Button("Done") { dismiss() }
            }
            .onChange(of: flows) { _ in save() }
            .onAppear { if project == nil { open(store.current) } }
            .sheet(item: $share) { ShareSheet(items: [$0.url]) }
        }
    }

    private func opt(_ b: Binding<String?>) -> Binding<String> { Binding(get: { b.wrappedValue ?? "" }, set: { b.wrappedValue = $0 }) }
    private func field(_ hint: String, _ b: Binding<String>) -> some View {
        TextField(hint, text: b).autocorrectionDisabled().textInputAutocapitalization(.never)
    }

    @ViewBuilder private func stepView(_ step: Binding<ForgeStep>, remove: @escaping () -> Void) -> some View {
        let s = step.wrappedValue
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(forgeSteps.first { $0.0 == s.type }?.1 ?? s.type).font(.headline)
                Spacer()
                Button("Remove", role: .destructive, action: remove).buttonStyle(.borderless)
            }
            if s.type == "embed" || s.type == "card" || s.type == "button" { field(s.type == "button" ? "Button label" : "Title", opt(step.title)) }
            field(s.type == "wait" ? "Seconds" : s.type == "role" ? "Role ID" : "Text", opt(step.text))
            if s.type == "button" { field("Reply when clicked", opt(step.reply)) }
            field("Only if role ID (optional)", opt(step.ifRole))
            if s.type == "message" || s.type == "embed" || s.type == "card" || s.type == "button" { ForgePreview(step: s) }
        }
    }

    private func open(_ p: Project?) {
        message = ""; project = nil; flows = []
        guard let p = p else { return }
        let file = p.url.appendingPathComponent("botforge-desktop.json")
        if FileManager.default.fileExists(atPath: file.path) {
            do { flows = try JSONDecoder().decode([ForgeFlow].self, from: Data(contentsOf: file)) }
            catch { message = "Could not read botforge-desktop.json, so it was left untouched."; return }
        }
        project = p
    }

    private func save() {
        guard let p = project else { return }
        do { try JSONEncoder().encode(flows).write(to: p.url.appendingPathComponent("botforge-desktop.json"), options: .atomic) }
        catch { message = error.localizedDescription }
    }

    private func export(python: Bool) {
        guard let p = project else { return }
        do {
            let file = p.url.appendingPathComponent(python ? "forge_bot.py" : "forge-bot.js")
            try ForgeExport.code(flows, python: python).write(to: file, atomically: true, encoding: .utf8)
            let ignore = p.url.appendingPathComponent(".gitignore")
            let old = (try? String(contentsOf: ignore, encoding: .utf8)) ?? ""
            if !old.components(separatedBy: .newlines).contains(".env") { try (old + "\n.env\nnode_modules\n").write(to: ignore, atomically: true, encoding: .utf8) }
            var extras = [".env": "DISCORD_TOKEN=\n"]
            if python { extras["requirements.txt"] = "discord.py>=2.6,<3\n" }
            else { extras["package.json"] = "{\"name\":\"forge-bot\",\"private\":true,\"scripts\":{\"start\":\"node --env-file=.env forge-bot.js\"},\"dependencies\":{\"discord.js\":\"^14\"}}\n" }
            for (name, text) in extras where !FileManager.default.fileExists(atPath: p.url.appendingPathComponent(name).path) {
                try text.write(to: p.url.appendingPathComponent(name), atomically: true, encoding: .utf8)
            }
            message = "Exported \(file.lastPathComponent) into the project. Run it on a computer or host."
            share = ShareItem(url: file)
        } catch { message = error.localizedDescription }
    }
}
