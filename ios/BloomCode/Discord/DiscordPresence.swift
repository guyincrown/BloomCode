import SwiftUI
import UIKit

/// Discord Rich Presence for iOS.
///
/// Android talks to the Discord app installed on the phone. iOS apps cannot do that, so the user signs in with
/// Discord (OAuth, PKCE, scope `sdk.social_layer_presence`) and the Discord Social SDK sets presence for the
/// signed-in account. Presence is only shown while BloomCode is open: iOS suspends apps in the background.
@MainActor
final class DiscordPresence: ObservableObject {
    static let applicationID: UInt64 = 1581243410042454161

    enum Phase: Equatable {
        case signedOut
        case signingIn
        case connecting
        case ready
        case failed(String)
    }

    @Published private(set) var phase: Phase = .signedOut
    @Published private(set) var userName: String?
    @Published private(set) var lastSent: String = ""

    @Published var enabled: Bool { didSet { UserDefaults.standard.set(enabled, forKey: "rpcEnabled"); enabledChanged() } }
    @Published var showProject: Bool { didSet { UserDefaults.standard.set(showProject, forKey: "rpcShowProject"); schedule(force: true) } }
    @Published var showFile: Bool { didSet { UserDefaults.standard.set(showFile, forKey: "rpcShowFile"); schedule(force: true) } }

    private let bridge = DiscordBridge.shared
    private weak var session: EditorSession?
    private weak var store: ProjectStore?

    private var started = false
    private var pump: Timer?
    private var debounce: Timer?
    private var idleTimer: Timer?
    private var backgroundTimer: Timer?
    private var bgTask: UIBackgroundTaskIdentifier = .invalid

    private let sessionStart = Date()
    private var lastActivity = Date()
    private var lastSendAt = Date.distantPast
    private var lastKey = ""
    private var isActiveScene = true

    private let idleAfter: TimeInterval = 60
    private let minGap: TimeInterval = 4
    private let editDebounce: TimeInterval = 2.5

    init() {
        let d = UserDefaults.standard
        enabled = d.object(forKey: "rpcEnabled") as? Bool ?? true
        showProject = d.object(forKey: "rpcShowProject") as? Bool ?? true
        showFile = d.object(forKey: "rpcShowFile") as? Bool ?? true
    }

    var signedIn: Bool { SecretStore.get("discord.refresh") != nil }

    func attach(session: EditorSession, store: ProjectStore) {
        self.session = session
        self.store = store
        if !started { start() }
    }

    // MARK: - Lifecycle

    private func start() {
        started = true
        guard bridge.setup(withApplicationId: Self.applicationID) else {
            phase = .failed("Discord SDK could not start")
            return
        }
        bridge.statusHandler = { [weak self] status, error in
            Task { @MainActor in self?.statusChanged(Int(status), error) }
        }
        pump = Timer.scheduledTimer(withTimeInterval: 0.1, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.bridge.runCallbacks() }
        }
        idleTimer = Timer.scheduledTimer(withTimeInterval: 5, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.idleTick() }
        }
        if signedIn && enabled { restore() }
    }

    func sceneChanged(_ p: ScenePhase) {
        switch p {
        case .active:
            isActiveScene = true
            backgroundTimer?.invalidate()
            endBackgroundTask()
            noteActivity()
            guard started, signedIn, enabled else { return }
            if bridge.status != 3 && phase != .connecting && phase != .signingIn { restore() } else { schedule(force: true) }
        case .background:
            isActiveScene = false
            guard started else { return }
            // Keep presence for a short while (quick app switches), then clear it before iOS suspends us.
            bgTask = UIApplication.shared.beginBackgroundTask(withName: "bloom-rpc") { [weak self] in
                Task { @MainActor in self?.dropPresence() }
            }
            backgroundTimer?.invalidate()
            backgroundTimer = Timer.scheduledTimer(withTimeInterval: 20, repeats: false) { [weak self] _ in
                Task { @MainActor in self?.dropPresence() }
            }
        default:
            break
        }
    }

    private func dropPresence() {
        backgroundTimer?.invalidate()
        bridge.clearPresence()
        bridge.disconnect()
        lastKey = ""
        endBackgroundTask()
    }

    private func endBackgroundTask() {
        if bgTask != .invalid { UIApplication.shared.endBackgroundTask(bgTask); bgTask = .invalid }
    }

    private func enabledChanged() {
        guard started else { return }
        if enabled {
            if signedIn { restore() }
        } else {
            debounce?.invalidate()
            dropPresence()
            if signedIn { phase = .signedOut }
        }
    }

    // MARK: - Sign in

    func signIn() {
        if !started { start() }
        guard phase != .signingIn else { return }
        phase = .signingIn
        bridge.signIn { [weak self] access, refresh, _, error in
            Task { @MainActor in
                guard let self else { return }
                guard let access, let refresh else {
                    self.phase = .failed(error ?? "Sign-in was cancelled")
                    return
                }
                SecretStore.set("discord.access", access)
                SecretStore.set("discord.refresh", refresh)
                self.enabled = true
                self.connect(access)
            }
        }
    }

    func signOut() {
        debounce?.invalidate()
        dropPresence()
        SecretStore.set("discord.access", nil)
        SecretStore.set("discord.refresh", nil)
        userName = nil
        lastSent = ""
        phase = .signedOut
    }

    private func restore() {
        guard let refresh = SecretStore.get("discord.refresh") else { phase = .signedOut; return }
        phase = .connecting
        bridge.refresh(withToken: refresh) { [weak self] access, newRefresh, _, error in
            Task { @MainActor in
                guard let self else { return }
                guard let access else {
                    // A refresh token Discord rejects will never work again; a network error might.
                    let text = error ?? "Could not reach Discord"
                    if text.lowercased().contains("invalid") || text.lowercased().contains("401") {
                        SecretStore.set("discord.access", nil)
                        SecretStore.set("discord.refresh", nil)
                        self.phase = .failed("Discord session expired. Sign in again.")
                    } else {
                        self.phase = .failed(text)
                    }
                    return
                }
                SecretStore.set("discord.access", access)
                if let newRefresh { SecretStore.set("discord.refresh", newRefresh) }
                self.connect(access)
            }
        }
    }

    private func connect(_ access: String) {
        phase = .connecting
        bridge.fetchUser(withToken: access) { [weak self] name, _ in
            Task { @MainActor in if let name { self?.userName = name } }
        }
        bridge.connect(withToken: access) { [weak self] error in
            Task { @MainActor in
                if let error { self?.phase = .failed(error) }
            }
        }
    }

    private func statusChanged(_ status: Int, _ error: String?) {
        switch status {
        case 3:
            phase = .ready
            lastKey = ""
            schedule(force: true)
        case 0:
            if let error, phase == .ready || phase == .connecting { phase = .failed(error) }
        default:
            break
        }
    }

    // MARK: - Presence

    /// Called for any sign the user is working: typing, opening files, switching tabs, touching the screen.
    func noteActivity() {
        let wasIdle = isIdle
        lastActivity = Date()
        if wasIdle { schedule(force: true) }
    }

    private var isIdle: Bool { Date().timeIntervalSince(lastActivity) > idleAfter }

    private func idleTick() {
        guard phase == .ready else { return }
        if isIdle && !lastKey.hasPrefix("idle|") { schedule(force: true) }
    }

    /// Debounced, deduplicated and rate limited, like the Android engine.
    func schedule(force: Bool = false) {
        guard started, enabled, phase == .ready else { return }
        debounce?.invalidate()
        let wait = force ? 0.3 : editDebounce
        debounce = Timer.scheduledTimer(withTimeInterval: wait, repeats: false) { [weak self] _ in
            Task { @MainActor in self?.send() }
        }
    }

    private struct Payload {
        var key: String
        var details: String
        var state: String
        var smallImage: String
        var smallText: String
    }

    private func compose() -> Payload {
        let project = showProject ? store?.current?.name : nil
        if isIdle {
            let state = project.map { "Project: \($0)" } ?? "Taking a break"
            return Payload(key: "idle|\(state)", details: "Idle", state: state, smallImage: "idle_rpc", smallText: "Idle")
        }
        let state = project.map { "Project: \($0)" } ?? "In the editor"
        guard let file = session?.active else {
            return Payload(key: "browse|\(state)", details: "Browsing projects", state: state, smallImage: "", smallText: "")
        }
        let lang = Language.fromFileName(file.name)
        let details = showFile ? "Editing \(file.name)" : "Writing code"
        let small = lang.rpcKey.map { "lang_\($0)" } ?? ""
        return Payload(key: "edit|\(details)|\(state)|\(small)", details: details, state: state,
                       smallImage: small, smallText: small.isEmpty ? "" : lang.label)
    }

    private func send() {
        guard enabled, phase == .ready else { return }
        let p = compose()
        if p.key == lastKey { return }
        let gap = Date().timeIntervalSince(lastSendAt)
        if gap < minGap {
            debounce?.invalidate()
            debounce = Timer.scheduledTimer(withTimeInterval: minGap - gap, repeats: false) { [weak self] _ in
                Task { @MainActor in self?.send() }
            }
            return
        }
        lastKey = p.key
        lastSendAt = Date()
        bridge.update(withDetails: p.details, state: p.state, largeImage: "bloomcode_logo", largeText: "BloomCode",
                      smallImage: p.smallImage, smallText: p.smallText,
                      startMillis: Int64(sessionStart.timeIntervalSince1970 * 1000)) { [weak self] error in
            Task { @MainActor in
                guard let self else { return }
                if let error {
                    self.lastKey = ""
                    self.lastSent = "Failed: \(error)"
                } else {
                    self.lastSent = p.details + " · " + p.state
                }
            }
        }
    }
}

// MARK: - Touch watcher (reading and scrolling count as activity, like on Android)

private final class TouchRecognizer: UIGestureRecognizer {
    var onTouch: (() -> Void)?
    private var lastAt = Date.distantPast

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
        let now = Date()
        if now.timeIntervalSince(lastAt) > 5 { lastAt = now; onTouch?() }
        state = .failed
    }
}

enum TouchWatcher {
    @MainActor
    static func install(_ onTouch: @escaping () -> Void, attempt: Int = 0) {
        let window = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }.flatMap { $0.windows }.first { $0.isKeyWindow }
        guard let window else {
            if attempt < 10 {
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { Task { @MainActor in install(onTouch, attempt: attempt + 1) } }
            }
            return
        }
        if window.gestureRecognizers?.contains(where: { $0 is TouchRecognizer }) == true { return }
        let r = TouchRecognizer()
        r.onTouch = onTouch
        r.cancelsTouchesInView = false
        r.delaysTouchesBegan = false
        r.delaysTouchesEnded = false
        window.addGestureRecognizer(r)
    }
}

// MARK: - Asset keys (same keys as Android, see docs/DISCORD_RPC.md)

extension Language {
    /// Key of the small image in the Developer Portal; nil = no dedicated image.
    var rpcKey: String? {
        switch self {
        case .html: return "html"
        case .javascript: return "javascript"
        case .typescript: return "typescript"
        case .python: return "python"
        case .java: return "java"
        case .c: return "c"
        case .cpp: return "cpp"
        case .kotlin: return "kotlin"
        default: return nil
        }
    }
}
