import SwiftUI
import JavaScriptCore

@MainActor
final class TerminalModel: ObservableObject {
    @Published var lines: [String] = [
        "BloomCode iOS Terminal",
        "Project-scoped console. This is not a general Unix shell.",
        "Type `help` to see supported commands."
    ]
    @Published var input = ""
    @Published var working = false

    private var cwd: URL?
    private var history: [String] = []
    private var historyCursor: Int?

    func reset(for project: Project?) {
        cwd = project?.url
        lines = [
            "BloomCode iOS Terminal",
            project.map { "Project: \($0.name)" } ?? "No project selected.",
            "Type `help` to see supported commands."
        ]
    }

    func previousCommand() {
        guard !history.isEmpty else { return }
        let index = max(0, (historyCursor ?? history.count) - 1)
        historyCursor = index
        input = history[index]
    }

    func nextCommand() {
        guard let index = historyCursor else { return }
        if index + 1 < history.count {
            historyCursor = index + 1
            input = history[index + 1]
        } else {
            historyCursor = nil
            input = ""
        }
    }

    func submit(store: ProjectStore) {
        let command = input.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !command.isEmpty, !working else { return }
        input = ""
        history.append(command)
        historyCursor = nil
        lines.append("$ " + command)
        guard let project = store.current else {
            lines.append("No project selected. Open a project first.")
            return
        }
        if cwd == nil || !isInside(cwd!, project.url) { cwd = project.url }
        execute(command, project: project, store: store)
        trimOutput()
    }

    private func execute(_ command: String, project: Project, store: ProjectStore) {
        let parts = split(command)
        guard let name = parts.first else { return }
        let args = Array(parts.dropFirst())
        let arg = args.first ?? ""
        let root = project.url

        switch name {
        case "help", "?":
            lines += [
                "Commands:",
                "  help                 Show this help",
                "  pwd                  Print the current project directory",
                "  ls [path]            List files and folders",
                "  tree [path]          Show a recursive file tree",
                "  cd [path]            Change directory (project only)",
                "  cat <file>           Print a UTF-8 text file",
                "  echo <text>          Print text",
                "  touch <file>         Create an empty file",
                "  mkdir <folder>       Create a folder",
                "  rm <path>            Delete a file or folder",
                "  mv <from> <to>       Rename or move within the project",
                "  cp <from> <to>       Copy within the project",
                "  find [path]          List files recursively",
                "  grep <text> <file>   Search a text file",
                "  node <file.js>       Run JavaScript (JavaScriptCore)",
                "  clear                Clear terminal output",
                "",
                "Limits: no shell scripts, npm, Node.js APIs, Python, package installs, or background processes on iOS."
            ]
        case "clear":
            lines = []
        case "pwd":
            lines.append(cwd?.path ?? root.path)
        case "echo":
            lines.append(String(command.dropFirst(name.count)).trimmingCharacters(in: .whitespaces))
        case "cd":
            let target = resolve(arg.isEmpty ? "." : arg, root: root)
            var isDir: ObjCBool = false
            guard isInside(target, root), FileManager.default.fileExists(atPath: target.path, isDirectory: &isDir), isDir.boolValue else {
                lines.append("cd: directory not found or outside project")
                return
            }
            cwd = target
        case "ls":
            let target = resolve(arg.isEmpty ? "." : arg, root: root)
            guard isInside(target, root) else { lines.append("ls: path outside project"); return }
            do {
                let items = try FileManager.default.contentsOfDirectory(at: target, includingPropertiesForKeys: [.isDirectoryKey], options: [])
                    .sorted { $0.lastPathComponent.localizedCaseInsensitiveCompare($1.lastPathComponent) == .orderedAscending }
                if items.isEmpty { lines.append("(empty)") }
                for item in items {
                    let dir = (try? item.resourceValues(forKeys: [.isDirectoryKey]).isDirectory) ?? false
                    lines.append(item.lastPathComponent + (dir ? "/" : ""))
                }
            } catch { lines.append("ls: \(error.localizedDescription)") }
        case "tree", "find":
            let path = arg.isEmpty ? "." : arg
            let target = resolve(path, root: root)
            guard isInside(target, root) else { lines.append("\(name): path outside project"); return }
            var output: [String] = []
            collectTree(target, root: target, depth: 0, output: &output, limit: 500)
            lines += output.isEmpty ? ["(empty)"] : output
        case "cat":
            guard !arg.isEmpty else { lines.append("Usage: cat <file>"); return }
            let target = resolve(arg, root: root)
            guard isInside(target, root) else { lines.append("cat: path outside project"); return }
            do { lines += try store.read(target).components(separatedBy: "\n") }
            catch { lines.append("cat: \(error.localizedDescription)") }
        case "touch":
            guard !arg.isEmpty else { lines.append("Usage: touch <file>"); return }
            do {
                let target = resolve(arg, root: root)
                guard isInside(target, root), target.deletingLastPathComponent() == cwd else {
                    lines.append("touch: use a file name in the current directory")
                    return
                }
                _ = try store.createFile(named: target.lastPathComponent, in: cwd ?? root)
                lines.append("Created \(target.lastPathComponent)")
            } catch { lines.append("touch: \(error.localizedDescription)") }
        case "mkdir":
            guard !arg.isEmpty else { lines.append("Usage: mkdir <folder>"); return }
            do {
                let target = resolve(arg, root: root)
                guard isInside(target, root), target.deletingLastPathComponent() == cwd else {
                    lines.append("mkdir: use a folder name in the current directory")
                    return
                }
                try store.createFolder(named: target.lastPathComponent, in: cwd ?? root)
                lines.append("Created directory \(target.lastPathComponent)")
            } catch { lines.append("mkdir: \(error.localizedDescription)") }
        case "rm":
            guard !arg.isEmpty else { lines.append("Usage: rm <path>"); return }
            let target = resolve(arg, root: root)
            guard target != root, isInside(target, root) else { lines.append("rm: cannot delete project root or access outside it"); return }
            do {
                try store.deleteItem(target)
                if let current = cwd, isInside(current, target) { cwd = target.deletingLastPathComponent() }
                lines.append("Removed \(arg)")
            } catch { lines.append("rm: \(error.localizedDescription)") }
        case "mv", "cp":
            guard args.count >= 2 else { lines.append("Usage: \(name) <source> <destination>"); return }
            let source = resolve(args[0], root: root)
            let destination = resolve(args[1], root: root)
            guard isInside(source, root), isInside(destination, root), source != root, destination != root else {
                lines.append("\(name): paths must stay inside the project")
                return
            }
            do {
                let fm = FileManager.default
                if name == "mv" { try fm.moveItem(at: source, to: destination) }
                else { try fm.copyItem(at: source, to: destination) }
                lines.append("\(name == "mv" ? "Moved" : "Copied") \(args[0]) → \(args[1])")
            } catch { lines.append("\(name): \(error.localizedDescription)") }
        case "grep":
            guard args.count >= 2 else { lines.append("Usage: grep <text> <file>"); return }
            let target = resolve(args[1], root: root)
            guard isInside(target, root) else { lines.append("grep: path outside project"); return }
            do {
                let content = try store.read(target)
                let matches = content.components(separatedBy: "\n").enumerated().filter {
                    $0.element.localizedCaseInsensitiveContains(args[0])
                }
                lines += matches.map { "\($0.offset + 1): \($0.element)" }
                if matches.isEmpty { lines.append("No matches.") }
            } catch { lines.append("grep: \(error.localizedDescription)") }
        case "node":
            guard !arg.isEmpty else { lines.append("Usage: node <file.js>"); return }
            let target = resolve(arg, root: root)
            guard isInside(target, root) else { lines.append("node: path outside project"); return }
            do {
                let code = try store.read(target)
                working = true
                Task {
                    let result = await JSRunner.run(code)
                    lines += result.components(separatedBy: "\n")
                    working = false
                    trimOutput()
                }
            } catch { lines.append("node: \(error.localizedDescription)") }
        default:
            lines.append("\(name): command not found. Type `help`.")
        }
    }

    private func split(_ command: String) -> [String] {
        // Preserve quoted arguments for echo/grep and simple file paths with spaces.
        var parts: [String] = []
        var token = ""
        var quote: Character?
        var escaped = false
        for ch in command {
            if escaped { token.append(ch); escaped = false; continue }
            if ch == "\\" { escaped = true; continue }
            if let q = quote {
                if ch == q { quote = nil } else { token.append(ch) }
            } else if ch == "\"" || ch == "'" {
                quote = ch
            } else if ch.isWhitespace {
                if !token.isEmpty { parts.append(token); token = "" }
            } else { token.append(ch) }
        }
        if !token.isEmpty { parts.append(token) }
        return parts
    }

    private func resolve(_ path: String, root: URL) -> URL {
        let base = cwd ?? root
        let raw = path.hasPrefix("/") ? root.appendingPathComponent(String(path.dropFirst())) : base.appendingPathComponent(path)
        return raw.standardizedFileURL
    }

    private func isInside(_ candidate: URL, _ root: URL) -> Bool {
        let c = candidate.standardizedFileURL.resolvingSymlinksInPath().standardizedFileURL.path
        let r = root.standardizedFileURL.resolvingSymlinksInPath().standardizedFileURL.path
        return c == r || c.hasPrefix(r.hasSuffix("/") ? r : r + "/")
    }

    private func collectTree(_ dir: URL, root: URL, depth: Int, output: inout [String], limit: Int) {
        guard depth < 12, output.count < limit else { return }
        guard let items = try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: [.isDirectoryKey], options: []) else { return }
        for item in items.sorted(by: { $0.lastPathComponent.localizedCaseInsensitiveCompare($1.lastPathComponent) == .orderedAscending }) {
            guard output.count < limit else { break }
            let isDir = (try? item.resourceValues(forKeys: [.isDirectoryKey]).isDirectory) ?? false
            let relative = item.path.replacingOccurrences(of: root.path + "/", with: "")
            output.append(String(repeating: "  ", count: depth) + relative + (isDir ? "/" : ""))
            if isDir { collectTree(item, root: root, depth: depth + 1, output: &output, limit: limit) }
        }
    }

    private func trimOutput() {
        if lines.count > 800 { lines.removeFirst(lines.count - 800) }
    }
}

struct TerminalView: View {
    @EnvironmentObject var store: ProjectStore
    @EnvironmentObject var settings: AppSettings
    @Environment(\.colorScheme) private var scheme
    @FocusState private var inputFocused: Bool
    @StateObject private var model = TerminalModel()

    var body: some View {
        let palette = settings.palette(scheme)
        NavigationStack {
            VStack(spacing: 0) {
                HStack(spacing: 8) {
                    Circle().fill(store.current == nil ? palette.danger : palette.success).frame(width: 8, height: 8)
                    Text(store.current?.name ?? "No project selected")
                        .font(.caption.weight(.semibold)).foregroundColor(palette.muted).lineLimit(1)
                    Spacer()
                    Button { model.lines = [] } label: { Image(systemName: "trash") }
                        .accessibilityLabel("Clear terminal")
                    Button { model.previousCommand(); inputFocused = true } label: { Image(systemName: "chevron.up") }
                        .accessibilityLabel("Previous command")
                    Button { model.nextCommand(); inputFocused = true } label: { Image(systemName: "chevron.down") }
                        .accessibilityLabel("Next command")
                }
                .padding(.horizontal, 14).padding(.vertical, 10)

                ScrollViewReader { proxy in
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 5) {
                            ForEach(Array(model.lines.enumerated()), id: \.offset) { index, line in
                                Text(line.isEmpty ? " " : line)
                                    .font(.system(size: CGFloat(settings.fontSize), weight: .regular, design: .monospaced))
                                    .foregroundColor(line.hasPrefix("$ ") ? settings.accent(scheme) : palette.text)
                                    .textSelection(.enabled)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .id(index)
                            }
                        }
                        .padding(12)
                    }
                    .onChange(of: model.lines.count) { count in
                        if count > 0 { proxy.scrollTo(count - 1, anchor: .bottom) }
                    }
                }

                Divider()
                HStack(spacing: 9) {
                    Text("$").font(.system(.body, design: .monospaced).bold()).foregroundColor(settings.accent(scheme))
                    TextField("Enter command…", text: $model.input)
                        .font(.system(size: 14, design: .monospaced))
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .focused($inputFocused)
                        .submitLabel(.send)
                        .onSubmit { model.submit(store: store) }
                        .disabled(model.working)
                    Button { model.submit(store: store) } label: {
                        Image(systemName: "arrow.up.circle.fill").font(.title2)
                    }
                    .disabled(model.input.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || model.working)
                }
                .padding(12)
                .background(palette.tile)
            }
            .background(palette.bg)
            .safeAreaInset(edge: .top, spacing: 0) {
                BloomHeader(title: "Terminal", subtitle: store.current?.name) {
                    Menu {
                        Button("Help") { model.input = "help"; model.submit(store: store) }
                        Button("List files") { model.input = "ls"; model.submit(store: store) }
                        Button("Show project tree") { model.input = "tree"; model.submit(store: store) }
                        Button("Clear output", role: .destructive) { model.lines = [] }
                    } label: { Image(systemName: "ellipsis").frame(width: 40, height: 40) }
                }
            }
            .toolbar(.hidden, for: .navigationBar)
            .onAppear { model.reset(for: store.current) }
            .onChange(of: store.current) { project in model.reset(for: project) }
        }
    }
}
