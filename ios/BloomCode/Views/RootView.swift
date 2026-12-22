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
                .tag(0).modifier(DockSpace(tab: $tab))
            CodeView(goProjects: { tab = 0 })
                .tag(1).modifier(DockSpace(tab: $tab))
            TerminalView()
                .tag(2).modifier(DockSpace(tab: $tab))
            GitView(goHub: { tab = 4 })
                .tag(3).modifier(DockSpace(tab: $tab))
            HubView(openProjects: { tab = 0 })
                .tag(4).modifier(DockSpace(tab: $tab))
            SettingsView(replayTour: { showTour = true })
                .tag(5).modifier(DockSpace(tab: $tab))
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

/// Hides the system tab bar and puts the string dock under the screen.
struct DockSpace: ViewModifier {
    @Binding var tab: Int
    private let items = [("Projects", "square.grid.2x2"), ("Code", "chevron.left.forwardslash.chevron.right"), ("Terminal", "terminal"),
                         ("Git", "arrow.triangle.branch"), ("Hub", "cloud"), ("Settings", "gearshape")]
    func body(content: Content) -> some View {
        content
            .safeAreaInset(edge: .bottom, spacing: 0) { StringDock(tab: $tab, items: items) }
            .toolbar(.hidden, for: .tabBar)
    }
}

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
