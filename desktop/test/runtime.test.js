'use strict';
// Android projects: the starter runtimes are read out of Scaffold.kt and run with the golden feature files that CodegenTest
// compares against Codegen's real output.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const { node, python } = require('./helpers');

const APP = path.join(__dirname, '../../app/src');
const scaffold = fs.readFileSync(path.join(APP, 'main/java/com/bloomcode/ide/forge/workspace/Scaffold.kt'), 'utf8').replace(/\r\n/g, '\n');
const template = (name) => scaffold.match(new RegExp(`private val ${name} = """([\\s\\S]*?)"""\\n`))[1];
const golden = (lang, name) => fs.readFileSync(path.join(APP, `test/resources/golden/${lang}/${name}.${lang}`), 'utf8').replace(/\r\n/g, '\n');
const FOLDER = { warn: 'commands', tidy: 'prefix', nodesign: 'prefix', leave: 'events', xp: 'events' };

// Keep in step with Scaffold.toJs, which derives the JavaScript project from the TypeScript templates.
function toJs(ts) {
  let t = ts.replace('// @ts-nocheck\n', '')
    .replace(/^import \* as (\w+) from "([^"]+)";/gm, 'const $1 = require("$2");')
    .replace(/^import \{ ([^}]+) \} from "([^"]+)";/gm, 'const { $1 } = require("$2");')
    .replace(/^import "([^"]+)";/gm, 'require("$1");');
  for (const a of [': any[]', ': any', ': string', ' as string']) t = t.replaceAll(a, '');
  const names = [...t.matchAll(/^export (?:async )?(?:function|const) (\w+)/gm)].map(m => m[1]);
  t = t.replace(/export (async function|function|const) /g, '$1 ');
  if (names.length) t += '\nmodule.exports = { ' + names.join(', ') + ' };\n';
  return t.replace('export default {', 'module.exports = {');
}

function check(r) {
  const out = JSON.stringify(r.sent);
  assert.match(out, /"(Heads|Tails)"/, 'random reply');
  assert.ok(out.includes('Warned <@42>'), 'slash command finished after Wait');
  assert.ok(out.includes('Div left Srv'), 'On Member Leave');
  assert.deepStrictEqual(r.data.users['42'], { warnings: 1 }, 'Set variable writes to the target option');
  assert.deepStrictEqual(r.data.users['7'], { xp: 10 }, 'XP counts each ordinary message');
  assert.deepStrictEqual(r.message, ['react 👍', 'delete'], 'React then Delete message');
}

test('Android JavaScript project runs the new triggers and steps', () => {
  const files = { 'src/index.js': toJs(template('TS_INDEX')), 'src/lib/runtime.js': toJs(template('TS_RUNTIME')), 'config.json': '{"prefix":"!"}' };
  for (const [name, dir] of Object.entries(FOLDER)) files[`src/${dir}/${name}.js`] = toJs(golden('ts', name));
  check(node(files, `
const fs = require('fs');
require('./src/index.js');
(async () => {
  const c = global.client, sent = global.sent, message = [];
  const guild = { name: 'Srv', systemChannel: null, channels: { fetch: async (id) => require('discord.js').channel(id) } };
  const user = { id: '7', username: 'Div' };
  await c.emit('InteractionCreate', { isChatInputCommand: () => true, commandName: 'warn', user, member: {}, guild, channel: { id: '5' },
    options: { get: (n) => (n === 'user' ? { value: '42' } : null) }, replied: false, deferred: false,
    reply: async function (m) { this.replied = true; sent.push(['reply', m]); }, followUp: async (m) => sent.push(['followUp', m]) });
  const say = (content) => ({ content, author: user, member: {}, guild, channel: require('discord.js').channel('chat'),
    react: async (e) => message.push('react ' + e), delete: async () => message.push('delete'), reply: async (m) => sent.push(['reply', m]) });
  for (const t of ['one', 'two', '!tidy']) await c.emit('MessageCreate', say(t));
  await c.emit('GuildMemberRemove', { user, guild });
  await new Promise((r) => setTimeout(r, 500)); // data.json is written after a short delay
  console.log(JSON.stringify({ sent, message, data: JSON.parse(fs.readFileSync('data.json', 'utf8')) }));
  process.exit(0);
})();`));
});

test('Android Python project runs the new triggers and steps', () => {
  const files = { 'main.py': template('PY_MAIN'), 'bf_runtime.py': template('PY_RUNTIME'), 'config.json': '{"prefix":"!"}' };
  for (const [name, dir] of Object.entries(FOLDER)) files[`${dir}/${name}.py`] = golden('py', name);
  check(python(files, `
import asyncio, json, types, discord
import main

async def run():
    c = discord.CLIENTS[0]
    message = []
    guild = types.SimpleNamespace(name="Srv", system_channel=None, member_count=1)
    user = types.SimpleNamespace(id=7, name="Div", bot=False)
    channel = types.SimpleNamespace(id=5)
    await c.handlers["on_interaction"](types.SimpleNamespace(type=2, data={"name": "warn", "options": [{"name": "user", "value": "42"}]},
        user=user, guild=guild, channel=channel, id=1, application_id=2, token="t"))
    async def react(e):
        message.append("react " + e)
    async def delete():
        message.append("delete")
    for text in ("one", "two", "!tidy"):
        await c.handlers["on_message"](types.SimpleNamespace(content=text, author=user, guild=guild, channel=channel, id=3, mentions=[], add_reaction=react, delete=delete))
    await c.handlers["on_member_remove"](types.SimpleNamespace(id=7, name="Div", guild=guild))
    with open("data.json", encoding="utf-8") as f:
        print(json.dumps({"sent": discord.SENT, "message": message, "data": json.load(f)}))

asyncio.run(run())`));
});

test('a missing design still gives valid Python', () => {
  python({ 'f.py': golden('py', 'nodesign') }, 'import ast\nast.parse(open("f.py", encoding="utf-8").read())\nprint("{}")');
});
