# BloomCode

A mobile IDE for Android: code editor, project manager, terminal, Node.js and npm, Discord.js bot workflow, Git/GitHub and Discord Rich Presence.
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
| Terminal with history, stop, exit codes, working directory; `node`, `npm`, `npx` on the bundled Node.js; other commands via Android's `/system/bin/sh` | written, not run |
| Node.js runtime (nodejs-mobile `libnode.so`) and npm | **not bundled in the repo**: `scripts/fetch-node-runtime.sh` downloads them (CI does this). Without them the app says "not bundled". |
| Discord.js bot workflow: template, install, encrypted env vars, run/stop/restart, debug, logs, optional crash restart, foreground service | written, not run |
| Git: init, clone, status, diff, stage/unstage, commit, push, pull, fetch, branches, history, GitHub token (JGit) | written, not run |
| Discord Rich Presence with central privacy enforcement | logic tested; native Discord SDK path not run |
| Settings (all controls are wired to real behaviour) | written, not run |

### Languages: what each really does

| Language | Highlighting | Completion | Execution |
|---|---|---|---|
| JavaScript | yes | yes | **runs with Node.js** (once libnode is bundled) |
| HTML | yes | yes | **preview only** (WebView), not executed as a program |
| CSS, TypeScript, Python, Java, C, C++, Kotlin | yes | yes (keywords/words) | **no runtime** (edit only). TypeScript can be compiled by you with `npx tsc`. |
| JSON, Markdown | yes | no | none |

No Python, Java, C/C++ or Kotlin runtime is shipped, and the UI never claims otherwise.

## Build

Requirements: JDK 17, Android SDK platform 35 + build-tools, NDK `27.2.12479018`, CMake `3.22.1`.

```bash
./scripts/fetch-node-runtime.sh                       # optional but needed for Node.js/npm
DISCORD_APPLICATION_ID=<your app id> ./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

`DISCORD_APPLICATION_ID` can also be set in `gradle.properties`. If it is `0` the app builds and works; Rich Presence reports
"not configured". **Do not reuse another app's ID**: create your own, see `docs/DISCORD_RPC.md`.

GitHub Actions (`.github/workflows/android.yml`) does all of the above and uploads the debug APK. Set the repository variable
`DISCORD_APPLICATION_ID` to enable Rich Presence.

## Background execution

Running jobs hold a foreground service with a notification ("Stop all" included). Optionally hold a CPU wake lock (Settings).
Android may still kill it (battery saver, vendor battery managers, memory pressure). BloomCode is not a hosting service: a
phone sleeps, changes networks and reboots. The Bot tab explains this and links to battery optimization settings.

## Security

* Bot tokens and other env vars are stored AES-256-GCM encrypted with an Android Keystore key, outside the project folder, so
  they are not committed, exported or shown in project files. The GitHub token is stored the same way.
* Output is redacted (registered secrets, Discord token shapes, GitHub token shapes, `KEY=value` secrets) before it reaches
  the terminal, bot console or Rich Presence. Rich Presence never shows command text, env values or sensitive file names.
* npm install scripts are off by default.

## Known limitations

* Not compiled or device-tested (see top).
* Node.js: one Node job per process; up to 4 simultaneous jobs. No shell pipelines or `&&` with node commands.
* npm scripts are run directly only when they are plain `node …` commands.
* Files over 2 MB and binary files are not opened in the editor; highlighting is skipped above 200k characters.
* No code folding. No debugger. No LSP.

## Docs

`docs/DISCORD_RPC.md` · `docs/RUNTIME.md` · `docs/TESTING.md` · `THIRD_PARTY_LICENSES.md`
