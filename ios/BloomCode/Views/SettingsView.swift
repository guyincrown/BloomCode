import SwiftUI

@MainActor
struct SettingsView: View {
    @EnvironmentObject var settings: AppSettings
    @EnvironmentObject var account: Account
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
                    Toggle("Black background", isOn: $settings.blackBackground)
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
                    Toggle("Wrap long lines", isOn: $settings.wrap)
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
            .navigationTitle("Settings")
        }
    }
}
