# BloomCode for Windows

A Windows desktop edition of BloomCode, built with Electron, React, TypeScript and Monaco Editor. Developer: guyincrown (isdivreal).

## Start

Requirements: Windows 10/11 x64, Node.js 20+, and optionally Git, PowerShell, Python and/or Node.js runtimes for project commands.

```powershell
npm install
npm run dev
```

No build is required to use the development version. To package a Windows installer later, run `npm run build`; output is written to `release/`.

## Desktop features

- Native Windows app window, custom title bar, BloomCode branding and Inter typography.
- Local project open, create from Empty, Node.js, Discord.js, HTML/CSS, React + Vite or Python templates, recent projects, ZIP import/export.
- File explorer, nested folders, create/rename/delete files and folders, editor tabs, autosave, Save As, syntax highlighting, bracket matching, search/replace from Monaco, configurable font size and word wrap.
- PowerShell terminal using the active project as its working directory. Run JavaScript, TypeScript (tsx), Python and shell files when their runtimes are installed.
- Local Git actions through the installed Git CLI.
- GitHub Hub session connection using a personal access token, profile/repository browsing and local origin setup. The token is held in memory for the current app session only.
- Discord Rich Presence using the Discord application ID configured in the Android source project. Discord desktop must be running.
- Dark/light appearance, nine accent choices, editor preferences and local workspace profiles.
- Project export omits `.env*`, private key files, `.git`, dependencies and build output.

## Notes

The desktop app uses native Windows PowerShell and installed runtimes. It does not bundle Node, Python, Git or other language runtimes. The Android app's Hub features that depend on Android WorkManager, Google Drive, Android Keystore, or Android-specific services need separate Windows implementations and are not represented as complete here. GitHub Actions/Pages/Secrets management, conflict resolution, AI handoff and full Android feature parity remain follow-on work.

## Security

Do not paste tokens into source files. The GitHub token entered in the Hub is session-only. Project ZIP export excludes environment files and common private key formats. Review project contents before sharing archives.

## Licensing note

The Android source README describes BloomCode as proprietary, while its checked-in `LICENSE` file contains the GNU GPL v3 text. Those statements conflict. This desktop port preserves the supplied license files rather than silently choosing a license; resolve the project licensing before distributing the source or binaries.
