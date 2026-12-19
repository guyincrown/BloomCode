# BloomCode for iOS

Native SwiftUI app (iOS 16+). It lives in this repo next to the Android app and is built by GitHub Actions
(`.github/workflows/ios.yml`) on a macOS runner. No Mac is needed.

## Get the IPA
1. Push to `main` (or run **Actions > Build iOS IPA > Run workflow**).
2. Open the finished run and download the **BloomCode-iOS-ipa** artifact. For tags like `v1.0.0` the IPA is also attached to the release.
3. The IPA is **unsigned**. Install it with AltStore, Sideloadly or TrollStore using your own Apple ID.
   Free Apple IDs expire after 7 days; AltStore can refresh it automatically.

If the build fails, open the run and download the **build-log** artifact.

## What works
- Projects: templates, import/export ZIP, rename, delete. Files show up in the Files app under BloomCode.
- Editor: syntax highlighting (HTML, CSS, JS, TS, Python, Java, C, C++, Kotlin, JSON, Markdown), auto indent, auto close brackets,
  symbol bar, undo/redo, find and replace, multiple tabs, autosave.
- Run: HTML preview in-app; JavaScript runs in JavaScriptCore (console.log only, no Node.js APIs).
- Git through the GitHub API: clone, status, commit and push, pull, discard, publish a new repository.
- Hub: GitHub sign-in (Device Flow), repositories, Actions runs (re-run), releases.
- Settings: theme, accent colours, editor options, commit identity, app tour.

## Not possible on iOS
Terminal, Termux bridge, running Node.js/Python/etc., background service, APK updater, Discord Rich Presence (needs the Android SDK).

## Project layout
`project.yml` is the XcodeGen spec (the `.xcodeproj` is generated in CI). Sources are in `BloomCode/Core` and `BloomCode/Views`.
