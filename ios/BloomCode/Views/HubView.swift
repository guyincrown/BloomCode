import SwiftUI

@MainActor
final class HubModel: ObservableObject {
    @Published var repos: [Repo] = []
    @Published var loading = false
    @Published var error: String?

    func load(account: Account) async {
        guard let t = account.token else { repos = []; return }
        loading = true
        error = nil
        do { repos = try await Gh.repos(t) }
        catch {
            self.error = Gh.friendly(error)
            account.handle(error)
        }
        loading = false
    }
}

@MainActor
struct HubView: View {
    @EnvironmentObject var account: Account
    @EnvironmentObject var settings: AppSettings
    @EnvironmentObject var store: ProjectStore
    @EnvironmentObject var session: EditorSession
    @Environment(\.colorScheme) var scheme
    @Environment(\.openURL) var openURL
    @StateObject private var model = HubModel()
    @State private var search = ""
    var openProjects: () -> Void

    var body: some View {
        let pal = settings.palette(scheme)
        NavigationStack {
            Group {
                if !account.signedIn { signIn(pal) } else { repoList(pal) }
            }
            .background(pal.bg)
            .safeAreaInset(edge: .top, spacing: 0) {
                BloomHeader(title: "Hub") {
                    if account.signedIn {
                        CircleButton(icon: "arrow.clockwise", label: "Refresh") { Task { await model.load(account: account) } }
                    }
                }
            }
            .toolbar(.hidden, for: .navigationBar)
        }
        .task(id: account.token) { if account.signedIn { await model.load(account: account) } }
    }

    private func signIn(_ pal: Palette) -> some View {
        ScrollView {
            VStack(spacing: 16) {
                Image(systemName: "cloud").font(.system(size: 44)).foregroundColor(pal.muted).padding(.top, 40)
                Text("Sign in to GitHub").font(.title3.weight(.semibold))
                Text("Browse your repositories, clone them as projects and watch Actions runs.")
                    .font(.subheadline).foregroundColor(pal.muted).multilineTextAlignment(.center)
                if let dc = account.deviceCode {
                    VStack(spacing: 10) {
                        Text("Enter this code on GitHub").font(.footnote).foregroundColor(pal.muted)
                        Text(dc.userCode).font(.system(size: 34, weight: .bold, design: .monospaced))
                        Text("Copied to your clipboard").font(.caption).foregroundColor(pal.muted)
                        Button {
                            UIPasteboard.general.string = dc.userCode
                            if let u = URL(string: dc.verificationUri) { openURL(u) }
                        } label: { Label("Open GitHub", systemImage: "safari").frame(maxWidth: .infinity) }
                            .buttonStyle(AccentButtonStyle())
                        HStack(spacing: 8) {
                            ProgressView()
                            Text("Waiting for approval…").font(.footnote).foregroundColor(pal.muted)
                        }
                        Button("Cancel", role: .cancel) { account.cancel() }
                    }
                    .frame(maxWidth: .infinity)
                    .tile()
                } else {
                    Button { account.start(settings: settings) } label: {
                        Label("Sign in with GitHub", systemImage: "person.crop.circle.badge.checkmark").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(AccentButtonStyle())
                    .disabled(account.busy)
                }
                if let e = account.error { Banner(text: e, isError: true) }
            }
            .padding(20)
        }
    }

    private func repoList(_ pal: Palette) -> some View {
        let shown = search.isEmpty ? model.repos : model.repos.filter { $0.fullName.localizedCaseInsensitiveContains(search) }
        return List {
            if let e = model.error { Banner(text: e, isError: true).listRowBackground(Color.clear).listRowSeparator(.hidden) }
            if model.loading && model.repos.isEmpty {
                HStack { Spacer(); ProgressView(); Spacer() }.listRowBackground(Color.clear)
            }
            ForEach(shown) { r in
                NavigationLink {
                    RepoDetailView(repo: r, openProjects: openProjects)
                } label: {
                    VStack(alignment: .leading, spacing: 3) {
                        HStack(spacing: 6) {
                            Text(r.name).font(.body.weight(.semibold))
                            if r.isPrivate { Image(systemName: "lock.fill").font(.caption2).foregroundColor(pal.muted) }
                        }
                        if let d = r.description, !d.isEmpty {
                            Text(d).font(.footnote).foregroundColor(pal.muted).lineLimit(2)
                        }
                        Text([r.language, relativeTime(r.updatedAt)].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · "))
                            .font(.caption).foregroundColor(pal.muted)
                    }
                }
                .listRowBackground(pal.tile)
            }
        }
        .scrollContentBackground(.hidden)
        .searchable(text: $search, prompt: "Search repositories")
        .refreshable { await model.load(account: account) }
    }
}

@MainActor
struct RepoDetailView: View {
    let repo: Repo
    var openProjects: () -> Void
    @EnvironmentObject var account: Account
    @EnvironmentObject var store: ProjectStore
    @EnvironmentObject var session: EditorSession
    @EnvironmentObject var settings: AppSettings
    @Environment(\.colorScheme) var scheme
    @Environment(\.openURL) var openURL

    @State private var section = 0
    @State private var runs: [WorkflowRun] = []
    @State private var releases: [Release] = []
    @State private var loading = false
    @State private var error: String?
    @State private var message: String?
    @State private var cloning = false

    var body: some View {
        let pal = settings.palette(scheme)
        List {
            Section {
                VStack(alignment: .leading, spacing: 8) {
                    Text(repo.fullName).font(.headline)
                    if let d = repo.description, !d.isEmpty { Text(d).font(.footnote).foregroundColor(pal.muted) }
                    Text("Default branch: \(repo.defaultBranch)").font(.caption).foregroundColor(pal.muted)
                    Button { clone() } label: {
                        Label(cloning ? "Cloning…" : "Clone as project", systemImage: "square.and.arrow.down").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(AccentButtonStyle())
                    .disabled(cloning)
                }
                .listRowBackground(pal.tile)
                if let e = error { Banner(text: e, isError: true).listRowBackground(Color.clear) }
                if let m = message { Banner(text: m, isError: false).listRowBackground(Color.clear) }
            }
            Section {
                Picker("Section", selection: $section) {
                    Text("Actions").tag(0)
                    Text("Releases").tag(1)
                }
                .pickerStyle(.segmented)
                .listRowBackground(Color.clear)
            }
            if loading { HStack { Spacer(); ProgressView(); Spacer() }.listRowBackground(Color.clear) }
            if section == 0 {
                ForEach(runs) { r in runRow(r, pal) }
                if !loading && runs.isEmpty { Text("No workflow runs.").foregroundColor(pal.muted).listRowBackground(Color.clear) }
            } else {
                ForEach(releases) { r in releaseRow(r, pal) }
                if !loading && releases.isEmpty { Text("No releases.").foregroundColor(pal.muted).listRowBackground(Color.clear) }
            }
        }
        .scrollContentBackground(.hidden)
        .background(pal.bg)
        .navigationTitle(repo.name)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                if let u = URL(string: repo.htmlUrl) { Button { openURL(u) } label: { Image(systemName: "safari") } }
            }
        }
        .task { await load() }
        .refreshable { await load() }
    }

    private func runRow(_ r: WorkflowRun, _ pal: Palette) -> some View {
        let (icon, tint): (String, Color) = {
            switch (r.status ?? "", r.conclusion ?? "") {
            case ("completed", "success"): return ("checkmark.circle.fill", pal.success)
            case ("completed", "failure"), ("completed", "timed_out"): return ("xmark.circle.fill", pal.danger)
            case ("completed", _): return ("minus.circle.fill", pal.muted)
            default: return ("clock.fill", pal.warning)
            }
        }()
        return HStack(spacing: 10) {
            Image(systemName: icon).foregroundColor(tint)
            VStack(alignment: .leading, spacing: 2) {
                Text(r.displayTitle ?? r.name ?? "Run").font(.subheadline.weight(.semibold)).lineLimit(2)
                Text([r.name, r.headBranch, relativeTime(r.createdAt)].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · "))
                    .font(.caption).foregroundColor(pal.muted)
            }
            Spacer()
            Menu {
                if let u = URL(string: r.htmlUrl) { Button { openURL(u) } label: { Label("Open on GitHub", systemImage: "safari") } }
                Button { rerun(r) } label: { Label("Re-run", systemImage: "arrow.clockwise") }
            } label: { Image(systemName: "ellipsis.circle") }
        }
        .listRowBackground(pal.tile)
    }

    private func releaseRow(_ r: Release, _ pal: Palette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(r.name?.isEmpty == false ? r.name! : r.tagName).font(.subheadline.weight(.semibold))
                if r.prerelease { Text("pre-release").font(.caption2).foregroundColor(pal.warning) }
                if r.draft { Text("draft").font(.caption2).foregroundColor(pal.muted) }
            }
            Text("\(r.tagName) · \(relativeTime(r.publishedAt))").font(.caption).foregroundColor(pal.muted)
            ForEach(r.assets) { a in
                if let u = URL(string: a.browserDownloadUrl) {
                    Button { openURL(u) } label: {
                        Label("\(a.name) (\(ByteCountFormatter.string(fromByteCount: Int64(a.size), countStyle: .file)))", systemImage: "arrow.down.circle")
                            .font(.footnote)
                    }
                }
            }
        }
        .listRowBackground(pal.tile)
    }

    private func load() async {
        guard let t = account.token else { return }
        loading = true
        error = nil
        do {
            async let a = Gh.runs(repo.fullName, t)
            async let b = Gh.releases(repo.fullName, t)
            runs = try await a
            releases = try await b
        } catch {
            self.error = Gh.friendly(error)
            account.handle(error)
        }
        loading = false
    }

    private func rerun(_ r: WorkflowRun) {
        Task {
            do {
                let t = try Gh.need(account.token)
                try await Gh.rerun(repo.fullName, r.id, t)
                message = "Run queued again."
                error = nil
                await load()
            } catch { self.error = Gh.friendly(error) }
        }
    }

    private func clone() {
        guard let t = account.token else { return }
        cloning = true
        error = nil
        message = nil
        Task {
            do {
                session.closeAll()
                let name = try await GitSync.clone(repo, token: t, root: store.root)
                store.reload()
                store.current = store.projects.first { $0.name == name }
                message = "Cloned into project \"\(name)\"."
                openProjects()
            } catch {
                self.error = Gh.friendly(error)
                account.handle(error)
            }
            cloning = false
        }
    }
}
