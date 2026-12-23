import SwiftUI

@MainActor
final class GitModel: ObservableObject {
    @Published var meta: GitSync.Meta?
    @Published var changes: [GitSync.Change] = []
    @Published var busy = false
    @Published var message: String?
    @Published var error: String?

    func refresh(_ project: Project?) async {
        guard let p = project else { meta = nil; changes = []; return }
        let url = p.url
        let result = await Task.detached(priority: .userInitiated) { () -> (GitSync.Meta?, [GitSync.Change]) in
            guard let m = GitSync.loadMeta(url) else { return (nil, []) }
            return (m, GitSync.status(url, meta: m))
        }.value
        meta = result.0
        changes = result.1
    }

    private func run(_ project: Project, account: Account, _ work: () async throws -> String) async {
        busy = true
        error = nil
        message = nil
        do { message = try await work() }
        catch {
            self.error = Gh.friendly(error)
            account.handle(error)
        }
        await refresh(project)
        busy = false
    }

    func push(_ p: Project, account: Account, commitMessage: String, name: String, email: String) async {
        await run(p, account: account) {
            let t = try Gh.need(account.token)
            return try await GitSync.push(p.url, token: t, message: commitMessage, name: name, email: email)
        }
    }

    func pull(_ p: Project, account: Account) async {
        await run(p, account: account) {
            let t = try Gh.need(account.token)
            return try await GitSync.pull(p.url, token: t)
        }
    }

    func discard(_ p: Project, path: String, account: Account) async {
        await run(p, account: account) {
            let t = try Gh.need(account.token)
            try await GitSync.discard(p.url, path: path, token: t)
            return "Discarded changes to \(path)."
        }
    }

    func publish(_ p: Project, account: Account, name: String, isPrivate: Bool, settings: AppSettings) async {
        await run(p, account: account) {
            let t = try Gh.need(account.token)
            let full = try await GitSync.publish(p.url, name: name, isPrivate: isPrivate, token: t)
            return try await GitSync.push(p.url, token: t, message: "Initial commit from BloomCode",
                                          name: settings.ghName, email: settings.ghEmail)
                + " Repository: \(full)."
        }
    }
}

@MainActor
struct GitView: View {
    @EnvironmentObject var store: ProjectStore
    @EnvironmentObject var session: EditorSession
    @EnvironmentObject var settings: AppSettings
    @EnvironmentObject var account: Account
    @Environment(\.colorScheme) var scheme
    @StateObject private var model = GitModel()
    @Environment(\.tabActive) private var tabActive
    var goHub: () -> Void
    var goProjects: () -> Void

    @State private var commitMessage = ""
    @State private var repoName = ""
    @State private var makePrivate = true

    var body: some View {
        let pal = settings.palette(scheme)
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    if let e = model.error { Banner(text: e, isError: true) }
                    if let m = model.message { Banner(text: m, isError: false) }
                    if let p = store.current {
                        if let meta = model.meta { connected(p, meta, pal) } else { notConnected(p, pal) }
                    } else {
                        VStack(spacing: 14) {
                            Image(systemName: "arrow.triangle.branch").font(.system(size: 40)).foregroundColor(pal.muted)
                            Text("No project open").font(.headline).foregroundColor(pal.text)
                            Button("Go to Projects") { goProjects() }.buttonStyle(AccentButtonStyle())
                        }
                        .padding(.top, 120)
                    }
                }
                .padding(16)
            }
            .background(pal.bg)
            .navigationTitle("Git")
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button { session.saveAll(); Task { await model.refresh(store.current) } } label: { Image(systemName: "arrow.clockwise") }
                }
            }
        }
        .task(id: store.current) {
            session.saveAll()
            await model.refresh(store.current)
        }
        .onAppear {
            session.saveAll()
            Task { await model.refresh(store.current) }
        }
        .onChange(of: tabActive) { active in
            if active {
                session.saveAll()
                Task { await model.refresh(store.current) }
            }
        }
    }

    @ViewBuilder
    private func connected(_ p: Project, _ meta: GitSync.Meta, _ pal: Palette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(meta.repo).font(.headline)
            Text("Branch \(meta.branch) · commit \(String(meta.headSha.prefix(7)))").font(.footnote).foregroundColor(pal.muted)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .tile()

        if !account.signedIn {
            VStack(alignment: .leading, spacing: 10) {
                Text("Sign in to GitHub to push and pull.").font(.subheadline)
                Button("Open Hub") { goHub() }.buttonStyle(AccentButtonStyle())
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .tile()
        }

        VStack(alignment: .leading, spacing: 10) {
            Text("Changes (\(model.changes.count))").font(.subheadline.weight(.semibold))
            if model.changes.isEmpty {
                Text("Nothing to commit.").font(.footnote).foregroundColor(pal.muted)
            } else {
                ForEach(model.changes) { ch in
                    HStack(spacing: 10) {
                        Text(ch.kind.rawValue)
                            .font(.system(size: 12, weight: .bold, design: .monospaced))
                            .foregroundColor(color(ch.kind, pal))
                            .frame(width: 18)
                        Text(ch.path).font(.footnote).lineLimit(1).truncationMode(.middle)
                        Spacer()
                        Button {
                            Task { await model.discard(p, path: ch.path, account: account) }
                        } label: { Image(systemName: "arrow.uturn.backward").font(.footnote) }
                            .buttonStyle(.borderless)
                            .disabled(model.busy || !account.signedIn)
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .tile()

        VStack(spacing: 10) {
            TextField("Commit message", text: $commitMessage, axis: .vertical)
                .lineLimit(1...4)
                .padding(12)
                .background(pal.field)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            HStack(spacing: 10) {
                Button {
                    Task { await model.pull(p, account: account) }
                } label: { Label("Pull", systemImage: "arrow.down").frame(maxWidth: .infinity) }
                    .buttonStyle(.bordered)
                    .disabled(model.busy || !account.signedIn)
                Button {
                    let msg = commitMessage.trimmingCharacters(in: .whitespacesAndNewlines)
                    Task {
                        await model.push(p, account: account, commitMessage: msg, name: settings.ghName, email: settings.ghEmail)
                        if model.error == nil { commitMessage = "" }
                    }
                } label: { Label("Commit & Push", systemImage: "arrow.up").frame(maxWidth: .infinity) }
                    .buttonStyle(AccentButtonStyle())
                    .disabled(model.busy || !account.signedIn || model.changes.isEmpty
                              || commitMessage.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
            if model.busy { ProgressView().padding(.top, 4) }
        }
    }

    @ViewBuilder
    private func notConnected(_ p: Project, _ pal: Palette) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("This project is not linked to GitHub").font(.headline)
            Text("Clone a repository from the Hub tab, or publish this project as a new repository.")
                .font(.footnote).foregroundColor(pal.muted)
            Button("Go to Hub") { goHub() }.buttonStyle(.bordered)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .tile()

        if account.signedIn {
            VStack(alignment: .leading, spacing: 10) {
                Text("Publish to GitHub").font(.subheadline.weight(.semibold))
                TextField("Repository name", text: $repoName)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled(true)
                    .padding(12)
                    .background(pal.field)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                Toggle("Private repository", isOn: $makePrivate).tint(.green)
                Button {
                    let n = repoName.trimmingCharacters(in: .whitespaces)
                    Task { await model.publish(p, account: account, name: n.isEmpty ? p.name : n, isPrivate: makePrivate, settings: settings) }
                } label: { Label("Create repository and push", systemImage: "icloud.and.arrow.up").frame(maxWidth: .infinity) }
                    .buttonStyle(AccentButtonStyle())
                    .disabled(model.busy)
                if model.busy { ProgressView() }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .tile()
            .onAppear { if repoName.isEmpty { repoName = p.name.replacingOccurrences(of: " ", with: "-") } }
        }
    }

    private func color(_ k: GitSync.Change.Kind, _ pal: Palette) -> Color {
        switch k {
        case .added: return pal.success
        case .modified: return pal.warning
        case .deleted: return pal.danger
        }
    }
}
