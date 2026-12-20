# BloomCode Desktop (Windows)

The BloomCode mobile IDE on your PC. Electron app, same look as the Android app (same colours, Inter font, floating tab bar), with a real terminal.

## Get the app
1. Push to `main` (or run **Actions > Build Windows desktop app > Run workflow**).
2. Download the **BloomCode-Desktop-Windows** artifact: `...-win.exe` files (installer and portable). They are unsigned: Windows SmartScreen shows "Windows protected your PC", click **More info > Run anyway**.

## Run from source
```
cd desktop
npm install
npm start
```

## What works
- Projects in `Documents\BloomCode`: templates, import/export ZIP, import folder, rename, delete.
- Editor (Monaco): highlighting, autocomplete, find/replace, tabs, autosave, format, preview for HTML, run JS/Python (F5).
- Terminal: real shell on your PC (cmd), `cd`/`set` carry over, Ctrl+C, saved commands, secrets redacted.
- Git without a git install (isomorphic-git): status, stage, commit, push, pull, branches, history, diff.
- Hub: GitHub device-flow sign-in, repos, clone, Actions, Pages, releases, secrets, code search.
- Discord Rich Presence through the Discord desktop app (no SDK needed). Uses application ID `1581243410042454161` (override with `DISCORD_APPLICATION_ID`). Upload the same art assets as in `docs/DISCORD_RPC.md`.

## Not included yet
Hub Bot/Server pages (also not built on Android), Google sync and profiles, the AI import screen, termux-specific features (not needed on PC).
