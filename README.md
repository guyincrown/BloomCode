# 👑 Crown Bot

A premium all-in-one Discord management bot built with **Discord.js v14**, **TypeScript**, and **MongoDB**.

> Moderation · Tickets · Reaction Roles · Suggestions · Scheduled Messages · RP/Fun · Leveling · AutoMod

---

## ✨ Features

| Category | Commands / Features |
|---|---|
| **Moderation** | ban, unban, kick, timeout, untimeout, warn, warnings, clear, lock, unlock, slowmode, softban, hackban, nuke, announce |
| **Tickets** | Panel setup, open, close, claim, transcript, stats |
| **Reaction Roles** | Button panels, exclusive mode, multi-role per panel |
| **Suggestions** | Submit, upvote/downvote, approve/reject/consider |
| **Scheduled Messages** | Recurring messages with intervals (30m → 1w), pause/resume |
| **Config** | Per-server: log channels, welcome, auto-role, automod, blocked words |
| **AutoMod** | Anti-spam, anti-flood, anti-invite, anti-links, anti-mention spam, anti-caps, blocked words |
| **Fun** | 8ball, coinflip, dice, joke, meme, rps, choose, quote, cat, dog, reverse, say |
| **RP / OwO** | hug, kiss, pat, crownslap, slap, kill, cry, dance, bite, poke, cuddle, ship — all with GIFs |
| **Leveling** | XP per message, rank, leaderboard |
| **Games** | Trivia, math quiz, hangman |
| **Utility** | ping, serverinfo, userinfo, avatar, roleinfo, membercount, channelinfo, botinfo, uptime, invite, poll, embed, snipe |
| **Admin** | status (diagnostics), stats, sync (re-register commands) |
| **Prefix (>)** | All RP/fun/leveling/AI commands via `>` prefix |

**53 slash commands · 7 event handlers · Full MongoDB persistence**

---

## 🚀 Quick Start

### 1. Clone & Install

```bash
git clone https://github.com/your-username/crown-bot.git
cd crown-bot
pnpm install
```

### 2. Configure Environment

```bash
cp artifacts/api-server/.env.example .env
# Edit .env and fill in all required values
```

### 3. Run (Development)

```bash
pnpm --filter @workspace/api-server run dev
```

### 4. Run (Production)

```bash
pnpm --filter @workspace/api-server run build
pnpm --filter @workspace/api-server run start
```

---

## 🔑 Environment Variables

Copy `artifacts/api-server/.env.example` and fill in the values:

| Variable | Required | Description |
|---|---|---|
| `DISCORD_TOKEN` | ✅ | Bot token from [Discord Developer Portal](https://discord.com/developers/applications) |
| `DISCORD_CLIENT_ID` | ✅ | Application ID from Discord Developer Portal |
| `MONGODB_URI` | ✅* | MongoDB connection string (`mongodb+srv://...`) |
| `PORT` | ✅ | HTTP port (Railway sets this automatically) |
| `SESSION_SECRET` | ✅ | Random secret for session signing |
| `OWNER_IDS` | Optional | Comma-separated Discord user IDs for `/admin sync` |
| `REMINDER_CHANNEL_ID` | Optional | Channel ID for English-only auto-reminder |

> `*` Without `MONGODB_URI`, tickets/reaction roles/suggestions/config degrade gracefully with a clear error message. All other commands work normally.

---

## 🗃️ MongoDB Setup (Free)

1. Go to [cloud.mongodb.com](https://cloud.mongodb.com) → Create free cluster
2. Create a database user
3. Get connection string → copy to `MONGODB_URI`
4. Format: `mongodb+srv://user:password@cluster.mongodb.net/crownbot?retryWrites=true&w=majority`

---

## 🚂 Railway Deployment

### One-click deploy

[![Deploy on Railway](https://railway.app/button.svg)](https://railway.app/new/template)

### Manual steps

1. Push this repo to GitHub
2. Go to [railway.app](https://railway.app) → **New Project** → **Deploy from GitHub repo**
3. Select your repository
4. Add environment variables in Railway's **Variables** tab:
   - `DISCORD_TOKEN`
   - `DISCORD_CLIENT_ID`
   - `MONGODB_URI`
   - `SESSION_SECRET`
   - `OWNER_IDS` (optional)
5. Railway will auto-detect `railway.json` and deploy

The `railway.json` is already configured:
```json
{
  "build": { "builder": "NIXPACKS" },
  "deploy": {
    "startCommand": "cd artifacts/api-server && pnpm run build && pnpm run start",
    "restartPolicyType": "ON_FAILURE",
    "restartPolicyMaxRetries": 10
  }
}
```

---

## 📂 Project Structure

```
crown-bot/
├── artifacts/
│   ├── api-server/                    # Bot + Express API (main process)
│   │   ├── src/
│   │   │   ├── bot/
│   │   │   │   ├── commands/
│   │   │   │   │   ├── admin/         # /admin status, stats, sync
│   │   │   │   │   ├── config/        # /config, /schedule
│   │   │   │   │   ├── fun/           # /8ball, /coinflip, etc.
│   │   │   │   │   ├── games/         # /trivia, /math, /hangman
│   │   │   │   │   ├── moderation/    # /ban, /kick, /warn, etc.
│   │   │   │   │   ├── roles/         # /reactionrole
│   │   │   │   │   ├── suggestions/   # /suggest, /suggestion
│   │   │   │   │   ├── tickets/       # /ticket-setup, /ticket
│   │   │   │   │   ├── timeout/       # /timeouts, /timeoutinfo
│   │   │   │   │   └── utility/       # /ping, /serverinfo, etc.
│   │   │   │   ├── database/
│   │   │   │   │   ├── connection.ts  # Mongoose connect/disconnect
│   │   │   │   │   └── models/        # GuildConfig, Ticket, ReactionRole, Suggestion, ScheduledMessage
│   │   │   │   ├── events/            # ready, interactionCreate, messageCreate, guildMember*
│   │   │   │   ├── handlers/          # commandHandler, eventHandler, registerCommands
│   │   │   │   ├── prefix/            # > prefix system: fun, RP, leveling, AI, automod
│   │   │   │   ├── services/          # TicketService, SchedulerService
│   │   │   │   ├── tasks/             # englishReminder
│   │   │   │   └── utils/             # embeds helpers
│   │   │   ├── routes/                # REST API routes
│   │   │   ├── app.ts
│   │   │   └── index.ts
│   │   ├── .env.example
│   │   └── package.json
│   └── discord-bot/                   # React dashboard (optional)
├── railway.json                       # Railway deployment config
├── Procfile                           # Heroku/Railway fallback
├── pnpm-workspace.yaml
├── tsconfig.base.json
└── README.md
```

---

## ⚙️ Slash Commands Reference

### 🔨 Moderation
| Command | Description |
|---|---|
| `/ban @user [reason]` | Ban a member |
| `/unban user-id [reason]` | Unban by ID |
| `/kick @user [reason]` | Kick a member |
| `/timeout @user duration [reason]` | Timeout (mute) |
| `/untimeout @user` | Remove timeout |
| `/warn @user reason` | Issue a warning |
| `/warnings @user` | View warning history |
| `/clear amount` | Bulk-delete messages |
| `/lock [channel]` | Lock a channel |
| `/unlock [channel]` | Unlock a channel |
| `/slowmode seconds` | Set slowmode |
| `/softban @user [reason]` | Kick + delete messages |
| `/hackban user-id` | Ban by ID (not in server) |
| `/nuke` | Clone + delete channel |
| `/announce #channel message` | Send announcement embed |

### 🎫 Tickets
| Command | Description |
|---|---|
| `/ticket-setup #channel title description` | Create button panel |
| `/ticket close [reason]` | Close current ticket |
| `/ticket claim` | Claim current ticket |
| `/ticket transcript` | Export transcript as .txt |
| `/ticket stats` | Server ticket statistics |

### 🎭 Reaction Roles
| Command | Description |
|---|---|
| `/reactionrole create #channel title` | Create empty panel |
| `/reactionrole add-role message-id @role label` | Add button to panel |
| `/reactionrole delete message-id` | Remove panel |

### 💡 Suggestions
| Command | Description |
|---|---|
| `/suggest suggestion` | Submit a suggestion |
| `/suggestion approve message-id` | Approve (mods only) |
| `/suggestion reject message-id` | Reject (mods only) |
| `/suggestion consider message-id` | Mark as considering (mods only) |

### 📅 Scheduled Messages
| Command | Description |
|---|---|
| `/schedule create label #channel interval` | Create recurring message |
| `/schedule list` | List all schedules |
| `/schedule pause label` | Pause a schedule |
| `/schedule resume label` | Resume a schedule |
| `/schedule delete label` | Delete a schedule |

### ⚙️ Config
| Command | Description |
|---|---|
| `/config view` | View all settings |
| `/config mod-log #channel` | Set mod log channel |
| `/config message-log #channel` | Set message log channel |
| `/config member-log #channel` | Set member log channel |
| `/config welcome-channel #channel [message]` | Welcome channel + message |
| `/config goodbye-channel #channel` | Goodbye channel |
| `/config auto-role @role` | Auto-assign role on join |
| `/config suggestion-channel #channel` | Set suggestion channel |
| `/config ticket-log #channel` | Set ticket log channel |
| `/config automod-toggle enabled` | Enable/disable automod |
| `/config automod-setting feature enabled` | Toggle specific automod feature |
| `/config blocked-word add/remove word` | Manage blocked word list |

### 🔧 Admin
| Command | Description |
|---|---|
| `/admin status` | Health check (DB, memory, ping) |
| `/admin stats` | Global bot statistics |
| `/admin sync` | Re-register slash commands (owner only) |

### 🎮 Prefix Commands (`>`)
All RP/fun commands work with the `>` prefix:

```
>hug @user    >kiss @user   >pat @user   >crownslap @user
>bite @user   >poke @user   >cuddle @user >ship @user1 @user2
>slap @user   >kill @user   >cry          >dance
>8ball        >joke         >meme         >roll         >coinflip
>rank         >leaderboard  >daily        >ai <message>
```

---

## 🎫 Ticket System Setup

1. Create a support category in Discord
2. Run: `/ticket-setup channel: #support title: "Support" description: "Click to open a ticket" category: [category]`
3. Optionally set a log channel: `/config ticket-log #ticket-logs`
4. Users click the button → private channel created → support team notified

---

## 🎭 Reaction Roles Setup

1. Create the panel: `/reactionrole create channel: #roles title: "Pick Your Roles"`
2. Add roles: `/reactionrole add-role message-id: [id] role: @Gaming label: "🎮 Gaming" style: success`
3. Repeat for each role (up to 25 buttons per panel)

---

## 💡 Suggestions Setup

1. Set the channel: `/config suggestion-channel #suggestions`
2. Users can now run `/suggest` in any channel
3. Mods review with `/suggestion approve|reject|consider`

---

## 🛡️ AutoMod Setup

1. Enable: `/config automod-toggle enabled: true`
2. Toggle features: `/config automod-setting feature: anti-spam enabled: true`
3. Add blocked words: `/config blocked-word action: add word: badword`

Available features: `anti-spam`, `anti-flood`, `anti-invite`, `anti-links`, `anti-mention-spam`, `anti-caps`, `anti-duplicate`

---

## 🏗️ Tech Stack

| Layer | Technology |
|---|---|
| Runtime | Node.js 24 |
| Language | TypeScript 5.9 |
| Discord | Discord.js v14 |
| Database | MongoDB + Mongoose |
| Package Manager | pnpm workspaces |
| Build | esbuild (CJS bundle) |
| HTTP Server | Express 5 |
| Logging | Pino |
| Dashboard | React + Vite + Tailwind v4 |

---

## 📜 License

MIT — feel free to fork, modify, and deploy.

---

*Crown Bot 👑 | Built with love*
