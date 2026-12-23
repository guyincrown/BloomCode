# Android ↔ iOS feature parity

This document records the current iOS implementation and platform-specific differences. It is intentionally
explicit: a similarly named screen is not considered equivalent unless its underlying feature works.

| Android feature | iOS implementation | Status / difference |
|---|---|---|
| Projects and templates | ProjectsView, ProjectStore, Templates | Implemented; native file sandbox |
| File create/rename/move/delete/import/export | FileTreeView, ProjectStore | Implemented; native document picker/share sheet |
| Code editor and tabs | CodeView, CodeTextView, EditorSession | Implemented; native text input and editor UI |
| Syntax highlighting and completion | Highlighter, Completion | Completion ported from Android (bar above the keyboard); needs device testing |
| HTML preview | WebKit preview | Implemented |
| JavaScript execution | JavaScriptCore | Plain JS only; no Node.js APIs or npm |
| Terminal | TerminalView | Project-scoped command console; not a POSIX shell |
| Git operations | GitSync and GitView | GitHub API-backed; not a local JGit shell |
| GitHub Hub | HubView and Gh | Sign-in, repositories, Actions, releases; check individual actions in UI |
| Theme and editor settings | SettingsView and Theme | Implemented |
| Termux bridge | None | Android-only; iOS cannot launch or control Termux |
| Node/npm/Python runtimes | None | Not bundled; JavaScriptCore is not Node.js |
| Discord Rich Presence | DiscordPresence + DiscordBridge (Social SDK, Discord sign-in) | Implemented but untested: OAuth sign-in instead of the local Discord app; foreground only |
| Android background service | None | Requires a different iOS architecture and lifecycle model |
| APK updater | None | iOS app distribution and updates use Apple-compatible mechanisms |

## Terminal command safety

The iOS terminal accepts only its documented built-in commands and operates inside the active project directory.
It does not invoke `/bin/sh`, install packages, spawn arbitrary processes, or execute native binaries. File paths
are checked against the project root, including resolved symlinks. JavaScript execution uses JavaScriptCore and
does not expose Node.js modules.

## Remaining parity work

True feature parity for Android-only integrations requires separate iOS designs and services, not a visual port.
In particular, Discord Rich Presence, Termux project handoff, Android background work, and the APK update flow
cannot be copied into iOS unchanged. Do not advertise those as available in the iOS app until native alternatives
are implemented and independently verified.
