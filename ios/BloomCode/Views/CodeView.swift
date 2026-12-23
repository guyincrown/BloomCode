import SwiftUI

struct CodeView: View {
    @EnvironmentObject var store: ProjectStore
    @EnvironmentObject var session: EditorSession
    @EnvironmentObject var settings: AppSettings
    @Environment(\.colorScheme) var scheme
    var goProjects: () -> Void

    @State private var showTree = false
    @State private var findTick = 0
    @State private var preview: PreviewItem?
    @State private var output: OutputItem?
    @State private var error: String?
    @State private var running = false

    var body: some View {
        let pal = settings.palette(scheme)
        NavigationStack {
            VStack(spacing: 0) {
                if let error = error {
                    Banner(text: error, isError: true).padding(10)
                }
                if store.current == nil {
                    HStack {
                        Button(action: goProjects) {
                            Label("Select project", systemImage: "folder.fill").font(.custom("Inter24pt-SemiBold", size: 15.4))
                                .foregroundColor(pal.text).padding(.horizontal, 16).padding(.vertical, 10)
                                .overlay(Capsule().stroke(pal.divider, lineWidth: 1))
                        }
                        Spacer()
                    }
                    .padding(.horizontal, 16).padding(.top, 6)
                    BloomEmptyState(title: "No project open", message: "Open or create a project to start editing.", button: "Go to projects", action: goProjects)
                } else if let f = session.active {
                    tabStrip(pal)
                    CodeTextView(text: session.binding(for: f.id),
                                 language: Language.fromFileName(f.name),
                                 fontSize: CGFloat(settings.fontSize),
                                 tabSize: settings.tabSize,
                                 wrap: settings.wrap,
                                 dark: scheme == .dark,
                                 background: pal.editor,
                                 accent: settings.accentUI(scheme),
                                 findTick: findTick)
                        .id(f.id)
                } else {
                    placeholder(icon: "doc.text", title: "No file open", button: "Open files") { showTree = true }
                }
            }
            .background(pal.bg)
            .safeAreaInset(edge: .top, spacing: 0) {
                if store.current == nil { BloomHeader(title: "Code") }
            }
            .toolbar(store.current == nil ? .hidden : .visible, for: .navigationBar)
            .navigationTitle(store.current?.name ?? "Code")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button { showTree = true } label: { Image(systemName: "sidebar.left") }
                        .disabled(store.current == nil)
                }
                ToolbarItemGroup(placement: .navigationBarTrailing) {
                    if let f = session.active {
                        Button { findTick += 1 } label: { Image(systemName: "magnifyingglass") }
                        runButton(f)
                        Button { save(f) } label: { Image(systemName: "checkmark.circle") }
                            .disabled(!f.dirty)
                    }
                }
            }
        }
        .sheet(isPresented: $showTree) { FileTreeView() }
        .sheet(item: $preview) { item in
            NavigationStack {
                WebPreview(fileURL: item.file, readRoot: item.root)
                    .ignoresSafeArea(edges: .bottom)
                    .navigationTitle(item.file.lastPathComponent)
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar { ToolbarItem(placement: .navigationBarTrailing) { Button("Done") { preview = nil } } }
            }
        }
        .sheet(item: $output) { item in
            NavigationStack {
                ScrollView {
                    Text(item.text)
                        .font(.system(.footnote, design: .monospaced))
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding()
                        .textSelection(.enabled)
                }
                .navigationTitle(item.title)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .navigationBarTrailing) { Button("Done") { output = nil } } }
            }
        }
        .onChange(of: store.current) { _ in session.closeAll() }
    }

    @ViewBuilder
    private func runButton(_ f: OpenFile) -> some View {
        let lang = Language.fromFileName(f.name)
        if lang == .html {
            Button { openPreview(f) } label: { Image(systemName: "safari") }
        } else if lang == .javascript {
            Button { runJS(f) } label: { Image(systemName: running ? "hourglass" : "play.fill") }
                .disabled(running)
        }
    }

    private func tabStrip(_ pal: Palette) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                ForEach(session.files) { f in
                    HStack(spacing: 6) {
                        LanguageBadge(lang: Language.fromFileName(f.name))
                        Text(f.name + (f.dirty ? " •" : "")).font(.footnote.weight(.semibold)).lineLimit(1)
                        Button { session.close(f.id) } label: { Image(systemName: "xmark").font(.caption2) }
                    }
                    .padding(.horizontal, 10).padding(.vertical, 7)
                    .background(f.id == session.activeID ? pal.tileHex.asColor(lighten: true) : pal.tile)
                    .clipShape(Capsule())
                    .onTapGesture { session.activeID = f.id }
                }
            }
            .padding(.horizontal, 10).padding(.vertical, 6)
        }
    }

    private func placeholder(icon: String, title: String, button: String, action: @escaping () -> Void) -> some View {
        VStack(spacing: 14) {
            Image(systemName: icon).font(.system(size: 44)).foregroundColor(.secondary)
            Text(title).font(.headline)
            Button(button, action: action).buttonStyle(AccentButtonStyle())
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func save(_ f: OpenFile) {
        do { try session.save(f.id); error = nil } catch { self.error = Gh.friendly(error) }
    }

    private func openPreview(_ f: OpenFile) {
        save(f)
        guard let p = store.current else { return }
        preview = PreviewItem(file: f.url, root: p.url)
    }

    private func runJS(_ f: OpenFile) {
        save(f)
        running = true
        let code = f.text
        let name = f.name
        Task {
            let out = await JSRunner.run(code)
            running = false
            output = OutputItem(title: name, text: out)
        }
    }
}

extension UInt32 {
    func asColor(lighten: Bool) -> Color {
        let r = Double((self >> 16) & 0xFF), g = Double((self >> 8) & 0xFF), b = Double(self & 0xFF)
        let d: Double = lighten ? 22 : 0
        return Color(.sRGB, red: Swift.min((r + d) / 255, 1), green: Swift.min((g + d) / 255, 1), blue: Swift.min((b + d) / 255, 1), opacity: 1)
    }
}
