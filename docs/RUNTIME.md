# Terminal and running code

## Built-in terminal
The Terminal tab runs each command in Android's `/system/bin/sh` with the open project as the working directory.

* Works: toybox tools (`ls cat cp mv rm mkdir grep sed find head tail wc sort`), pipes, redirects, `cd`, `export`, scripts in
  `$HOME/../usr/bin` (on PATH), Ctrl+C (stops the command and everything it started), input to a running command, history.
* `git` is built in (JGit): `init clone status add commit push pull fetch log branch checkout remote diff`. It uses the GitHub
  token and name/email from Git > More > GitHub setup.
* Does not work: full-screen programs (`nano`, `vim`, `top`), colours (no TTY), `node`, `npm`, `python`, package managers.
  Android does not ship them.

## Node, npm, Python: Termux
For those, the terminal shows a "Run in Termux" button (also in the terminal menu).

1. Install Termux (F-Droid).
2. Terminal menu > Termux setup command, paste it in Termux once.
3. In BloomCode, allow "Run commands in Termux environment" and file access when asked.

Each Termux run copies the project to `/storage/emulated/0/BloomCode/<id>` (without `node_modules`, `.git`, `.env`), then into
`~/bloomcode/<id>` in Termux. The copy is one-way: changes made in Termux do not come back to BloomCode.
