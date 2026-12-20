import SwiftUI

struct RootView: View {
    @EnvironmentObject var settings: AppSettings
    @EnvironmentObject var session: EditorSession
    @EnvironmentObject var store: ProjectStore
    @EnvironmentObject var discord: DiscordPresence
    @Environment(\.colorScheme) var scheme
    @Environment(\.scenePhase) var phase
    @State private var tab = 0
    @State private var showTour = false

    var body: some View {
        TabView(selection: $tab) {
            ProjectsView(openCode: { tab = 1 })
                .tabItem { Label("Projects", systemImage: "square.grid.2x2") }.tag(0)
            CodeView(goProjects: { tab = 0 })
                .tabItem { Label("Code", systemImage: "chevron.left.forwardslash.chevron.right") }.tag(1)
            TerminalView()
                .tabItem { Label("Terminal", systemImage: "terminal") }.tag(2)
            GitView(goHub: { tab = 4 })
                .tabItem { Label("Git", systemImage: "arrow.triangle.branch") }.tag(3)
            HubView(openProjects: { tab = 0 })
                .tabItem { Label("Hub", systemImage: "cloud") }.tag(4)
            SettingsView(replayTour: { showTour = true })
                .tabItem { Label("Settings", systemImage: "gearshape") }.tag(5)
        }
        .tint(settings.accent(settings.effective(scheme)))
        .preferredColorScheme(settings.preferredScheme)
        .fullScreenCover(isPresented: $showTour) {
            TutorialView(onDone: {
                settings.tourDone = true
                showTour = false
            })
        }
        .onAppear {
            if !settings.tourDone { showTour = true }
            discord.attach(session: session, store: store)
            TouchWatcher.install { discord.noteActivity() }
        }
        .onChange(of: phase) { p in
            if p != .active { session.saveAll() }
            discord.sceneChanged(p)
        }
        .onChange(of: tab) { _ in discord.noteActivity(); discord.schedule() }
        .onReceive(session.objectWillChange) { _ in discord.noteActivity(); discord.schedule() }
        .onReceive(store.objectWillChange) { _ in discord.schedule() }
    }
}

// MARK: - Shared helpers

struct ShareSheet: UIViewControllerRepresentable {
    let items: [Any]
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }
    func updateUIViewController(_ vc: UIActivityViewController, context: Context) {}
}

struct ShareItem: Identifiable {
    let id = UUID()
    let url: URL
}

struct Banner: View {
    let text: String
    let isError: Bool
    @EnvironmentObject var settings: AppSettings
    @Environment(\.colorScheme) var scheme

    var body: some View {
        let pal = settings.palette(scheme)
        HStack(alignment: .top, spacing: 8) {
            Image(systemName: isError ? "exclamationmark.triangle.fill" : "checkmark.circle.fill")
                .foregroundColor(isError ? pal.danger : pal.success)
            Text(text).font(.footnote).foregroundColor(pal.text)
            Spacer(minLength: 0)
        }
        .padding(12)
        .background(pal.tile)
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
    }
}

struct LanguageBadge: View {
    let lang: Language
    var body: some View {
        Text(lang.badge)
            .font(.system(size: 10, weight: .bold, design: .rounded))
            .foregroundColor(lang == .javascript ? .black : .white)
            .frame(width: 26, height: 22)
            .background(Color(hex: lang.badgeColor))
            .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
    }
}
