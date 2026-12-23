import SwiftUI
import UniformTypeIdentifiers

struct ProjectsView: View {
    @EnvironmentObject var store: ProjectStore
    @EnvironmentObject var session: EditorSession
    @EnvironmentObject var settings: AppSettings
    @Environment(\.colorScheme) var scheme
    var openCode: () -> Void
    var openHub: () -> Void
    @State private var query = ""
    @State private var searching = false

    @State private var showNew = false
    @State private var showForge = false
    @State private var importing = false
    @State private var error: String?
    @State private var renameTarget: Project?
    @State private var renameText = ""
    @State private var deleteTarget: Project?
    @State private var share: ShareItem?

    var body: some View {
        let pal = settings.palette(scheme)
        NavigationStack {
            VStack(spacing: 0) {
                BloomHeader(title: "Projects", subtitle: store.current.map { "Open: \($0.name)" }) {
                    CircleButton(icon: "icloud.and.arrow.down.fill", label: "Clone from GitHub", action: openHub)
                    CircleButton(icon: "arrow.down.to.line", label: "Import") { importing = true }
                    CircleButton(icon: "plus", label: "New project") { showNew = true }
                }
                HStack(spacing: 10) {
                    if !searching { ModeSwitch(openForge: { showForge = true }) }
                    Spacer(minLength: 0)
                    if store.projects.count > 3 {
                        if searching {
                            TextField("Search projects", text: $query)
                                .textInputAutocapitalization(.never)
                                .autocorrectionDisabled(true)
                                .padding(.horizontal, 14).padding(.vertical, 9)
                                .background(Capsule().fill(pal.field))
                        }
                        CircleButton(icon: searching ? "xmark" : "magnifyingglass", label: "Search projects") {
                            withAnimation { searching.toggle(); query = "" }
                        }
                    }
                }
                .padding(.horizontal, 20).padding(.vertical, 4)
                if let error = error { Banner(text: error, isError: true).padding(.horizontal, 16) }
                if store.projects.isEmpty {
                    BloomEmptyState(title: "No projects", message: "Create one, import a ZIP, or clone from GitHub.", button: "New project") { showNew = true }
                } else {
                    ScrollView {
                        LazyVStack(spacing: 10) {
                            if let p = now { nowCard(p, pal) }
                            ForEach(others) { p in row(p, pal) }
                        }
                        .padding(.horizontal, 16).padding(.top, 4).padding(.bottom, 16)
                    }
                }
            }
            .background(pal.bg.ignoresSafeArea())
            .toolbar(.hidden, for: .navigationBar)
        }
        .fullScreenCover(isPresented: $showForge) { BotForgeView() }
        .sheet(isPresented: $showNew) { NewProjectSheet(onCreated: { openCode() }) }
        .sheet(item: $share) { ShareSheet(items: [$0.url]) }
        .fileImporter(isPresented: $importing, allowedContentTypes: [.zip]) { result in
            switch result {
            case .success(let url):
                do {
                    session.closeAll()
                    _ = try store.importZip(url)
                    error = nil
                    openCode()
                } catch { self.error = Gh.friendly(error) }
            case .failure(let e):
                error = e.localizedDescription
            }
        }
        .alert("Rename project", isPresented: Binding(get: { renameTarget != nil }, set: { if !$0 { renameTarget = nil } })) {
            TextField("Name", text: $renameText)
            Button("Rename") {
                if let t = renameTarget {
                    do { session.closeAll(); try store.rename(t, to: renameText); error = nil } catch { self.error = Gh.friendly(error) }
                }
                renameTarget = nil
            }
            Button("Cancel", role: .cancel) { renameTarget = nil }
        }
        .alert("Delete project?", isPresented: Binding(get: { deleteTarget != nil }, set: { if !$0 { deleteTarget = nil } })) {
            Button("Delete", role: .destructive) {
                if let t = deleteTarget {
                    do { session.closeAll(); try store.delete(t); error = nil } catch { self.error = Gh.friendly(error) }
                }
                deleteTarget = nil
            }
            Button("Cancel", role: .cancel) { deleteTarget = nil }
        } message: {
            Text("\"\(deleteTarget?.name ?? "")\" and all its files will be removed from this device.")
        }
    }

    // MARK: Layout (mirrors Android ProjectsScreen + NowCard)

    private var trimmed: String { query.trimmingCharacters(in: .whitespaces) }
    private var now: Project? { trimmed.isEmpty ? store.current : nil }
    private var others: [Project] {
        store.projects.filter { $0 != now && (trimmed.isEmpty || $0.name.localizedCaseInsensitiveContains(trimmed)) }
    }

    private func nowCard(_ p: Project, _ pal: Palette) -> some View {
        let lang = mainLanguage(p)
        return VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 14) {
                if let lang = lang { LanguageBadge(lang: lang).scaleEffect(1.7).frame(width: 44, height: 44) }
                VStack(alignment: .leading, spacing: 0) {
                    Text(p.name).bloom(26.4).foregroundColor(pal.text).lineLimit(1)
                    Text("Opened \(ago(p))").bloom(13.2).foregroundColor(pal.muted)
                }
                Spacer(minLength: 0)
                options(p, pal)
            }
            Text(GitSync.loadMeta(p.url) != nil ? "Linked to GitHub" : "No Git yet").bloom(15.4).foregroundColor(pal.text)
        }
        .padding(16)
        .background(RoundedRectangle(cornerRadius: 28, style: .continuous).fill(pal.tile))
        .overlay(RoundedRectangle(cornerRadius: 28, style: .continuous).stroke(pal.divider, lineWidth: 1))
        .contentShape(Rectangle())
        .onTapGesture { open(p) }
        .contextMenu { menuItems(p) }
    }

    private func row(_ p: Project, _ pal: Palette) -> some View {
        VStack(spacing: 0) {
            Rectangle().fill(pal.divider).frame(height: 1)
            HStack(spacing: 8) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(p.name).bloom(26.4).foregroundColor(pal.text).lineLimit(1)
                    Text("\(mainLanguage(p)?.label ?? "Project") · \(ago(p))").bloom(13.2).foregroundColor(pal.muted)
                }
                Spacer(minLength: 0)
                if store.current == p {
                    Text("open").bloom(12.1).foregroundColor(pal.muted)
                        .padding(.horizontal, 7).padding(.vertical, 2)
                        .background(RoundedRectangle(cornerRadius: 8).fill(pal.tile))
                }
                options(p, pal)
            }
            .padding(.leading, 4).padding(.vertical, 22)
        }
        .contentShape(Rectangle())
        .onTapGesture { open(p) }
        .contextMenu { menuItems(p) }
    }

    private func options(_ p: Project, _ pal: Palette) -> some View {
        Menu { menuItems(p) } label: {
            Image(systemName: "ellipsis").rotationEffect(.degrees(90))
                .foregroundColor(pal.text).frame(width: 40, height: 40)
        }
        .accessibilityLabel("Project options")
    }

    @ViewBuilder private func menuItems(_ p: Project) -> some View {
        Button { renameText = p.name; renameTarget = p } label: { Label("Rename", systemImage: "pencil") }
        Button { exportZip(p) } label: { Label("Export ZIP", systemImage: "square.and.arrow.up") }
        Button(role: .destructive) { deleteTarget = p } label: { Label("Delete", systemImage: "trash") }
    }

    private func open(_ p: Project) {
        if store.current != p { session.closeAll() }
        UserDefaults.standard.set(Date(), forKey: "opened." + p.name)
        store.current = p
        openCode()
    }

    private func ago(_ p: Project) -> String {
        let saved = UserDefaults.standard.object(forKey: "opened." + p.name) as? Date
        let modified = try? p.url.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate
        let date = saved ?? modified ?? Date()
        if Date().timeIntervalSince(date) < 60 { return "just now" }
        return RelativeDateTimeFormatter().localizedString(for: date, relativeTo: Date())
    }

    /// The most common source language in the project.
    private func mainLanguage(_ p: Project) -> Language? {
        guard let walk = FileManager.default.enumerator(at: p.url, includingPropertiesForKeys: nil, options: [.skipsHiddenFiles]) else { return nil }
        var counts: [Language: Int] = [:]
        var seen = 0
        for case let url as URL in walk {
            if url.lastPathComponent == "node_modules" { walk.skipDescendants(); continue }
            let lang = Language.fromFileName(url.lastPathComponent)
            if lang == .plain || lang == .json || lang == .markdown { continue }
            counts[lang, default: 0] += 1
            seen += 1
            if seen >= 400 { break }
        }
        return counts.max { $0.value < $1.value }?.key
    }

    private func exportZip(_ p: Project) {
        session.saveAll()
        do { share = ShareItem(url: try store.exportZip(p)); error = nil } catch { self.error = Gh.friendly(error) }
    }
}

struct NewProjectSheet: View {
    @EnvironmentObject var store: ProjectStore
    @EnvironmentObject var session: EditorSession
    @Environment(\.dismiss) var dismiss
    var onCreated: () -> Void
    @State private var name = ""
    @State private var templateID = "web"
    @State private var error: String?

    var body: some View {
        NavigationStack {
            Form {
                Section("Name") {
                    TextField("my-project", text: $name)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled(true)
                }
                Section("Template") {
                    ForEach(Templates.all) { t in
                        Button {
                            templateID = t.id
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(t.title).foregroundColor(.primary)
                                    Text(t.note).font(.caption).foregroundColor(.secondary)
                                }
                                Spacer()
                                if templateID == t.id { Image(systemName: "checkmark") }
                            }
                        }
                    }
                }
                if let error = error {
                    Section { Text(error).foregroundColor(.red).font(.footnote) }
                }
            }
            .navigationTitle("New project")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Create") {
                        do {
                            session.closeAll()
                            let t = Templates.all.first { $0.id == templateID } ?? Templates.all[0]
                            try store.create(name: name, template: t)
                            dismiss()
                            onCreated()
                        } catch { self.error = Gh.friendly(error) }
                    }
                    .disabled(name.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
        }
    }
}
