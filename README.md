# BloomCode

A mobile IDE for Android: code editor, project manager, Termux integration for Node.js, npm and Discord.js bots, Git/GitHub and Discord Rich Presence.
Package `com.bloomcode.ide` · Kotlin + Jetpack Compose · minSdk 26 · targetSdk 35.

> **Honest status (read this first).** This code base was written in an environment with no Android SDK and no network, so
> **it has not been compiled into an APK and has never run on a device.** Expect to fix some compile errors on the first
> build. What *was* verified: the pure-Kotlin logic (highlighter, editor engine, find/replace, undo, formatter, completion,
> redaction, Rich Presence state/privacy/engine, project file operations) compiled with Kotlin 2.0.21 and passed about
> 100 automated checks. Everything that touches Android, Compose, JGit, JNI/C++ is **uncompiled and untested**.
> See `docs/TESTING.md` for the exact list.

## What is implemented (in source)

| Area | Status |
|---|---|
| Folio-style UI: Inter font, floating spring nav bar, press-bounce, reveal animations, dark/light + 7 accents | written, not run |
| Editor: highlighting, line numbers, tabs, autocomplete (keywords, snippets, words, discord.js names), auto-indent, bracket match, auto-close, find/replace (regex), undo/redo, format, font/size/tab/wrap settings, save indicators, unsaved prompts | written; core logic tested |
| **Code folding** | **not implemented** |
| Projects in app-private storage; create/rename/delete; files and folders create/rename/move/delete; ZIP and folder import/export via the Storage Access Framework (no storage permission) | written; file logic tested |
| Running code | through Termux, see `docs/RUNTIME.md` | written, not run |
| Git: init, clone, status, diff, stage/unstage, commit, push, pull, fetch, branches, history, GitHub token (JGit) | written, not run |
| Discord Rich Presence with central privacy enforcement | logic tested; native Discord SDK path not run |
| Settings (all controls are wired to real behaviour) | written, not run |

### Languages: what each really does

| Language | Highlighting | Completion | Execution |
|---|---|---|---|
| JavaScript | yes | yes | **runs with Node.js in Termux** |
| HTML | yes | yes | **preview only** (WebView), not executed as a program |
| CSS, TypeScript, Python, Java, C, C++, Kotlin | yes | yes (keywords/words) | **no runtime** (edit only). TypeScript can be compiled by you with `npx tsc`. |
| JSON, Markdown | yes | no | none |

No Python, Java, C/C++ or Kotlin runtime is shipped, and the UI never claims otherwise.

## Build

Requirements: JDK 17, Android SDK platform 35 + build-tools, NDK `27.2.12479018`, CMake `3.22.1`.

```bash
DISCORD_APPLICATION_ID=<your app id> ./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

`DISCORD_APPLICATION_ID` can also be set in `gradle.properties`. If it is `0` the app builds and works; Rich Presence reports
"not configured". **Do not reuse another app's ID**: create your own, see `docs/DISCORD_RPC.md`.

GitHub Actions (`.github/workflows/android.yml`) does all of the above and uploads the debug APK. Set the repository variable
`DISCORD_APPLICATION_ID` to enable Rich Presence.

## Security

* Bot tokens live in `.env` inside Termux. The GitHub token is stored AES-256-GCM encrypted with an Android Keystore key.
* Output is redacted (registered secrets, Discord token shapes, GitHub token shapes, `KEY=value` secrets) before it reaches
  the terminal, bot console or Rich Presence. Rich Presence never shows command text, env values or sensitive file names.

## Known limitations

* Not compiled or device-tested (see top).
* Files over 2 MB and binary files are not opened in the editor; highlighting is skipped above 200k characters.
* No code folding. No debugger. No LSP.

## Docs

`docs/DISCORD_RPC.md` · `docs/RUNTIME.md` · `docs/TESTING.md` · `THIRD_PARTY_LICENSES.md`
