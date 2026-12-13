# Terminal and running code

## Built-in terminal
The Terminal tab runs each command in Android's `/system/bin/sh` with the **open project as the working directory**.

* **Works:** toybox tools (`ls cat cp mv rm mkdir grep sed find head tail wc sort echo pwd`), pipes, redirects, `&&`/`||`,
  quotes, `cd`, `export`, shell scripts (run them as `sh script.sh`; Android does not let apps execute project files directly),
  scripts placed in `$HOME/../usr/bin` (on `PATH`), Ctrl+C (stops the command and everything it started), typing input to a
  running command, and command history (Up/Down keys; the last 500 commands are kept between sessions).
* **`cd` and `export` carry over** from one command to the next. Plain shell variables (`A=1` without `export`) do not.
* **`git` is built in** (JGit): `init clone status add commit push pull fetch log branch checkout remote diff`. It uses the GitHub
  token and name/email from Git > More > GitHub setup.
* **Does not work here:** full-screen programs (`nano`, `vim`, `top`), colours (no TTY), and everything Android does not ship:
  `node`, `npm`, `npx`, `yarn`, `pnpm`, `python`, `pip`, `pkg`, `apt`, compilers, `ruby`, `php`, `ssh` and similar.
* The terminal follows **Settings > Editor**: its font family and size are the editor's, and the command field uses the same font.

### Which commands need Termux
If you type a command that only Termux has, the terminal says so ("`node` needs Termux: Android has no `node`") and offers a
**Run in Termux** button. Any other command that exits with code 127 (not found) gets the same button. Exit code 126 means
Android refused to execute a file; run scripts with `sh file`. **Run with Node** in the editor sends the command straight to Termux.

## Termux (Node.js, npm, Python and more)
Termux is a separate app with a real Linux environment. BloomCode sends commands to it through Termux's `RUN_COMMAND` service.

### One-time setup
1. Install Termux from **F-Droid or GitHub**. The Google Play build is outdated and does not accept commands from other apps.
2. Terminal menu > **Termux setup command** (it is copied to the clipboard). Open Termux, paste it, press Enter.
   It is safe to run again. It sets `allow-external-apps = true`, reloads Termux's settings, asks for storage access and installs
   Node.js, Python, Git and nano.
3. In BloomCode tap **Run in Termux** (or Run with Node). BloomCode walks you through what is still missing, one step at a time,
   and **continues with your command by itself** afterwards:
   * *Run commands in Termux environment* permission (the normal Android permission dialog; if Android will not show it again,
     BloomCode opens App info for you),
   * *All files access* (Android 11+) or storage permission (Android 10 and older). BloomCode copies the project to
     `Internal storage/BloomCode/<project>` so Termux can read it.

### What happens on each run
1. Open files are saved.
2. Files an earlier Termux run sent back are merged into the project first (so nothing is lost).
3. The project is copied to `Internal storage/BloomCode/<project-id>` **keeping the folder structure** (empty folders included).
   `node_modules` and `.git` are left out.
4. **Sensitive files are never copied:** every `.env` variant (`.env`, `.env.local`, `.env.production`, `prod.env` ...; the example
   files `.env.example`, `.env.sample`, `.env.template` are allowed because they hold no values), private keys and certificates
   (`*.pem *.key *.p12 *.pfx *.p8`), keystores (`*.jks *.keystore`), `.npmrc`, `.netrc`, `.pypirc`, `.git-credentials`, `id_rsa`
   and friends, `credentials.json`, `secrets.json/yml/yaml`, `client_secret.json`, `service-account*.json`. BloomCode tells you
   how many were left out. The same list is applied when files come back.
5. Termux opens a **real session** in `~/bloomcode/<project-id>` (a copy of the project; `node_modules`, `.env` and anything else
   you created there are kept) and runs your command exactly as typed. Quotes, pipes, `&&`, redirects and multi-line commands keep
   their meaning. When the command ends you see its exit code and a shell stays open in the project folder.
6. When it ends, files the command created or changed (for example `package.json`, `package-lock.json`, build output) are copied to
   `Internal storage/BloomCode/.return/<project-id>`, never `node_modules`, `.git` or sensitive files.

### Bringing changes back
BloomCode imports those returned files when you come back to the app, or on demand: Terminal menu > **Bring back changes from
Termux**. A file you edited in BloomCode after the export is **not overwritten**; BloomCode names it instead. Open editor tabs
without unsaved edits are reloaded.
Long-running commands (a bot) send files back only when they end.

### Secrets such as a bot token
Because `.env` is never exported, create it **inside Termux**: `cd ~/bloomcode/<project-id> && nano .env` (put
`DISCORD_TOKEN=...` in it), or `export DISCORD_TOKEN=...` before running. It stays in Termux and is never copied back.

### Troubleshooting
* *"Termux refused the command"*: run the setup command, then fully close and reopen Termux.
* *No permission dialog appears*: App info > Permissions > Additional permissions > *Run commands in Termux environment*.
  If BloomCode was installed before Termux and the entry is missing, reinstall or update BloomCode once.
* *"cannot read /storage/emulated/0/BloomCode/..."*: run `termux-setup-storage` in Termux and allow storage.
* Termux cannot open its window by itself while in the background unless it has "Display over other apps"; BloomCode brings Termux
  to the front itself, so this normally does not matter.
