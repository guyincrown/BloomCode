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
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    heading("Appearance", pal)
                    card(pal) {
                        label("Theme", pal)
                        pills([(0, "System"), (1, "Dark"), (2, "Light")], $settings.themeMode, pal)
                        label("Accent · \(bloomAccents[settings.accentIndex].id)", pal)
                        accentRow(pal)
                        toggleRow("moon.fill", "Black background", "Pure black canvas in the dark theme; off gives a dark grey one", $settings.blackBackground, pal)
                        toggleRow("snowflake", "Christmas theme", "The Christmas greeting, 1 December to 6 January", $settings.christmas, pal)
                    }

                    heading("Editor", pal)
                    card(pal) {
                        Stepper(value: $settings.fontSize, in: 10...24, step: 1) {
                            Text("Font size · \(Int(settings.fontSize))").bloom(17.6).foregroundColor(pal.text)
                        }
                        label("Tab size", pal)
                        pills([(2, "2"), (4, "4"), (8, "8")], $settings.tabSize, pal)
                        toggleRow("text.alignleft", "Word wrap", "Wrap long lines", $settings.wrap, pal)
                    }

                    heading("GitHub", pal)
                    card(pal) {
                        if account.signedIn {
                            info("Signed in as", account.login ?? "GitHub", pal)
                            Button("Sign out", role: .destructive) { account.signOut() }
                        } else {
                            note("Sign in from the Hub tab.", pal)
                        }
                        field("Commit name", $settings.ghName, pal)
                        field("Commit email", $settings.ghEmail, pal)
                            .textInputAutocapitalization(.never)
                            .keyboardType(.emailAddress)
                    }

                    heading("Discord Rich Presence", pal)
                    card(pal) { discordRows(pal) }
                    note("Shown only while BloomCode is open. iOS pauses apps in the background, so presence clears a few seconds after you leave. Command text, .env values and secrets are never shown.", pal)
                        .padding(.horizontal, 8)

                    heading("About", pal)
                    card(pal) {
                        Button(action: replayTour) { Text("App tour").bloom(17.6).foregroundColor(pal.text).frame(maxWidth: .infinity, alignment: .leading) }
                        info("Version", Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0", pal)
                        note("Projects are stored in the BloomCode folder of the Files app, under On My iPhone.", pal)
                    }
                }
                .padding(16)
            }
            .scrollDismissesKeyboard(.interactively)
            .background(pal.bg)
            .safeAreaInset(edge: .top, spacing: 0) {
                BloomHeader(title: "Settings")
            }
            .toolbar(.hidden, for: .navigationBar)
        }
    }

    @ViewBuilder private func discordRows(_ pal: Palette) -> some View {
        switch discord.phase {
        case .signedOut:
            note("Sign in with Discord so BloomCode can show what you are working on on your profile.", pal)
            Button("Sign in with Discord") { discord.signIn() }.buttonStyle(AccentButtonStyle())
        case .signingIn:
            HStack { ProgressView(); note("Waiting for Discord…", pal) }
        case .connecting:
            HStack { ProgressView(); note("Connecting…", pal) }
        case .ready:
            info("Connected as", discord.userName ?? "Discord", pal)
        case .failed(let message):
            Text(message).bloom(13.2).foregroundColor(pal.danger)
            if discord.signedIn {
                Button("Reconnect") { discord.enabled = false; discord.enabled = true }
            } else {
                Button("Sign in with Discord") { discord.signIn() }
            }
        }
        if discord.signedIn || discord.phase == .ready {
            toggleRow("dot.radiowaves.left.and.right", "Show on Discord", "Rich Presence", $discord.enabled, pal)
            toggleRow("folder.fill", "Project name", "Show it in your presence", $discord.showProject, pal)
            toggleRow("doc.fill", "File name", "Show it in your presence", $discord.showFile, pal)
            if !discord.lastSent.isEmpty { note("Showing: \(discord.lastSent)", pal) }
            Button("Sign out of Discord", role: .destructive) { discord.signOut() }
        }
    }

    // MARK: Android-style building blocks

    private func heading(_ t: String, _ pal: Palette) -> some View {
        Text(t).bloom(24.2).foregroundColor(pal.text).padding(.horizontal, 8).padding(.top, 14)
    }

    private func card<C: View>(_ pal: Palette, @ViewBuilder content: () -> C) -> some View {
        VStack(alignment: .leading, spacing: 14) { content() }
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(pal.tile))
            .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).stroke(pal.divider, lineWidth: 1))
    }

    private func label(_ t: String, _ pal: Palette) -> some View {
        Text(t).bloom(17.6).foregroundColor(pal.muted)
    }

    private func note(_ t: String, _ pal: Palette) -> some View {
        Text(t).bloom(15.4).foregroundColor(pal.muted).fixedSize(horizontal: false, vertical: true)
    }

    private func info(_ title: String, _ value: String, _ pal: Palette) -> some View {
        HStack {
            Text(title).bloom(17.6).foregroundColor(pal.text)
            Spacer()
            Text(value).bloom(15.4).foregroundColor(pal.muted)
        }
    }

    private func field(_ placeholder: String, _ text: Binding<String>, _ pal: Palette) -> some View {
        TextField(placeholder, text: text)
            .autocorrectionDisabled(true)
            .padding(.horizontal, 16).padding(.vertical, 12)
            .background(Capsule().stroke(pal.divider, lineWidth: 1))
    }

    private func pills(_ options: [(Int, String)], _ selection: Binding<Int>, _ pal: Palette) -> some View {
        HStack(spacing: 8) {
            ForEach(options, id: \.0) { value, title in
                let on = selection.wrappedValue == value
                Button { selection.wrappedValue = value } label: {
                    Text(title).bloom(17.6)
                        .foregroundColor(on ? (scheme == .dark ? .black : .white) : pal.text)
                        .padding(.horizontal, 18).padding(.vertical, 10)
                        .background(Capsule().fill(on ? settings.accent(scheme) : Color.clear))
                        .overlay(Capsule().stroke(on ? Color.clear : pal.divider, lineWidth: 1))
                }
                .buttonStyle(BounceStyle())
                .accessibilityAddTraits(on ? .isSelected : [])
            }
        }
    }

    private func accentRow(_ pal: Palette) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 10) {
                ForEach(0..<bloomAccents.count, id: \.self) { i in
                    let a = bloomAccents[i]
                    let on = settings.accentIndex == i
                    Button { settings.accentIndex = i } label: {
                        Circle()
                            .fill(Color(hex: scheme == .dark ? a.dark : a.light))
                            .frame(width: 40, height: 40)
                            .overlay(Image(systemName: "checkmark").font(.system(size: 17, weight: .semibold))
                                .foregroundColor(scheme == .dark ? .black : .white).opacity(on ? 1 : 0))
                            .overlay(Circle().stroke(pal.text, lineWidth: on ? 2 : 0))
                            .padding(1)
                    }
                    .buttonStyle(BounceStyle())
                    .accessibilityLabel(a.id)
                    .accessibilityAddTraits(on ? .isSelected : [])
                }
            }
        }
    }

    private func toggleRow(_ icon: String, _ title: String, _ subtitle: String, _ on: Binding<Bool>, _ pal: Palette) -> some View {
        Toggle(isOn: on) {
            HStack(spacing: 14) {
                Image(systemName: icon).foregroundColor(pal.text)
                    .frame(width: 44, height: 44)
                    .background(Circle().fill(pal.dark ? Color.white.opacity(0.06) : Color.black.opacity(0.05)))
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).bloom(17.6).foregroundColor(pal.text)
                    note(subtitle, pal)
                }
            }
        }
        .toggleStyle(BloomToggle(on: settings.accent(scheme), knobOn: scheme == .dark ? .black : .white, off: pal.divider))
    }
}
