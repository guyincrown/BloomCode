import SwiftUI
import UniformTypeIdentifiers

private enum TreePrompt: Identifiable {
    case newFile(URL), newFolder(URL), rename(URL)
    var id: String {
        switch self {
        case .newFile(let u): return "nf" + u.path
        case .newFolder(let u): return "nd" + u.path
        case .rename(let u): return "rn" + u.path
        }
    }
    var title: String {
        switch self {
        case .newFile: return "New file"
        case .newFolder: return "New folder"
        case .rename: return "Rename"
        }
    }
}

struct FileTreeView: View {
    @EnvironmentObject var store: ProjectStore
    @EnvironmentObject var session: EditorSession
    @EnvironmentObject var settings: AppSettings
    @Environment(\.colorScheme) var scheme
    @Environment(\.dismiss) var dismiss

    @State private var nodes: [FileNode] = []
    @State private var prompt: TreePrompt?
    @State private var promptText = ""
    @State private var deleteNode: FileNode?
    @State private var importing = false
    @State private var error: String?

    var body: some View {
        let pal = settings.palette(scheme)
        NavigationStack {
            List {
                if let error = error {
                    Banner(text: error, isError: true).listRowBackground(Color.clear).listRowSeparator(.hidden)
                }
                OutlineGroup(nodes, children: \.children) { node in
                    row(node, pal)
                }
            }
            .scrollContentBackground(.hidden)
            .background(pal.bg)
            .navigationTitle(store.current?.name ?? "Files")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) { Button("Done") { dismiss() } }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Menu {
                        Button { ask(.newFile(root)) } label: { Label("New file", systemImage: "doc.badge.plus") }
                        Button { ask(.newFolder(root)) } label: { Label("New folder", systemImage: "folder.badge.plus") }
                        Button { importing = true } label: { Label("Import files…", systemImage: "square.and.arrow.down") }
                    } label: { Image(systemName: "plus") }
                }
            }
        }
        .onAppear(perform: reload)
        .fileImporter(isPresented: $importing, allowedContentTypes: [.item], allowsMultipleSelection: true) { result in
            if case .success(let urls) = result {
                do { try store.importFiles(urls, into: root); reload() } catch { self.error = Gh.friendly(error) }
            }
        }
        .alert(prompt?.title ?? "", isPresented: Binding(get: { prompt != nil }, set: { if !$0 { prompt = nil } })) {
            TextField("Name", text: $promptText)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled(true)
            Button("OK") { if let p = prompt { apply(p) } }
            Button("Cancel", role: .cancel) { prompt = nil }
        }
        .alert("Delete?", isPresented: Binding(get: { deleteNode != nil }, set: { if !$0 { deleteNode = nil } })) {
            Button("Delete", role: .destructive) {
                if let n = deleteNode {
                    session.closeUnder(n.url)
                    do { try store.deleteItem(n.url); error = nil } catch { self.error = Gh.friendly(error) }
                    reload()
                }
                deleteNode = nil
            }
            Button("Cancel", role: .cancel) { deleteNode = nil }
        } message: {
            Text("\"\(deleteNode?.name ?? "")\" will be removed from this device.")
        }
    }

    private var root: URL { store.current?.url ?? store.root }

    private func reload() { nodes = store.tree(of: root) }

    private func ask(_ p: TreePrompt, initial: String = "") {
        promptText = initial
        prompt = p
    }

    private func apply(_ p: TreePrompt) {
        do {
            switch p {
            case .newFile(let dir):
                let u = try store.createFile(named: promptText, in: dir)
                try session.open(u, store: store)
                prompt = nil
                reload()
                dismiss()
                return
            case .newFolder(let dir):
                try store.createFolder(named: promptText, in: dir)
            case .rename(let url):
                session.closeUnder(url)
                _ = try store.renameItem(url, to: promptText)
            }
            error = nil
        } catch {
            self.error = Gh.friendly(error)
        }
        prompt = nil
        reload()
    }

    @ViewBuilder
    private func row(_ node: FileNode, _ pal: Palette) -> some View {
        HStack(spacing: 10) {
            if node.isDir {
                Image(systemName: "folder.fill").foregroundColor(settings.accent(scheme))
            } else {
                LanguageBadge(lang: Language.fromFileName(node.name))
            }
            Text(node.name).foregroundColor(pal.text).lineLimit(1)
            Spacer()
        }
        .contentShape(Rectangle())
        .onTapGesture {
            if !node.isDir {
                do { try session.open(node.url, store: store); dismiss() } catch { self.error = Gh.friendly(error) }
            }
        }
        .contextMenu {
            if node.isDir {
                Button { ask(.newFile(node.url)) } label: { Label("New file here", systemImage: "doc.badge.plus") }
                Button { ask(.newFolder(node.url)) } label: { Label("New folder here", systemImage: "folder.badge.plus") }
            }
            if node.url.pathExtension.lowercased() == "zip" {
                Button {
                    do { try store.extract(node.url); error = nil } catch { self.error = Gh.friendly(error) }
                    reload()
                } label: { Label("Extract here", systemImage: "archivebox") }
            }
            Button { ask(.rename(node.url), initial: node.name) } label: { Label("Rename", systemImage: "pencil") }
            Button(role: .destructive) { deleteNode = node } label: { Label("Delete", systemImage: "trash") }
        }
        .swipeActions {
            Button(role: .destructive) { deleteNode = node } label: { Label("Delete", systemImage: "trash") }
        }
    }
}
