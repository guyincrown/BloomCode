# Running code: Termux

BloomCode has no terminal or runtime of its own. The Termux tab sends commands to Termux with its RUN_COMMAND intent.

1. Install Termux (F-Droid).
2. Paste the setup command from the Termux tab into Termux.
3. In BloomCode, allow "Run commands in Termux environment" and file access when asked.

Each run copies the project to `/storage/emulated/0/BloomCode/<id>` (without `node_modules`, `.git`, `.env`), then into
`~/bloomcode/<id>` in Termux. The copy is one-way: files created or changed in Termux do not come back to BloomCode,
and files deleted in BloomCode stay in the Termux copy.
