t
# BloomCode

A fast, modern code editor and IDE for **Android, Windows, and iOS**. Write, run, and ship code from any device with syntax highlighting, autocomplete, built-in Git & GitHub tools, BotForge visual bot builder, and Discord Rich Presence.

* **Android (`app/`):** Built with Kotlin & Jetpack Compose (Android 8.0+).
* **Windows (`desktop/`):** Native Windows desktop experience.
* **iOS (`ios/`):** Native SwiftUI app for iPhone and iPad.

**[Website](https://bloomcodeapp.vercel.app)** · **[Join the Discord](https://discord.gg/4VjEtj9Jtj)** · Developer: **guyincrown (isdivreal)**

## Download & Install

### Android
<a href="https://github.com/ImranR98/Obtainium">
  <img src="https://img.shields.io/badge/Get_it_on-Obtainium-000000?style=for-the-badge" alt="Get it on Obtainium" height="40" />
</a>
<a href="https://github.com/guyincrown/BloomCode/releases/latest">
  <img src="https://img.shields.io/badge/Download_APK-GitHub-000000?style=for-the-badge" alt="Download APK on GitHub" height="40" />
</a>

1. Download `BloomCode-<version>.apk` from [Releases](https://github.com/guyincrown/BloomCode/releases/latest) or install via [Obtainium](https://github.com/ImranR98/Obtainium) for automatic updates.
2. Open the APK and allow **"Install unknown apps"** for your browser or file manager when prompted.
3. If Google Play Protect shows an unknown developer notice, tap **More details → Install anyway**. Because BloomCode is distributed outside the Play Store, this warning is normal; future updates install directly over previous versions without losing your projects.

### Windows
1. Download the latest Windows release from [GitHub Releases](https://github.com/guyincrown/BloomCode/releases/latest).
2. Run the installer or executable to launch BloomCode on desktop.

### iOS (Sideloading)
1. Download the latest `.ipa` from [GitHub Releases](https://github.com/guyincrown/BloomCode/releases/latest).
2. Sideload it onto your iPhone or iPad using **AltStore**, **Sideloadly**, or **SideStore**.

## Features

* **Editor:** syntax highlighting, line numbers, tabs, autocomplete (keywords, snippets, words, discord.js names), auto-indent,
  bracket match, auto-close, find/replace (regex), undo/redo, format, font/size/tab/wrap settings.
* **New file picker:** choose the file type from a searchable, icon-based menu (JavaScript, TypeScript, HTML, CSS, Python, Java,
  Kotlin, C, C++, Go, Rust, PHP, Ruby, Dart, Swift, Lua, Shell, SQL, JSON, YAML, XML, Discord bot, package.json, .env,
  .gitignore, Dockerfile and more), with optional starter code and folder creation.
* **Projects:** create/rename/delete, files and folders create/rename/move/delete, ZIP and folder import/export.
* **Terminal:** BloomCode's own terminal. Android `sh` with toybox tools, the open project folder as working directory, `cd` and
  `export` carry over between commands, Ctrl+C, saved command history, output that follows your editor font and size, and a
  built-in `git` (JGit). Node, npm, Python and other runtimes are not part of Android: the terminal says which commands need
  Termux and offers **Run in Termux** (see `docs/RUNTIME.md`).
* **Termux integration:** one-time setup command, guided permissions that continue your command by themselves, a real Termux
  session in a copy of the project, secrets (`.env`, keys) never exported, and changed files brought back on demand.
* **Run code:** JavaScript runs with Node through Termux. HTML opens in a preview.
* **Git:** init, clone, status, diff, stage/unstage, commit, push, pull, fetch, branches, history, GitHub token (JGit).
* **Discord Rich Presence** with central privacy enforcement.
* **Look:** system/dark/light, optional pure-black background, 9 accent colours that colour buttons, switches, chips, caret and selection.

### Languages: what each really does

| Language | Highlighting | Completion | Execution |
|---|---|---|---|
| JavaScript | yes | yes | **runs with Node in Termux** |
| HTML | yes | yes | **preview only** (WebView) |
| CSS, TypeScript, Python, Java, C, C++, Kotlin | yes | yes (keywords/words) | **no runtime** (edit only). TypeScript can be compiled with `npx tsc`. |
| JSON, Markdown | yes | no | none |

Other file types (Go, Rust, PHP, YAML, ...) can be created and edited as plain text. No Python, Java, C/C++ or Kotlin runtime is
shipped, and the UI never claims otherwise.

## Build

### Android

Requirements: JDK 17, Android SDK platform 35 + build-tools, NDK `27.2.12479018`, CMake `3.22.1`.

```bash
DISCORD_APPLICATION_ID=<your app id> ./gradlew assembleRelease
# APK: app/build/outputs/apk/release/BloomCode-release.apk
```

Without signing variables a local release build is signed with your debug key, which is fine for testing but should not be
published. `DISCORD_APPLICATION_ID` can also be set in `gradle.properties`. If it is `0` the app builds and works; Rich Presence
reports "not configured". **Do not reuse another app's ID**: create your own, see `docs/DISCORD_RPC.md`.

### Windows

Needs Node.js and npm, on a Windows PC.

```bash
cd desktop
npm install
npm start      # run the app
npm run dist   # installer in desktop/release/
```

### iOS

Needs macOS with Xcode and [XcodeGen](https://github.com/yonaskolb/XcodeGen).

```bash
cd ios
xcodegen generate
open BloomCode.xcodeproj
```

See `ios/README.md` for the Discord SDK and platform differences.

### Releasing (GitHub Actions)

1. Run `scripts/setup-signing.sh` once in Termux. It creates your key and stores it as repository secrets.
   **Back up `bloomcode.jks` and its password; without them you can never update the app.**
2. Push a tag such as `v1.0.0`. The workflow builds `BloomCode-1.0.0.apk` and publishes it to Releases.

## Security

* Bot tokens live in `.env` inside Termux. The GitHub token is stored AES-256-GCM encrypted with an Android Keystore key.
* Output is redacted (registered secrets, Discord token shapes, GitHub token shapes, `KEY=value` secrets) before it reaches
  the terminal, bot console or Rich Presence. Rich Presence never shows command text, env values or sensitive file names.
* Shared-storage access is only used so Termux can read your project files. `.env` files (all variants), private keys, keystores and
  credential files are never copied to shared storage or into Termux, and are never imported back.

## Known limitations

* Files over 2 MB and binary files are not opened in the editor; highlighting is skipped above 200k characters.
* No code folding. No debugger. No LSP.

## License

BloomCode is proprietary, closed-source software. **Copyright (c) 2026 guyincrown. All Rights Reserved.**

You may download and use the application, but copying, forking, modifying, reverse engineering, or redistributing the source code or installer files is strictly prohibited. See [LICENSE](LICENSE) for the full End User License Agreement. Third-party open-source components are listed in `THIRD_PARTY_LICENSES.md`.

## Docs

`docs/DISCORD_RPC.md` · `docs/RUNTIME.md` · `docs/TESTING.md` · `THIRD_PARTY_LICENSES.md`

## BotForge (portal)

BotForge, the visual Discord bot builder, lives inside BloomCode as a portal: open it with the bot icon on the Projects tab. It has its own look
and the bot-specific tools (slash/prefix commands and events as step lists, the embed / Components v2 Studio with a live Discord preview, and
project settings). It has **no code editor of its own**: "Edit files" opens the same project in BloomCode's editor, and every BotForge
project is also a normal project in the Projects list, so Git, the terminal and the Hub work on it. Files edited in the editor are read back
into BotForge's features when you return to the portal.

Discord keeps showing **BloomCode**; while you are in the portal the state line says "Inside BotForge" and the small image is the BotForge logo.

## Hub

The **Hub** tab groups GitHub and bot-hosting tools. Phase 1 (GitHub) status:

- **Account**: GitHub Device Flow sign-in (public client id `Ov23liF0Kecm13zvvZ9l`, scopes `repo workflow read:user`) or a personal access token, stored in the Keystore-encrypted `SecretStore`. No client secret anywhere.
- **Repos**: browse and edit without cloning (drafts in app storage), single-file commits (Contents API) and multi-file commits (Git Data API, with a stale-file check), new branch + PR, new/rename/delete.
- **Secret guard** (Hub settings, default on) for local and GitHub commits; only masked values are shown.
- **Actions**: runs, jobs, logs (zip redirect fetched without the token), search and errors-only filter, re-run failed, cancel, pull to refresh, 10 s refresh while a run is active.
- **Pages**: enable, status, latest build, custom domain with DNS records, HTTPS enforcement.
- **Releases**, **Actions secrets** (libsodium sealed box; values are never shown), **code search** across your repos, **TODO to issue** (caret on a TODO line of a GitHub file).
- **Notifications** (channels GitHub Actions, Bot status, Git & Pages, Background presence): after a push, background check of starred repos every 15 min (WorkManager), offline commit queue flushed when a network is back. Real-time push would need a server.

New dependencies: `androidx.work:work-runtime-ktx`, `com.goterl:lazysodium-android`, `net.java.dev.jna:jna`. Google sign-in client ids are configured in `app/build.gradle.kts` (`GOOGLE_WEB_CLIENT_ID`). Google sign-in works only in release builds (the Android OAuth client is bound to the release key SHA-1).

Not yet built: hunk staging, conflict resolver and diff review (Phase 3). BloomCode does not host bots itself: push your project from Hub > Server and run it on a hosting service (see `docs/BOTFORGE_LIVE.md`).

## Profiles, Google sign-in and backups

- **Profiles** (Hub > Profile, or Settings > Profile): several local profiles, each with its own settings (theme, accent, editor, Rich Presence privacy, notification toggles), GitHub login, watched repos, display name, emoji/colour avatar, bio, Discord link, default branch. The first profile keeps the old storage files, so nothing is lost on update. Export/import a profile as JSON (no secrets).
- **No account needed.** Everything is stored locally. Sign in with Google is optional.
- **Google sign-in / Drive backup**: Credential Manager + `drive.appdata` scope, stored in the Drive app-data folder (private to BloomCode). Automatic backup runs through WorkManager (debounced, after you leave the app). Works only in the *release* build (its SHA-1 is registered); debug builds fail with error 10. While the Google app is in Testing mode only listed test users can sign in. Client ids: `GITHUB_CLIENT_ID`, `GOOGLE_WEB_CLIENT_ID` (gradle.properties / env). No client secret is used.
- **Backup file**: one zip via the system file picker (choose Drive, Downloads, ...). Contains profiles, settings, hub preferences, offline queue, projects (no node_modules, .env, key files). Secrets only with a passphrase (AES-256-GCM, PBKDF2 200k rounds). Google backups never contain secrets.
- **Rich Presence**: idle image is `act_idle.png` from BloomCodeassets. You go Idle after 1 minute without typing or touching the screen (reading and scrolling count as activity). Each Hub page (GitHub account, Repos, Actions, Pages, Releases, Secrets, Search, Bot, Server, Settings) has its own activity line with the GitHub repo it works on; private repo names are never shown. "Stay Idle in other apps" (default on) keeps presence via a small foreground service (permissions FOREGROUND_SERVICE, FOREGROUND_SERVICE_SPECIAL_USE).

## iOS

An iOS version (SwiftUI) is in ios/. GitHub Actions builds an unsigned IPA that you can sideload with AltStore or Sideloadly.

Feature and platform differences are listed in `ios/README.md` and `docs/IOS_PARITY.md`.
