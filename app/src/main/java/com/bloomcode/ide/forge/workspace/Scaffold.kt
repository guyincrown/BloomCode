package com.bloomcode.ide.forge.workspace

import com.bloomcode.ide.forge.data.Bot
import com.bloomcode.ide.forge.data.Lang
import org.json.JSONObject

/**
 * The files every project starts with (entry point, runtime, package/requirements). They are written once and then belong
 * to the user; BotForge only recreates one when it is missing. config.json is the exception: it mirrors project settings.
 */
object Scaffold {
    fun config(bot: Bot): String =
        JSONObject().put("name", bot.name).put("botName", bot.botName).put("prefix", bot.prefix).toString(2) + "\n"

    fun files(bot: Bot): Map<String, String> = when (bot.lang) { Lang.TypeScript -> ts(bot); Lang.JavaScript -> js(bot); Lang.Python -> py(bot) }

    /**
     * Starter files + config.json. They are NOT kept in the project folder: only Run in Termux and Export add them
     * (and only the ones the project doesn't already have), so a project holds nothing but what you or your features made.
     */
    fun all(bot: Bot): Map<String, String> = LinkedHashMap(files(bot)).also { it["config.json"] = config(bot) }

    /** Starter files that may need [upgrade]. */
    val entryPoints = listOf("src/index.ts", "src/index.js", "main.py")

    /**
     * Projects made before On Member Leave have an entry point that never runs those events. Adds just that handler and keeps
     * everything else the user wrote. Null when there is nothing to add or the file no longer looks like the starter one.
     */
    fun upgrade(path: String, text: String): String? {
        if (path !in entryPoints || "memberLeave" in text || "GuildMemberRemove" in text || "on_member_remove" in text) return null
        val py = path == "main.py"
        val template = if (py) PY_MAIN else if (path.endsWith(".js")) toJs(TS_INDEX) else TS_INDEX
        val join = if (py) "@client.event\nasync def on_member_join" else "client.on(Events.GuildMemberAdd"
        val leave = if (py) "@client.event\nasync def on_member_remove" else "client.on(Events.GuildMemberRemove"
        val t = text.replace("\r\n", "\n")
        if (join !in t) return null
        var out = t.replaceFirst(join, template.substring(template.indexOf(leave), template.indexOf(join)) + join)
        // Without this partial, discord.js stays silent about members it has not cached.
        if (!py && "Partials" !in out) {
            val intents = "GatewayIntentBits.MessageContent,\n  ],\n"
            val imported = "REST, Routes }"
            if (intents in out && imported in out) out = out.replaceFirst(intents, intents + "  partials: [Partials.GuildMember],\n")
                .replaceFirst(imported, "REST, Routes, Partials }")
        }
        return out
    }

    private val IMPORT_STAR = Regex("""^import \* as (\w+) from "([^"]+)";""", RegexOption.MULTILINE)
    private val IMPORT_NAMED = Regex("""^import \{ ([^}]+) \} from "([^"]+)";""", RegexOption.MULTILINE)
    private val IMPORT_BARE = Regex("""^import "([^"]+)";""", RegexOption.MULTILINE)

    /** The TypeScript templates are plain JavaScript plus a few annotations, so the JS project derives from them. */
    private fun toJs(ts: String): String {
        var t = ts.replace("// @ts-nocheck\n", "")
        t = IMPORT_STAR.replace(t, "const \$1 = require(\"\$2\");")
        t = IMPORT_NAMED.replace(t, "const { \$1 } = require(\"\$2\");")
        t = IMPORT_BARE.replace(t, "require(\"\$1\");")
        t = t.replace(": any[]", "").replace(": any", "").replace(": string", "").replace(" as string", "")
        val names = Regex("""^export (?:async )?(?:function|const) (\w+)""", RegexOption.MULTILINE).findAll(t).map { it.groupValues[1] }.toList()
        t = t.replace("export async function ", "async function ").replace("export function ", "function ").replace("export const ", "const ")
        if (names.isNotEmpty()) t += "\nmodule.exports = { " + names.joinToString(", ") + " };\n"
        return t
    }

    private fun js(bot: Bot): Map<String, String> = linkedMapOf(
        "package.json" to """{
  "name": "${Workspace.slug(bot.name)}",
  "version": "1.0.0",
  "description": "Discord bot built with BotForge",
  "main": "src/index.js",
  "scripts": { "start": "node src/index.js", "dev": "node --watch src/index.js" },
  "dependencies": { "discord.js": "^14.19.0", "dotenv": "^16.4.5" },
  "engines": { "node": ">=18" }
}
""",
        ".env.example" to "TOKEN=your-bot-token\n# Optional: register slash commands to one server instantly (otherwise they are global)\nGUILD_ID=\n# Optional: overrides the prefix from config.json\nPREFIX=\n",
        ".gitignore" to "node_modules\n.env\ndata.json\n",
        "README.md" to readme(bot, "Node.js 18 or newer (in Termux: `pkg install nodejs`)", "npm install", "npm start"),
        "src/lib/runtime.js" to toJs(TS_RUNTIME),
        "src/index.js" to toJs(TS_INDEX),
    )

    private fun ts(bot: Bot): Map<String, String> = linkedMapOf(
        "package.json" to """{
  "name": "${Workspace.slug(bot.name)}",
  "version": "1.0.0",
  "description": "Discord bot built with BotForge",
  "main": "src/index.ts",
  "scripts": {
    "start": "tsx src/index.ts",
    "dev": "tsx watch src/index.ts",
    "build": "tsc"
  },
  "dependencies": { "discord.js": "^14.19.0", "dotenv": "^16.4.5" },
  "devDependencies": { "@types/node": "^20.14.0", "tsx": "^4.19.0", "typescript": "^5.6.0" },
  "engines": { "node": ">=18" }
}
""",
        "tsconfig.json" to """{
  "compilerOptions": {
    "target": "ES2022",
    "module": "commonjs",
    "moduleResolution": "node",
    "esModuleInterop": true,
    "strict": false,
    "skipLibCheck": true,
    "resolveJsonModule": true,
    "outDir": "dist",
    "rootDir": "src"
  },
  "include": ["src"]
}
""",
        ".env.example" to "TOKEN=your-bot-token\n# Optional: register slash commands to one server instantly (otherwise they are global)\nGUILD_ID=\n# Optional: overrides the prefix from config.json\nPREFIX=\n",
        ".gitignore" to "node_modules\ndist\n.env\ndata.json\n",
        "README.md" to readme(bot, "Node.js 18 or newer (in Termux: `pkg install nodejs`)", "npm install", "npm start"),
        "src/lib/runtime.ts" to TS_RUNTIME,
        "src/index.ts" to TS_INDEX,
    )

    private fun py(bot: Bot): Map<String, String> = linkedMapOf(
        "requirements.txt" to "discord.py>=2.4.0\npython-dotenv>=1.0.0\n",
        ".env.example" to "TOKEN=your-bot-token\n# Optional: register slash commands to one server instantly (otherwise they are global)\nGUILD_ID=\n# Optional: overrides the prefix from config.json\nPREFIX=\n",
        ".gitignore" to "__pycache__\n.venv\n.env\ndata.json\n",
        "README.md" to readme(bot, "Python 3.10 or newer (in Termux: `pkg install python`)", "pip install -r requirements.txt", "python main.py"),
        "bf_runtime.py" to PY_RUNTIME,
        "main.py" to PY_MAIN,
    )

    private fun readme(bot: Bot, need: String, install: String, start: String) = """# ${bot.name}

Discord bot generated by **BotForge** (https://botforge.vercel.app/) — by Div (https://crownwtf.vercel.app/).

## Run it

1. Install $need.
2. Copy `.env.example` to `.env` and paste your bot token.
3. `$install`
4. `$start`

In the Discord Developer Portal enable **Server Members Intent** and **Message Content Intent** for your bot.
Slash commands register automatically on start. Variables are saved in `data.json`.

## How the files work

Every command, prefix command and event is its own file (`commands/`, `prefix/`, `events/`). The comment block at the top of each
file (BOTFORGE:BEGIN … END) is the feature as BotForge sees it: edit the JSON there, or edit the feature in the app, and both stay in sync.
If you change the code below the header by hand, BotForge keeps your code and marks the feature as "edited in code".
Embeds and Components v2 layouts live in `designs/*.json`.
"""

    // ================================================================================================ Node.js / TypeScript

    private val TS_INDEX = """import "dotenv/config";
import * as fs from "fs";
import * as path from "path";
import { Client, GatewayIntentBits, Events, REST, Routes, Partials } from "discord.js";
import * as rt from "./lib/runtime";

const config = rt.config();
const PREFIX: string = process.env.PREFIX || config.prefix || "!";
const client = new Client({
  intents: [
    GatewayIntentBits.Guilds,
    GatewayIntentBits.GuildMembers,
    GatewayIntentBits.GuildMessages,
    GatewayIntentBits.MessageContent,
  ],
  partials: [Partials.GuildMember],
});

// Every file in these folders is one feature. Add a file and it is picked up on the next start.
function load(dir: string): any[] {
  const p = path.join(__dirname, dir);
  if (!fs.existsSync(p)) return [];
  return fs
    .readdirSync(p)
    .filter((f) => (f.endsWith(".ts") || f.endsWith(".js")) && !f.endsWith(".d.ts"))
    .map((f) => {
      const m = require(path.join(p, f));
      return m.default || m;
    });
}
rt.loadDesigns();
const slash = load("commands");
const prefix = load("prefix");
const events = load("events");

client.once(Events.ClientReady, async (c) => {
  console.log("Logged in as " + c.user.tag);
  rt.presence(client);
  try {
    const rest = new REST({ version: "10" }).setToken(process.env.TOKEN as string);
    const body = slash.map((s) => s.data);
    const route = process.env.GUILD_ID
      ? Routes.applicationGuildCommands(c.user.id, process.env.GUILD_ID)
      : Routes.applicationCommands(c.user.id);
    await rest.put(route, { body });
    console.log("Registered " + body.length + " slash command(s)");
  } catch (e) { console.error(e); }
});

client.on(Events.InteractionCreate, async (i: any) => {
  try {
    if (i.isChatInputCommand()) {
      const cmd = slash.find((s) => s.data.name === i.commandName);
      if (!cmd) return;
      const ctx = rt.fromInteraction(i, cmd.options);
      await cmd.run(ctx);
      await rt.finish(ctx);
      return;
    }
    if (i.isButton() || i.isAnySelectMenu()) {
      for (const ev of events.filter((e) => e.event === "component" && (!e.customId || e.customId === i.customId))) {
        const ctx = rt.fromInteraction(i, []);
        await ev.run(ctx);
        await rt.finish(ctx);
      }
    }
  } catch (err) {
    console.error(err);
    try {
      const msg = { content: "Something went wrong.", flags: 64 };
      if (i.replied || i.deferred) await i.followUp(msg); else await i.reply(msg);
    } catch (e) {}
  }
});

client.on(Events.MessageCreate, async (m: any) => {
  if (m.author.bot || !m.guild) return;
  try {
    if (m.content.startsWith(PREFIX)) {
      const parts = m.content.slice(PREFIX.length).trim().split(/\s+/);
      const name = (parts.shift() || "").toLowerCase();
      const cmd = prefix.find((p) => p.prefix === name);
      if (cmd) { await cmd.run(rt.fromMessage(m, cmd.options, parts)); return; }
    }
    for (const ev of events.filter((e) => e.event === "message")) await ev.run(rt.fromMessage(m, [], []));
  } catch (e) { console.error(e); }
});

client.on(Events.GuildMemberRemove, async (member: any) => {
  for (const ev of events.filter((e) => e.event === "memberLeave")) {
    try { await ev.run(rt.fromMember(member)); } catch (e) { console.error(e); }
  }
});

client.on(Events.GuildMemberAdd, async (member: any) => {
  for (const ev of events.filter((e) => e.event === "memberJoin")) {
    try { await ev.run(rt.fromMember(member)); } catch (e) { console.error(e); }
  }
});

client.login(process.env.TOKEN);
"""

    private val TS_RUNTIME = """// @ts-nocheck
// BotForge runtime: placeholders, variables, cooldowns and one context shape for slash commands, prefix commands and events.
// BotForge only creates this file when it is missing, so you can edit it freely.
import * as fs from "fs";
import * as path from "path";
import { PermissionFlagsBits } from "discord.js";

const ROOT = path.join(__dirname, "..", "..");

export function config() {
  try { return JSON.parse(fs.readFileSync(path.join(ROOT, "config.json"), "utf8")); } catch (e) { return {}; }
}

// ---- designs (src/designs/*.json): embeds and Components v2 layouts made in the Studio --------------------------------
const designs = {};
export function loadDesigns() {
  const dir = path.join(__dirname, "..", "designs");
  if (!fs.existsSync(dir)) return;
  for (const f of fs.readdirSync(dir)) {
    if (!f.endsWith(".json")) continue;
    try {
      const d = JSON.parse(fs.readFileSync(path.join(dir, f), "utf8"));
      designs[String(d.botforge.id)] = d.payload;
    } catch (e) { console.error("design " + f + " skipped: " + e.message); }
  }
}
export function design(id, ephemeral) {
  const p = JSON.parse(JSON.stringify(designs[String(id)] || { content: "(design not found)" }));
  if (ephemeral) p.flags = (p.flags || 0) | 64;
  return p;
}

// ---- bot status (presence.json): online status, activity and custom status, set in BotForge or by editing the file -----
let watching = false;
export function presence(client) {
  let p;
  try { p = JSON.parse(fs.readFileSync(path.join(ROOT, "presence.json"), "utf8")); }
  catch (e) { if (e && e.code === "ENOENT") p = {}; else return; }
  // Re-apply whenever the file changes (for example after a GitHub sync from the app), no restart needed.
  if (!watching) {
    watching = true;
    fs.watchFile(path.join(ROOT, "presence.json"), { interval: 5000 }, function () { presence(client); });
  }
  const types = { playing: 0, streaming: 1, listening: 2, watching: 3, competing: 5 };
  const a = p.activity || {};
  const activities = [];
  if (types[a.type] !== undefined && a.name) {
    const act = { name: a.name, type: types[a.type] };
    if (a.type === "streaming") act.url = a.url || "https://twitch.tv/discord";
    activities.push(act);
  }
  if (p.customStatus) activities.push({ name: "Custom Status", type: 4, state: p.customStatus });
  try { client.user.setPresence({ status: p.status || "online", activities: activities }); } catch (e) { console.error(e); }
}

// ---- tiny key-value storage (data.json) ----------------------------------------------------------------------------
const FILE = path.join(ROOT, "data.json");
let db = { global: {}, users: {} };
try { db = Object.assign(db, JSON.parse(fs.readFileSync(FILE, "utf8"))); } catch (e) {}
let timer = null;
function save() {
  clearTimeout(timer);
  timer = setTimeout(function () { fs.writeFile(FILE, JSON.stringify(db, null, 2), function () {}); }, 300);
}
export const vars = {
  get: function (scope, name, uid) {
    const bag = scope === "global" ? db.global : (db.users[uid] || {});
    return bag[name] === undefined ? 0 : bag[name];
  },
  set: function (scope, name, uid, value) {
    if (scope === "global") db.global[name] = value;
    else { db.users[uid] = db.users[uid] || {}; db.users[uid][name] = value; }
    save();
  },
};
export function num(x) { const n = Number(x); return isNaN(n) ? 0 : n; }
export function coerce(x) { return x !== "" && !isNaN(Number(x)) ? Number(x) : x; }

// ---- cooldowns -----------------------------------------------------------------------------------------------------
const cooldowns = new Map();
export function cooldown(key, uid, seconds) {
  const k = key + ":" + uid, now = Date.now(), until = cooldowns.get(k) || 0;
  if (until > now) return Math.ceil((until - now) / 1000);
  cooldowns.set(k, now + seconds * 1000);
  return 0;
}

// ---- placeholders: {user} {username} {server} {channel} {members} {opt.x} {var.x} {gvar.x} {tmp.x} -----------------------
function lookup(ctx, key, sub) {
  switch (key) {
    case "user": return ctx.user ? "<@" + ctx.user.id + ">" : "";
    case "username": return ctx.user ? ctx.user.username : "";
    case "server": return ctx.guild ? ctx.guild.name : "";
    case "channel": return ctx.channel ? "<#" + ctx.channel.id + ">" : "";
    case "members": return ctx.guild ? String(ctx.guild.memberCount) : "";
    case "opt": return ctx.opts[sub] === undefined ? "" : String(ctx.opts[sub]);
    case "var": return String(vars.get("user", sub, ctx.user && ctx.user.id));
    case "gvar": return String(vars.get("global", sub));
    case "tmp": return ctx.tmp[sub] === undefined ? "" : String(ctx.tmp[sub]);
  }
  return null;
}
export function fmt(ctx, text) {
  return String(text).replace(/\{([a-z]+)(?:\.([\w-]+))?\}/gi, function (m, k, s) {
    const r = lookup(ctx, k, s);
    return r === null ? m : r;
  });
}
export function fmtDeep(ctx, v) {
  if (typeof v === "string") return fmt(ctx, v);
  if (Array.isArray(v)) return v.map(function (x) { return fmtDeep(ctx, x); });
  if (v && typeof v === "object") { const o = {}; for (const k of Object.keys(v)) o[k] = fmtDeep(ctx, v[k]); return o; }
  return v;
}

// ---- checks --------------------------------------------------------------------------------------------------------
export function hasPerm(ctx, name) { return !!(ctx.member && ctx.member.permissions && ctx.member.permissions.has(PermissionFlagsBits[name])); }
export function hasRole(ctx, r) {
  return !!(ctx.member && ctx.member.roles && ctx.member.roles.cache.some(function (x) { return x.id === r || x.name.toLowerCase() === String(r).toLowerCase(); }));
}
export function findRole(ctx, r) {
  return ctx.guild ? ctx.guild.roles.cache.find(function (x) { return x.id === r || x.name.toLowerCase() === String(r).toLowerCase(); }) : null;
}
export function cmp(a, op, b) {
  const na = Number(a), nb = Number(b), numeric = a !== "" && b !== "" && !isNaN(na) && !isNaN(nb);
  switch (op) {
    case "==": return numeric ? na === nb : String(a) === String(b);
    case "!=": return numeric ? na !== nb : String(a) !== String(b);
    case ">": return numeric ? na > nb : String(a) > String(b);
    case "<": return numeric ? na < nb : String(a) < String(b);
    case ">=": return numeric ? na >= nb : String(a) >= String(b);
    case "<=": return numeric ? na <= nb : String(a) <= String(b);
    case "contains": return String(a).toLowerCase().indexOf(String(b).toLowerCase()) !== -1;
  }
  return false;
}

// ---- http ----------------------------------------------------------------------------------------------------------
export async function http(ctx, url, method, body, jsonPath, saveAs) {
  try {
    const res = await fetch(url, { method: method, headers: { "Content-Type": "application/json" }, body: method === "GET" || !body ? undefined : body });
    const txt = await res.text();
    let val = txt;
    try {
      val = JSON.parse(txt);
      if (jsonPath) for (const k of jsonPath.split(".")) { if (val === undefined || val === null) break; val = val[k]; }
    } catch (e) {}
    ctx.tmp[saveAs] = typeof val === "object" ? JSON.stringify(val) : val;
  } catch (e) { ctx.tmp[saveAs] = ""; }
}

// ---- context: one shape for slash commands, prefix commands and events -----------------------------------------------
function strip(p) {
  const q = Object.assign({}, p);
  if (q.flags) { q.flags = q.flags & ~64; if (!q.flags) delete q.flags; }
  return q;
}
function attach(ctx) {
  ctx.target = async function (name) {
    if (!name) return ctx.member;
    if (ctx.ids[name] && ctx.guild) return ctx.guild.members.fetch(ctx.ids[name]).catch(function () { return null; });
    if (ctx.kind === "message") { const m = ctx.raw.mentions.members; return m && m.first() ? m.first() : null; }
    return null;
  };
  ctx.send = async function (payload, channelId) {
    if (channelId && ctx.guild) {
      const ch = await ctx.guild.channels.fetch(channelId);
      return ch.send(strip(payload));
    }
    if (ctx.kind === "interaction") {
      const i = ctx.raw;
      if (i.replied || i.deferred) return i.followUp(payload);
      return i.reply(payload);
    }
    if (ctx.kind === "message") {
      if (!ctx.replied) { ctx.replied = true; ctx.last = await ctx.raw.reply(strip(payload)); return ctx.last; }
      ctx.last = await ctx.raw.channel.send(strip(payload));
      return ctx.last;
    }
    const ch = ctx.guild && ctx.guild.systemChannel;
    if (ch) return ch.send(strip(payload));
  };
  ctx.edit = async function (payload) {
    if (ctx.kind === "interaction") {
      const i = ctx.raw;
      if (i.isMessageComponent && i.isMessageComponent() && !i.replied && !i.deferred) return i.update(payload);
      if (i.replied || i.deferred) return i.editReply(payload);
      return i.reply(payload);
    }
    if (ctx.last) return ctx.last.edit(strip(payload));
  };
  return ctx;
}
function base(o) { return attach(Object.assign({ opts: {}, ids: {}, tmp: {}, replied: false }, o)); }
function mention(type, id) { return type === "user" ? "<@" + id + ">" : type === "role" ? "<@&" + id + ">" : type === "channel" ? "<#" + id + ">" : id; }

export function fromInteraction(i, defs) {
  const ctx = base({ kind: "interaction", raw: i, user: i.user, member: i.member, guild: i.guild, channel: i.channel });
  for (const d of defs || []) {
    const o = i.options && i.options.get ? i.options.get(d.name) : null;
    if (!o) continue;
    ctx.ids[d.name] = o.value;
    ctx.opts[d.name] = mention(d.type, o.value);
  }
  return ctx;
}
export function fromMessage(m, defs, args) {
  const ctx = base({ kind: "message", raw: m, user: m.author, member: m.member, guild: m.guild, channel: m.channel });
  (defs || []).forEach(function (d, idx) {
    const raw = args[idx];
    if (raw === undefined) return;
    const id = (raw.match(/\d{5,}/) || [null])[0];
    if (d.type === "user" || d.type === "role" || d.type === "channel") { if (id) { ctx.ids[d.name] = id; ctx.opts[d.name] = mention(d.type, id); } }
    else ctx.opts[d.name] = raw;
  });
  return ctx;
}
export function fromMember(member) {
  return base({ kind: "member", raw: member, user: member.user, member: member, guild: member.guild, channel: member.guild.systemChannel });
}
export async function finish(ctx) {
  if (ctx.kind === "interaction" && !ctx.raw.replied && !ctx.raw.deferred) {
    try { await ctx.raw.reply({ content: "Done.", flags: 64 }); } catch (e) {}
  }
}
"""

    // ===================================================================================================== Python

    private val PY_MAIN = """import importlib.util
import asyncio
import os
import sys

import discord
from dotenv import load_dotenv

ROOT = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, ROOT)
load_dotenv(os.path.join(ROOT, ".env"))

import bf_runtime as rt

CONFIG = rt.config()
PREFIX = os.getenv("PREFIX") or CONFIG.get("prefix") or "!"

intents = discord.Intents.default()
intents.members = True
intents.message_content = True
client = discord.Client(intents=intents)
rt.client = client
rt.load_designs()


# Every file in these folders is one feature. Add a file and it is picked up on the next start.
def load(folder):
    mods = []
    path = os.path.join(ROOT, folder)
    if not os.path.isdir(path):
        return mods
    for name in sorted(os.listdir(path)):
        if not name.endswith(".py") or name.startswith("_"):
            continue
        spec = importlib.util.spec_from_file_location(folder + "_" + name[:-3].replace("-", "_"), os.path.join(path, name))
        mod = importlib.util.module_from_spec(spec)
        try:
            spec.loader.exec_module(mod)
            mods.append(mod)
        except Exception as e:
            print("Could not load " + folder + "/" + name + ": " + str(e))
    return mods


slash = {m.DATA["name"]: m for m in load("commands") if hasattr(m, "DATA")}
prefix_cmds = {m.NAME: m for m in load("prefix") if hasattr(m, "NAME")}
events = [m for m in load("events") if hasattr(m, "EVENT")]


@client.event
async def on_ready():
    print("Logged in as " + str(client.user))
    await rt.apply_presence(client)
    asyncio.get_event_loop().create_task(rt.watch_presence(client))
    try:
        body = [m.DATA for m in slash.values()]
        guild = os.getenv("GUILD_ID")
        if guild:
            await client.http.bulk_upsert_guild_commands(client.application_id, int(guild), body)
        else:
            await client.http.bulk_upsert_global_commands(client.application_id, body)
        print("Registered " + str(len(body)) + " slash command(s)")
    except Exception as e:
        print("Could not register slash commands: " + str(e))


@client.event
async def on_interaction(i):
    try:
        if i.type == discord.InteractionType.application_command:
            cmd = slash.get(i.data.get("name"))
            if not cmd:
                return
            ctx = rt.from_interaction(i, getattr(cmd, "OPTIONS", []))
            await cmd.run(ctx)
            await rt.finish(ctx)
        elif i.type == discord.InteractionType.component:
            cid = i.data.get("custom_id")
            for ev in events:
                if ev.EVENT == "component" and (not ev.CUSTOM_ID or ev.CUSTOM_ID == cid):
                    ctx = rt.from_interaction(i, [])
                    await ev.run(ctx)
                    await rt.finish(ctx)
    except Exception as e:
        print("Command failed: " + repr(e))
        try:
            await rt.Ctx("interaction", i, i.user, i.user, i.guild, i.channel).send({"content": "Something went wrong.", "flags": 64})
        except Exception:
            pass


@client.event
async def on_message(m):
    if m.author.bot or not m.guild:
        return
    try:
        if m.content.startswith(PREFIX):
            parts = m.content[len(PREFIX):].strip().split()
            name = parts.pop(0).lower() if parts else ""
            cmd = prefix_cmds.get(name)
            if cmd:
                await cmd.run(rt.from_message(m, getattr(cmd, "OPTIONS", []), parts))
                return
        for ev in events:
            if ev.EVENT == "message":
                await ev.run(rt.from_message(m, [], []))
    except Exception as e:
        print("Message handler failed: " + repr(e))


@client.event
async def on_member_remove(member):
    for ev in events:
        if ev.EVENT == "memberLeave":
            try:
                await ev.run(rt.from_member(member))
            except Exception as e:
                print("Leave handler failed: " + repr(e))


@client.event
async def on_member_join(member):
    for ev in events:
        if ev.EVENT == "memberJoin":
            try:
                await ev.run(rt.from_member(member))
            except Exception as e:
                print("Join handler failed: " + repr(e))


client.run(os.getenv("TOKEN"))
"""

    private val PY_RUNTIME = """# BotForge runtime for discord.py: placeholders, variables, cooldowns and one context shape for slash commands,
# prefix commands and events. BotForge only creates this file when it is missing, so you can edit it freely.
import asyncio
import copy
import datetime
import json
import os
import re
import time

import aiohttp
import discord
from discord.http import Route

ROOT = os.path.dirname(os.path.abspath(__file__))
client = None  # set by main.py


def config():
    try:
        with open(os.path.join(ROOT, "config.json"), encoding="utf-8") as f:
            return json.load(f)
    except Exception:
        return {}


# ---- bot status (presence.json): online status, activity and custom status ---------------------------------------------
async def apply_presence(client):
    try:
        with open(os.path.join(ROOT, "presence.json"), encoding="utf-8") as f:
            p = json.load(f)
    except FileNotFoundError:
        p = {}
    except Exception:
        return
    types = {"playing": 0, "streaming": 1, "listening": 2, "watching": 3, "competing": 5}
    a = p.get("activity") or {}
    activities = []
    if a.get("type") in types and a.get("name"):
        act = {"name": a["name"], "type": types[a["type"]]}
        if a["type"] == "streaming":
            act["url"] = a.get("url") or "https://twitch.tv/discord"
        activities.append(act)
    if p.get("customStatus"):
        activities.append({"name": "Custom Status", "type": 4, "state": p["customStatus"]})
    status = p.get("status", "online")
    try:
        await client.ws.send_as_json({"op": 3, "d": {"since": None, "activities": activities, "status": status, "afk": False}})
    except Exception as e:
        print("Could not set status: " + str(e))


_watching = False


async def watch_presence(client):
    # Re-applies presence.json when it changes (for example after a GitHub sync), no restart needed.
    global _watching
    if _watching:
        return
    _watching = True
    path = os.path.join(ROOT, "presence.json")

    def stamp():
        try:
            return os.stat(path).st_mtime
        except OSError:
            return 0

    last = stamp()
    while True:
        await asyncio.sleep(5)
        now = stamp()
        if now != last:
            last = now
            await apply_presence(client)


# ---- designs (designs/*.json): embeds and Components v2 layouts made in the Studio ---------------------------------
_designs = {}


def load_designs():
    folder = os.path.join(ROOT, "designs")
    if not os.path.isdir(folder):
        return
    for name in os.listdir(folder):
        if not name.endswith(".json"):
            continue
        try:
            with open(os.path.join(folder, name), encoding="utf-8") as f:
                data = json.load(f)
            _designs[str(data["botforge"]["id"])] = data["payload"]
        except Exception as e:
            print("design " + name + " skipped: " + str(e))


def design(design_id, ephemeral=False):
    payload = copy.deepcopy(_designs.get(str(design_id), {"content": "(design not found)"}))
    if ephemeral:
        payload["flags"] = payload.get("flags", 0) | 64
    return payload


# ---- tiny key-value storage (data.json) ------------------------------------------------------------------------------
_FILE = os.path.join(ROOT, "data.json")
_db = {"global": {}, "users": {}}
try:
    with open(_FILE, encoding="utf-8") as _f:
        _db.update(json.load(_f))
except Exception:
    pass


def _save():
    try:
        with open(_FILE, "w", encoding="utf-8") as f:
            json.dump(_db, f, indent=2)
    except Exception:
        pass


class _Vars:
    def get(self, scope, name, uid=None):
        bag = _db["global"] if scope == "global" else _db["users"].get(str(uid), {})
        return bag.get(name, 0)

    def set(self, scope, name, uid, value):
        if scope == "global":
            _db["global"][name] = value
        else:
            _db["users"].setdefault(str(uid), {})[name] = value
        _save()


vars = _Vars()


def num(x):
    try:
        n = float(x)
    except Exception:
        return 0
    return int(n) if n == int(n) else n


def coerce(x):
    try:
        n = float(x)
        return int(n) if n == int(n) else n
    except Exception:
        return x


# ---- cooldowns --------------------------------------------------------------------------------------------------------
_cooldowns = {}


def cooldown(key, uid, seconds):
    k = str(key) + ":" + str(uid)
    now = time.time()
    until = _cooldowns.get(k, 0)
    if until > now:
        return int(until - now) + 1
    _cooldowns[k] = now + seconds
    return 0


# ---- placeholders: {user} {username} {server} {channel} {members} {opt.x} {var.x} {gvar.x} {tmp.x} ----------------------
def _lookup(ctx, key, sub):
    key = key.lower()
    if key == "user":
        return "<@" + str(ctx.user.id) + ">" if ctx.user else ""
    if key == "username":
        return ctx.user.name if ctx.user else ""
    if key == "server":
        return ctx.guild.name if ctx.guild else ""
    if key == "channel":
        return "<#" + str(ctx.channel.id) + ">" if ctx.channel else ""
    if key == "members":
        return str(ctx.guild.member_count) if ctx.guild else ""
    if key == "opt":
        return str(ctx.opts.get(sub, ""))
    if key == "var":
        return str(vars.get("user", sub, ctx.user.id if ctx.user else None))
    if key == "gvar":
        return str(vars.get("global", sub))
    if key == "tmp":
        return str(ctx.tmp.get(sub, ""))
    return None


_PLACEHOLDER = re.compile(r"\{([A-Za-z]+)(?:\.([\w-]+))?\}")


def fmt(ctx, text):
    def sub(m):
        r = _lookup(ctx, m.group(1), m.group(2))
        return m.group(0) if r is None else r
    return _PLACEHOLDER.sub(sub, str(text))


def fmt_deep(ctx, v):
    if isinstance(v, str):
        return fmt(ctx, v)
    if isinstance(v, list):
        return [fmt_deep(ctx, x) for x in v]
    if isinstance(v, dict):
        return {k: fmt_deep(ctx, x) for k, x in v.items()}
    return v


# ---- checks -------------------------------------------------------------------------------------------------------------
def has_perm(ctx, name):
    if not ctx.member:
        return False
    snake = re.sub(r"(?<!^)(?=[A-Z])", "_", name).lower()
    return bool(getattr(ctx.member.guild_permissions, snake, False))


def has_role(ctx, role):
    if not ctx.member:
        return False
    return any(str(r.id) == str(role) or r.name.lower() == str(role).lower() for r in ctx.member.roles)


def find_role(ctx, role):
    if not ctx.guild:
        return None
    for r in ctx.guild.roles:
        if str(r.id) == str(role) or r.name.lower() == str(role).lower():
            return r
    return None


def cmp(a, op, b):
    try:
        na, nb = float(a), float(b)
        numeric = str(a) != "" and str(b) != ""
    except Exception:
        numeric = False
    if op == "contains":
        return str(b).lower() in str(a).lower()
    x, y = (na, nb) if numeric else (str(a), str(b))
    if op == "==":
        return x == y
    if op == "!=":
        return x != y
    if op == ">":
        return x > y
    if op == "<":
        return x < y
    if op == ">=":
        return x >= y
    if op == "<=":
        return x <= y
    return False


# ---- http -----------------------------------------------------------------------------------------------------------------
async def http(ctx, url, method, body, json_path, save_as):
    try:
        async with aiohttp.ClientSession() as s:
            data = None if method == "GET" or not body else body
            async with s.request(method, url, data=data, headers={"Content-Type": "application/json"}) as r:
                txt = await r.text()
        val = txt
        try:
            val = json.loads(txt)
            if json_path:
                for k in json_path.split("."):
                    if val is None:
                        break
                    if isinstance(val, list):
                        val = val[int(k)] if k.isdigit() and int(k) < len(val) else None
                    elif isinstance(val, dict):
                        val = val.get(k)
                    else:
                        val = None
        except Exception:
            pass
        ctx.tmp[save_as] = json.dumps(val) if isinstance(val, (dict, list)) else ("" if val is None else val)
    except Exception:
        ctx.tmp[save_as] = ""


# ---- member actions -------------------------------------------------------------------------------------------------------
async def dm(ctx, text):
    try:
        await ctx.user.send(text)
    except Exception:
        pass


async def add_role(ctx, target, role):
    t = await ctx.target(target)
    r = find_role(ctx, role)
    if t and r:
        await t.add_roles(r)


async def remove_role(ctx, target, role):
    t = await ctx.target(target)
    r = find_role(ctx, role)
    if t and r:
        await t.remove_roles(r)


async def kick(ctx, target, reason):
    t = await ctx.target(target)
    if t:
        await t.kick(reason=reason)


async def ban(ctx, target, reason):
    t = await ctx.target(target)
    if t:
        await t.ban(reason=reason)


async def timeout(ctx, target, minutes, reason):
    t = await ctx.target(target)
    if t:
        await t.timeout(datetime.timedelta(minutes=minutes), reason=reason)


# ---- context: one shape for slash commands, prefix commands and events -----------------------------------------------------
def _strip(p):
    q = dict(p)
    if q.get("flags"):
        q["flags"] = q["flags"] & ~64
        if not q["flags"]:
            del q["flags"]
    return q


def _mention(kind, value):
    if kind == "user":
        return "<@" + str(value) + ">"
    if kind == "role":
        return "<@&" + str(value) + ">"
    if kind == "channel":
        return "<#" + str(value) + ">"
    return str(value)


class Ctx:
    def __init__(self, kind, raw, user, member, guild, channel):
        self.kind = kind
        self.raw = raw
        self.user = user
        self.member = member
        self.guild = guild
        self.channel = channel
        self.opts = {}
        self.ids = {}
        self.tmp = {}
        self.replied = False
        self.last = None

    async def target(self, name):
        if not name:
            return self.member
        uid = self.ids.get(name)
        if uid and self.guild:
            try:
                return self.guild.get_member(int(uid)) or await self.guild.fetch_member(int(uid))
            except Exception:
                return None
        if self.kind == "message" and self.raw.mentions:
            return self.raw.mentions[0]
        return None

    async def _post(self, channel_id, payload):
        return await client.http.request(Route("POST", "/channels/{channel_id}/messages", channel_id=channel_id), json=payload)

    async def send(self, payload, channel_id=None):
        if channel_id and self.guild:
            return await self._post(channel_id, _strip(payload))
        if self.kind == "interaction":
            i = self.raw
            if self.replied:
                return await client.http.request(
                    Route("POST", "/webhooks/{webhook_id}/{webhook_token}", webhook_id=i.application_id, webhook_token=i.token), json=payload)
            self.replied = True
            return await client.http.request(
                Route("POST", "/interactions/{interaction_id}/{interaction_token}/callback", interaction_id=i.id, interaction_token=i.token),
                json={"type": 4, "data": payload})
        if self.kind == "message":
            body = _strip(payload)
            if not self.replied:
                body["message_reference"] = {"message_id": str(self.raw.id), "fail_if_not_exists": False}
                self.replied = True
            self.last = await self._post(self.raw.channel.id, body)
            return self.last
        ch = self.guild.system_channel if self.guild else None
        if ch:
            return await self._post(ch.id, _strip(payload))

    async def edit(self, payload):
        if self.kind == "interaction":
            i = self.raw
            if self.replied:
                return await client.http.request(
                    Route("PATCH", "/webhooks/{webhook_id}/{webhook_token}/messages/@original", webhook_id=i.application_id, webhook_token=i.token), json=payload)
            if i.type == discord.InteractionType.component:
                self.replied = True
                return await client.http.request(
                    Route("POST", "/interactions/{interaction_id}/{interaction_token}/callback", interaction_id=i.id, interaction_token=i.token),
                    json={"type": 7, "data": payload})
            return await self.send(payload)
        if self.last and self.last.get("id"):
            return await client.http.request(
                Route("PATCH", "/channels/{channel_id}/messages/{message_id}", channel_id=self.last["channel_id"], message_id=self.last["id"]),
                json=_strip(payload))


def from_interaction(i, defs):
    guild_user = i.user if i.guild else None
    ctx = Ctx("interaction", i, i.user, guild_user, i.guild, i.channel)
    values = {o.get("name"): o.get("value") for o in (i.data.get("options") or [])}
    for d in defs or []:
        if d["name"] in values:
            ctx.ids[d["name"]] = values[d["name"]]
            ctx.opts[d["name"]] = _mention(d["type"], values[d["name"]])
    return ctx


def from_message(m, defs, args):
    ctx = Ctx("message", m, m.author, m.author, m.guild, m.channel)
    for idx, d in enumerate(defs or []):
        if idx >= len(args):
            break
        raw = args[idx]
        found = re.search(r"\d{5,}", raw)
        if d["type"] in ("user", "role", "channel"):
            if found:
                ctx.ids[d["name"]] = found.group(0)
                ctx.opts[d["name"]] = _mention(d["type"], found.group(0))
        else:
            ctx.opts[d["name"]] = raw
    return ctx


def from_member(member):
    return Ctx("member", member, member, member, member.guild, member.guild.system_channel)


async def finish(ctx):
    if ctx.kind == "interaction" and not ctx.replied:
        try:
            await ctx.send({"content": "Done.", "flags": 64})
        except Exception:
            pass
"""
}
