'use strict';
// Desktop and iOS generators: every flow kind and step, generated then actually run against fake libraries.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const { generate } = require('../forge-gen');
const { generatePy } = require('../forge-gen-py');
const { node, python } = require('./helpers');

const CH = '123456789012345678';
const ROLE = '222222222222222222';
const msg = (text, extra) => ({ type: 'message', text, ...extra });
const flows = [
  { kind: 'slash', name: 'all', steps: [msg('hi {user} of {server}'), { type: 'embed', title: 'T', text: 'D' }, { type: 'card', title: 'C', text: 'B' },
    { type: 'wait', text: '1' }, { type: 'role', text: ROLE }, { type: 'button', id: 'abcd1234', title: 'Go', text: 'Press', reply: 'ok {user}' }, msg('gated', { ifRole: ROLE })] },
  { kind: 'slash', name: 'empty', steps: [] },
  { kind: 'prefix', name: '!ping', steps: [msg('pong "quoted" \\ {not} \n next')] },
  { kind: 'contains', name: 'Hello', steps: [msg('heard')] },
  { kind: 'join', name: '', channel: CH, steps: [msg('welcome {user}')] },
  { kind: 'leave', name: '', channel: CH, steps: [msg('bye {user} from {server}'), { type: 'wait', text: '1' }, msg('after wait')] },
];

const JS_DRIVE = `
require('./bot.js');
(async () => {
  const roles = [];
  const member = { user: { id: '7' }, guild: { name: 'Srv' }, roles: { cache: new Set(), add: async (r) => roles.push(r) } };
  const c = global.client;
  await c.emit('ClientReady');
  const i = (o) => ({ member, replied: false, isChatInputCommand: () => false, isButton: () => false, deferReply: async () => {},
    editReply: async (m) => global.sent.push(['editReply', m]), followUp: async (m) => global.sent.push(['followUp', m]), reply: async (m) => global.sent.push(['reply', m]), ...o });
  await c.emit('InteractionCreate', i({ isChatInputCommand: () => true, commandName: 'all' }));
  await c.emit('InteractionCreate', i({ isChatInputCommand: () => true, commandName: 'empty' }));
  await c.emit('InteractionCreate', i({ isButton: () => true, customId: 'bf:abcd1234' }));
  for (const content of ['!ping', 'well HELLO there']) await c.emit('MessageCreate', { content, author: {}, member, channel: require('discord.js').channel('chat') });
  await c.emit('GuildMemberAdd', member);
  await c.emit('GuildMemberRemove', member);
  console.log(JSON.stringify({ sent: global.sent, roles, intents: c.options.intents }));
})();`;

const PY_DRIVE = `
import asyncio, json, types, discord
import bot

async def main():
    c = discord.CLIENTS[0]
    roles = []
    async def add_roles(r):
        roles.append(str(r.id))
    async def nothing(*a, **k):
        pass
    member = types.SimpleNamespace(bot=False, mention="<@7>", guild=types.SimpleNamespace(name="Srv"), roles=[], add_roles=add_roles)
    async def record(content=None, **kw):
        discord.SENT.append(("followup", content if content is not None else sorted(kw)))
    for name in ("all", "empty"):
        it = types.SimpleNamespace(user=member, response=types.SimpleNamespace(defer=nothing), followup=types.SimpleNamespace(send=record))
        await c.commands[name](it)
    async def reply(content, ephemeral=False):
        discord.SENT.append(("reply", content))
    await c.handlers["on_interaction"](types.SimpleNamespace(data={"custom_id": "bf:abcd1234"}, user=member, response=types.SimpleNamespace(send_message=reply)))
    for content in ("!ping", "well HELLO there"):
        await c.handlers["on_message"](types.SimpleNamespace(content=content, author=member, channel=discord.Channel("chat")))
    await c.handlers["on_member_join"](member)
    await c.handlers["on_member_remove"](member)
    print(json.dumps({"sent": discord.SENT, "roles": roles}))

asyncio.run(main())`;

const texts = (sent) => JSON.stringify(sent);
function expectAll(r) {
  const out = texts(r.sent);
  for (const s of ['hi <@7> of Srv', 'ok <@7>', 'heard', 'welcome <@7>', 'bye <@7> from Srv', 'after wait']) assert.ok(out.includes(s), 'missing ' + s);
  assert.ok(!out.includes('gated'), '"Only if role" must block a member without the role');
  assert.deepStrictEqual(r.roles, [ROLE]);
  assert.ok(out.includes(JSON.stringify(flows[2].steps[0].text)), 'user text must arrive unchanged');
}

test('discord.js bot runs every flow kind and step', () => {
  const r = node({ 'bot.js': generate(flows) }, JS_DRIVE);
  expectAll(r);
  assert.ok(r.intents.includes('GuildMembers') && r.intents.includes('MessageContent'));
  assert.ok(texts(r.sent).includes('Done'), 'a command with no steps still answers');
});

test('discord.py bot runs every flow kind and step', () => {
  const r = python({ 'bot.py': generatePy(flows) }, PY_DRIVE);
  expectAll(r);
  assert.ok(texts(r.sent).includes('Done'));
});

test('leave-only bot asks for the members intent in both languages', () => {
  const only = [{ kind: 'leave', name: '', channel: CH, steps: [] }];
  assert.match(generate(only), /GatewayIntentBits\.GuildMembers/);
  assert.match(generate(only), /Events\.GuildMemberRemove/);
  assert.match(generatePy(only), /intents\.members = True/);
  assert.match(generatePy(only), /on_member_remove/);
});

test('bad flows are refused', () => {
  assert.throws(() => generate([{ kind: 'leave', channel: CH, name: '', steps: [{ type: 'role', text: ROLE }] }]), /cannot get a role/);
  assert.throws(() => generate([{ kind: 'leave', name: '', steps: [] }]), /channel ID/);
  assert.throws(() => generatePy([{ kind: 'slash', name: 'Bad Name', steps: [] }]), /Slash names/);
});

test('iOS wrapper (JavaScriptCore) gives the same code as desktop', () => {
  const swift = fs.readFileSync(path.join(__dirname, '../../ios/BloomCode/Views/BotForgeView.swift'), 'utf8');
  const wraps = [...swift.matchAll(/evaluateScript\("(var (?:gen|py) = .*?)"\)\n/g)].map(m => m[1].replace(/\\n/g, '\n'));
  assert.strictEqual(wraps.length, 2);
  const src = (n) => fs.readFileSync(path.join(__dirname, '..', n + '.js'), 'utf8');
  const ctx = vm.createContext({ input: JSON.stringify(flows) });
  vm.runInContext(wraps[0].replace('\\(js)', () => src('forge-gen')), ctx);
  vm.runInContext(wraps[1].replace('\\(pyjs)', () => src('forge-gen-py')), ctx);
  assert.strictEqual(vm.runInContext('gen.generate(JSON.parse(input))', ctx), generate(flows));
  assert.strictEqual(vm.runInContext('py.generatePy(JSON.parse(input))', ctx), generatePy(flows));
});
