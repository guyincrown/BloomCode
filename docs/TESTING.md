# Testing status
**Compiled and unit-checked (Kotlin 2.0.21, JVM, ~100 checks, all passed):** Redactor; Highlighter (js, py, html with embedded script/style, css, c, kt; unterminated strings/comments; 165k chars in ~60 ms); EditorEngine (auto-indent, pairs, smart backspace, bracket match, indent/comment toggle); UndoStack; FindEngine (regex, case, replace-all); CodeFormatter; Completion; presence model, PresenceComposer privacy rules, RpcEngine (debounce, rate limit, dedupe, retry, background grace, disable); ProjectFiles (create/rename/move/delete, path-escape refusal, UTF-8/binary handling).

**Written but NOT compiled and NOT run:** everything using Android, Compose, DataStore, Keystore, JGit, WebView, JNI/C++ (Discord and Node bridges), all screens, the foreground service, the Node host processes.

**Not testable here:** APK build, device behaviour, Discord client integration, libnode/npm, real GitHub operations.

First thing to do on your machine: build, fix any compile errors, then walk through: create Discord bot project → Install discord.js → Configure token → Run → Stop; create a JS project → run in Terminal; HTML preview; Git init/commit/push; Rich Presence with your app ID.

**Added after that run, also NOT compiled and NOT run:** the built-in terminal (`terminal/TerminalController.kt`, `TerminalScreen.kt`), accent colours applied across components, the black-background option, language badges, the redesigned Rich Presence page, and the Git/Projects screen changes. Check on a device: run `ls`, `cd`, `export A=1` then `echo $A`, `git init`/`status`/`commit`, Ctrl+C on `sleep 30`; switch accent and theme; open Settings > Languages and Rich Presence.

**Changed in the Termux / terminal / customization repair, NOT compiled and NOT run (no Kotlin compiler, Android SDK or network was available):**
`TermuxBridge.kt` (single copy of all Termux constants, sensitive-file filter, export, import, script builder), `TermuxRunner.kt`
(guided permission flow, auto-continue, sync back), `TermuxScreen.kt`, `TerminalScreen.kt`, `TerminalController.kt` (saved history,
`needsTermux`, exit 126/127 messages, scroll tick), `Settings.kt` (settings writes on an app-lifetime scope), `SettingsScreen.kt`
(font import under a unique file name, live editor preview, detailed subtitles), `IdeViewModel.kt` (`reloadFromDisk`), `Templates.kt`.
Only a static check was done (balanced brackets, no duplicate top-level declarations, no duplicate imports).
The reported build error (duplicate `TERMUX` / `hasStorage` in `TermuxScreen.kt` and `TermuxBridge.kt`) is removed at its source.
On a device, check: Run in Termux (permission steps, session opens in ~/bloomcode/<id>), `.env` absent from Internal storage/BloomCode,
Bring back changes, accent/theme/font/size changes, restart persistence, terminal `ls`, `cd`, history after restart.
