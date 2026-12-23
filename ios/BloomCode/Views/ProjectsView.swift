import SwiftUI
import UniformTypeIdentifiers

struct ProjectsView: View {
    @EnvironmentObject var store: ProjectStore
    @EnvironmentObject var session: EditorSession
    @EnvironmentObject var settings: AppSettings
    @Environment(\.colorScheme) var scheme
    var openCode: () -> Void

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
            Group {
                if store.projects.isEmpty {
                    VStack(spacing: 14) {
                        Image(systemName: "folder.badge.plus").font(.system(size: 44)).foregroundColor(pal.muted)
                        Text("No projects yet").font(.headline)
                        Text("Create one from a template, import a ZIP, or clone a repository from the Hub tab.")
                            .font(.subheadline).foregroundColor(pal.muted).multilineTextAlignment(.center)
                        Button { showNew = true } label: { Label("New project", systemImage: "plus") }
                            .buttonStyle(AccentButtonStyle())
                    }
                    .padding(32)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    List {
                        if let error = error {
                            Banner(text: error, isError: true).listRowBackground(Color.clear).listRowSeparator(.hidden)
                        }
                        ForEach(store.projects) { p in
                            Button {
                                if store.current != p { session.closeAll() }
                                store.current = p
                                openCode()
                            } label: {
                                HStack(spacing: 12) {
                                    Image(systemName: "folder.fill").foregroundColor(settings.accent(scheme))
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(p.name).font(.body.weight(.semibold)).foregroundColor(pal.text)
                                        if GitSync.loadMeta(p.url) != nil {
                                            Text("Linked to GitHub").font(.caption).foregroundColor(pal.muted)
                                        }
                                    }
                                    Spacer()
                                    if store.current == p { Image(systemName: "checkmark").foregroundColor(settings.accent(scheme)) }
                                }
                            }
                            .listRowBackground(pal.tile)
                            .contextMenu {
                                Button { renameText = p.name; renameTarget = p } label: { Label("Rename", systemImage: "pencil") }
                                Button { exportZip(p) } label: { Label("Export ZIP", systemImage: "square.and.arrow.up") }
                                Button(role: .destructive) { deleteTarget = p } label: { Label("Delete", systemImage: "trash") }
                            }
                            .swipeActions {
                                Button(role: .destructive) { deleteTarget = p } label: { Label("Delete", systemImage: "trash") }
                            }
                        }
                    }
                    .scrollContentBackground(.hidden)
                }
            }
            .background(pal.bg)
            .navigationTitle("Projects")
            .toolbar {
                ToolbarItemGroup(placement: .navigationBarTrailing) {
                    Button { showForge = true } label: { Image(systemName: "hammer") }.accessibilityLabel("BotForge")
                    Button { importing = true } label: { Image(systemName: "square.and.arrow.down") }
                    Button { showNew = true } label: { Image(systemName: "plus") }
                }
            }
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
