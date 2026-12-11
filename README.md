# BloomCode

**Developer:** IsDivReal  
**Package:** `com.bloomcode.ide`  
**Platform:** Android 8.0+ (API 26+)  
**Stack:** Kotlin, Jetpack Compose, Material 3

BloomCode is an early Android IDE foundation with a Folio-inspired visual system. The supplied Folio project was inspected for its bundled Inter typeface, compact surfaces, restrained monochrome palette, rounded geometry, spring feedback and animated navigation approach. BloomCode uses the provided BloomCode logo and a new IDE-specific layout; Folio gallery features are not copied.

## Current implementation status

### Working in this source snapshot
- Compose app shell with Home, Files, Editor, Terminal and Settings sections.
- Local app-private project workspace.
- Create project and create file flows.
- Open/edit/save text files, dirty indicator, line numbers and basic regex syntax coloring for common constructs.
- Android `/system/bin/sh` command execution in the selected app-private project directory, with merged stdout/stderr and exit code.
- Stop currently running shell process.
- Dark/light appearance switch for the current process session.
- Launcher icon generated from the supplied BloomCode logo.

### Not implemented (not advertised as working)
- Android Storage Access Framework import/export and external project tree permissions.
- Full IDE editing features: autocomplete, bracket matching, replace, undo/redo, folding, configurable editor preferences, robust large-file handling.
- HTML preview and language runtimes.
- Node.js, npm, package installation, Discord.js bot execution or long-running bot service.
- Git CLI, GitHub authentication and repository operations.
- Discord Social SDK Rich Presence. The provided AAR was inspected: it contains Java bindings, native libraries for armeabi-v7a, arm64-v8a, x86 and x86_64, and Prefab headers. It exposes an RPC transport surface, but no verified end-to-end Android initialization/callback integration was available in the supplied material. It is not bundled in this snapshot because the AAR contained no license/redistribution terms. Do not claim RPC works until SDK terms and supported integration are confirmed.
- Project switching, rename/move/delete, multi-tab editor and durable settings.

The terminal is a real Android system-shell process, not a Node terminal. Android's system shell is restricted and does not include Node/npm by default. It must not be used to run untrusted commands. No permanent background execution or hosting is promised.

## Build

Requires Android Studio / Android SDK, JDK 17 and Android Gradle Plugin-compatible Gradle.

```bash
./gradlew :app:assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## GitHub Actions

Push to GitHub to run the Android debug build workflow. See `.github/workflows/android.yml`.

## Design reference

The provided Folio source ZIP was used as the primary reference. Relevant visual cues were its Inter font family, near-black/light surfaces, muted metadata, rounded cards, compact floating navigation, and spring/slide/fade motion. Inter font files and the OFL license are included.

## Discord Developer Portal preparation (future RPC milestone)

The Discord asset repository images need to be uploaded in the Discord Developer Portal under Rich Presence / Art Assets. The displayed asset key is the key string chosen in the portal, not a GitHub URL. A future implementation should use keys such as `bloomcode`, `html`, `typescript`, `javascript`, `python`, `java`, `cpp`, `c`, and `kotlin` only after each image has actually been uploaded and the exact keys verified. This snapshot does not publish presence and therefore does not require an application ID or asset keys.

## Privacy and security

- Projects created by this version are stored in the app's private internal files directory.
- The app declares no Internet permission and no broad storage permission.
- Do not put bot tokens in source files. A secure secret store and runtime environment handling are not implemented in this version.
- Shell commands run as the Android app's OS identity and are not a substitute for a sandboxed runtime.
