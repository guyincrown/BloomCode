# BotForge Live and GitHub deploy

- **Connect**: Hub > Bot (or BotForge > Live). The token is checked with Discord, then stored encrypted (Keystore) and never written into a project, commit or backup.
- **Live card**: token validity, Discord REST ping, servers, commands, intents. Discord does not expose whether a bot's process is online, so "Connected" means the token works and Discord answers.
- **Status**: edited with the Discord-style picker, saved into the linked project's `presence.json`.
- **Deploy**: Hub > Server links a project to a GitHub repo; "Push now" or auto-push commits only changed files. `.env`, `data.json`, `node_modules` and anything the Secret Guard flags are never pushed.
- **Hosting**: connect the same repo in Wispbyte (or any GitHub host) and set `DISCORD_TOKEN` there. New projects reload `presence.json` every ~5 s without a restart; older projects need a restart.
