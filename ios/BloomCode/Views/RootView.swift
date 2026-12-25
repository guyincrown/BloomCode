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
    @State private var greet = false
    @State private var visited: Set<Int> = []

    /// A screen is built the first time it is opened and then kept, so it does not lose its state.
    @ViewBuilder private func page<Content: View>(_ index: Int, @ViewBuilder content: () -> Content) -> some View {
        if index == tab || visited.contains(index) {
            content()
                .modifier(DockSpace(tab: $tab))
                .environment(\.tabActive, index == tab)
                .opacity(index == tab ? 1 : 0)
                .allowsHitTesting(index == tab)
                .accessibilityHidden(index != tab)
                .zIndex(index == tab ? 1 : 0)
        }
    }

    var body: some View {
        // Not a TabView: with six tabs iOS moves the last ones into a "More" list with a back button.
        ZStack {
            page(0) { ProjectsView(openCode: { tab = 1 }, openHub: { tab = 4 }) }
            page(1) { CodeView(goProjects: { tab = 0 }) }
            page(2) { TerminalView() }
            page(3) { GitView(goHub: { tab = 4 }, goProjects: { tab = 0 }) }
            page(4) { HubView(openProjects: { tab = 0 }) }
            page(5) { SettingsView(replayTour: { showTour = true }) }
            if greet { ChristmasWelcomeView(onClose: { greet = false }).zIndex(10) }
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
            visited.insert(tab)
            // A finished tour means BloomCode was used before, so this launch is an update.
            if !settings.tourDone { showTour = true } else if settings.christmas && ChristmasWelcomeView.claim() { greet = true }
            discord.attach(session: session, store: store)
            TouchWatcher.install { discord.noteActivity() }
        }
        .onChange(of: phase) { p in
            if p != .active { session.saveAll() }
            discord.sceneChanged(p)
        }
        .onChange(of: tab) { new in
            visited.insert(new)
            UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
            discord.noteActivity(); discord.schedule()
        }
        .onReceive(session.objectWillChange) { _ in discord.noteActivity(); discord.schedule() }
        .onReceive(store.objectWillChange) { _ in discord.schedule() }
    }
}

// MARK: - Shared helpers

private struct TabActiveKey: EnvironmentKey { static let defaultValue = true }

extension EnvironmentValues {
    var tabActive: Bool {
        get { self[TabActiveKey.self] }
        set { self[TabActiveKey.self] = newValue }
    }
}

/// Filled button whose text stays readable on every accent colour, including the white one.
struct AccentButtonStyle: ButtonStyle {
    @EnvironmentObject var settings: AppSettings
    @Environment(\.colorScheme) var scheme
    @Environment(\.isEnabled) var enabled

    func makeBody(configuration: Configuration) -> some View {
        let s = settings.effective(scheme)
        configuration.label
            .foregroundColor(s == .dark ? .black : .white)
            .padding(.horizontal, 16)
            .padding(.vertical, 9)
            .background(settings.accent(s))
            .clipShape(Capsule())
            .opacity(!enabled ? 0.4 : configuration.isPressed ? 0.7 : 1)
    }
}

/// Hides the system tab bar and puts the string dock under the screen.
struct DockSpace: ViewModifier {
    @Binding var tab: Int
    private let items = [("Projects", "folder"), ("Code", "chevron.left.forwardslash.chevron.right"), ("Terminal", "terminal"),
                         ("Git", "rectangle.3.group"), ("Hub", "point.3.connected.trianglepath.dotted"), ("Settings", "gearshape")]
    func body(content: Content) -> some View {
        content
            .safeAreaInset(edge: .bottom, spacing: 0) { StringDock(tab: $tab, items: items) }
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
