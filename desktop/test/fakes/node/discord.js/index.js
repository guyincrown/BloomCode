'use strict';
// Just enough of discord.js v14 to load a generated bot and fire events at it. Every outgoing call lands in global.sent.
const sent = global.sent = global.sent || [];
const channel = (id) => ({ id, send: async (m) => { sent.push(['send', id, m]); return { edit: async (e) => sent.push(['edit', e]) }; } });
class Client {
  constructor(o) {
    this.options = o; this.handlers = {}; global.client = this;
    this.user = { id: '1', tag: 'Bot#1', setPresence() {} };
    this.application = { commands: { set: async (c) => sent.push(['commands', c]) } };
    this.channels = { fetch: async (id) => channel(id) };
  }
  on(e, f) { (this.handlers[e] = this.handlers[e] || []).push(f); return this; }
  once(e, f) { return this.on(e, f); }
  login() {}
  async emit(e, ...a) { for (const f of this.handlers[e] || []) await f(...a); }
}
const names = new Proxy({}, { get: (_t, k) => k });
class REST { setToken() { return this; } async put(route, o) { sent.push(['commands', o.body]); } }
module.exports = { Client, REST, Routes: { applicationCommands: () => '', applicationGuildCommands: () => '' },
  Events: names, GatewayIntentBits: names, Partials: names, PermissionFlagsBits: names, channel };
