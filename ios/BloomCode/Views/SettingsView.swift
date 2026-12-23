import SwiftUI

@MainActor
struct SettingsView: View {
    @EnvironmentObject var settings: AppSettings
    @EnvironmentObject var account: Account
    @EnvironmentObject var discord: DiscordPresence
    @Environment(\.colorScheme) var scheme
    @Environment(\.openURL) var openURL
    var replayTour: () -> Void

    var body: some View {
        let pal = settings.palette(scheme)
        NavigationStack {
            Form {
                Section("Appearance") {
                    Picker("Theme", selection: $settings.themeMode) {
                        Text("System").tag(0)
                        Text("Dark").tag(1)
                        Text("Light").tag(2)
                    }
                    .pickerStyle(.segmented)
                    Toggle("Black background", isOn: $settings.blackBackground).tint(.green)
                    VStack(alignment: .leading, spacing: 10) {
                        Text("Accent colour")
                        LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 9), spacing: 10) {
                            ForEach(0..<bloomAccents.count, id: \.self) { i in
                                let a = bloomAccents[i]
                                Circle()
                                    .fill(Color(hex: scheme == .dark ? a.dark : a.light))
                                    .frame(width: 26, height: 26)
                                    .overlay(Circle().stroke(Color.primary, lineWidth: settings.accentIndex == i ? 2.5 : 0).padding(-3))
                                    .onTapGesture { settings.accentIndex = i }
                            }
                        }
                    }
                    .padding(.vertical, 4)
                }

                Section("Editor") {
                    Stepper("Font size: \(Int(settings.fontSize))", value: $settings.fontSize, in: 10...24, step: 1)
                    Picker("Tab size", selection: $settings.tabSize) {
                        Text("2").tag(2)
                        Text("4").tag(4)
                        Text("8").tag(8)
                    }
                    .pickerStyle(.segmented)
                    Toggle("Wrap long lines", isOn: $settings.wrap).tint(.green)
                }

                Section("GitHub") {
                    if account.signedIn {
                        HStack {
                            Text("Signed in as")
                            Spacer()
                            Text(account.login ?? "GitHub").foregroundColor(pal.muted)
                        }
                        Button("Sign out", role: .destructive) { account.signOut() }
                    } else {
                        Text("Sign in from the Hub tab.").foregroundColor(pal.muted)
                    }
                    TextField("Commit name", text: $settings.ghName)
                        .autocorrectionDisabled(true)
                    TextField("Commit email", text: $settings.ghEmail)
                        .textInputAutocapitalization(.never)
                        .keyboardType(.emailAddress)
                        .autocorrectionDisabled(true)
                }

                Section {
                    switch discord.phase {
                    case .signedOut:
                        Text("Sign in with Discord so BloomCode can show what you are working on on your profile.")
                            .font(.footnote).foregroundColor(pal.muted)
                        Button("Sign in with Discord") { discord.signIn() }
                    case .signingIn:
                        HStack { ProgressView(); Text("Waiting for Discord…").foregroundColor(pal.muted) }
                    case .connecting:
                        HStack { ProgressView(); Text("Connecting…").foregroundColor(pal.muted) }
                    case .ready:
                        HStack {
                            Text("Connected as")
                            Spacer()
                            Text(discord.userName ?? "Discord").foregroundColor(pal.muted)
                        }
                    case .failed(let message):
                        Text(message).font(.footnote).foregroundColor(pal.danger)
                        if discord.signedIn {
                            Button("Reconnect") { discord.enabled = false; discord.enabled = true }
                        } else {
                            Button("Sign in with Discord") { discord.signIn() }
                        }
                    }
                    if discord.signedIn || discord.phase == .ready {
                        Toggle("Show Rich Presence", isOn: $discord.enabled).tint(.green)
                        Toggle("Show project name", isOn: $discord.showProject).tint(.green)
                        Toggle("Show file name", isOn: $discord.showFile).tint(.green)
                        if !discord.lastSent.isEmpty {
                            Text("Showing: \(discord.lastSent)").font(.footnote).foregroundColor(pal.muted)
                        }
                        Button("Sign out of Discord", role: .destructive) { discord.signOut() }
                    }
                } header: {
                    Text("Discord Rich Presence")
                } footer: {
                    Text("Shown only while BloomCode is open. iOS pauses apps in the background, so presence clears a few seconds after you leave. Command text, .env values and secrets are never shown.")
                }

                Section("About") {
                    Button("Replay app tour", action: replayTour)
                    HStack {
                        Text("Version")
                        Spacer()
                        Text(Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0")
                            .foregroundColor(pal.muted)
                    }
                    Text("Projects are stored in the BloomCode folder of the Files app, under On My iPhone.")
                        .font(.footnote).foregroundColor(pal.muted)
                }
            }
            .scrollContentBackground(.hidden)
            .background(pal.bg)
            .safeAreaInset(edge: .top, spacing: 0) {
                BloomHeader(title: "Settings")
            }
            .toolbar(.hidden, for: .navigationBar)
        }
    }
}
