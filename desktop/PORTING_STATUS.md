# Android-to-Windows port status

## Implemented in this Windows edition
- Electron/React/TypeScript shell with BloomCode branding, custom Windows window controls and Monaco editor.
- Local file browsing, nested file/folder creation, rename/delete from the explorer context menu, multiple editor tabs, autosave, Save As, editor language modes, word wrap and font size.
- Project creation templates: Node.js, discord.js, HTML/CSS/JS, React + Vite, Python and Empty.
- Recent project list and ZIP import/export. Export excludes `.env*`, common key formats, `.git`, dependencies and build folders.
- PowerShell command runner and runtime launch for Node.js, TypeScript via `npx tsx`, Python and shell where installed. HTML files open in the system browser.
- Git CLI actions: init, status, diff, stage, commit, branches, history, fetch, pull and push.
- GitHub Hub session login with a PAT, profile/repository listing, setting a local repository origin, workflow-run listing with rerun-failed/cancel actions, Pages status lookup, releases listing and repository code search.
- Dark/light, nine accent colours, editor preferences, local named workspace profiles and Discord Rich Presence.
- 2 MB file-size limit, binary-file guard and basic terminal token redaction.

## Still requiring a full native Windows port
- Android Hub workflows still missing: individual Actions job/log viewer, full Pages enable/configuration and custom-domain management, GitHub Actions secrets encryption/management, TODO-to-issue, offline queue and background notifications.
- GitHub device-flow OAuth, durable encrypted credential vault and per-profile GitHub sessions. The current PAT is session-only.
- Android Google Drive backup / profile backup parity, AI handoff, richer notification center, idle presence policy and full RPC activity mapping. Current RPC uses the same application ID and generic project activity.
- Persistent interactive terminal sessions, debugger, LSP, code folding and advanced diff/conflict tooling.

The Windows edition is an active port, not a claim that every Android-only service has already been recreated. It uses native Windows processes and installed runtimes rather than pretending Android Termux is present.
