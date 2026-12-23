import SwiftUI

@main
struct BloomCodeApp: App {
    @StateObject private var settings = AppSettings()
    @StateObject private var store = ProjectStore()
    @StateObject private var account = Account()
    @StateObject private var session = EditorSession()
    @StateObject private var discord = DiscordPresence()

    init() { BloomFont.register() }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(settings)
                .environmentObject(store)
                .environmentObject(account)
                .environmentObject(session)
                .environmentObject(discord)
        }
    }
}
