'use strict';
// Core: DOM helper, icons, settings/theme, dialogs, languages, templates. Everything hangs off window.B.
const B = window.B = { call: (...a) => window.bloom.call(...a), listeners: {} };

/* ---------- DOM ---------- */
function h(tag, attrs, ...kids) {
  const el = document.createElement(tag);
  if (attrs) for (const [k, v] of Object.entries(attrs)) {
    if (v === false || v == null) continue;
    if (k === 'class') el.className = v;
    else if (k === 'style' && typeof v === 'object') Object.assign(el.style, v);
    else if (k.startsWith('on') && typeof v === 'function') el.addEventListener(k.slice(2).toLowerCase(), v);
    else if (k === 'html') el.innerHTML = v;
    else el.setAttribute(k, v === true ? '' : v);
  }
  for (const kid of kids.flat(Infinity)) { if (kid == null || kid === false) continue; el.append(kid.nodeType ? kid : document.createTextNode(String(kid))); }
  return el;
}
B.h = h;
B.clear = (el) => { while (el.firstChild) el.removeChild(el.firstChild); return el; };

/* ---------- icons (24px stroke set) ---------- */
const ICONS = {
  forge: 'M4 5h7v5H4zM13 14h7v5h-7zM7.500 10v6.500H13',
  bot: 'M5 8h14v11H5zM12 8V4M9 13h.01M15 13h.01M9 16h6M2 12v3M22 12v3',
  folder: 'M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z',
  code: 'M8 7l-5 5 5 5M16 7l5 5-5 5M14 4l-4 16',
  terminal: 'M4 6l6 6-6 6M12 19h8',
  git: 'M6 3v12M18 9a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM6 21a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM18 9a9 9 0 0 1-9 9',
  hub: 'M12 9.5V4.5M9.9 13.4L5.6 15.8M14.1 13.4l4.3 2.4M12 12m-2.5 0a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0-5 0M12 3m-1.5 0a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0-3 0M4.5 17m-1.5 0a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0-3 0M19.5 17m-1.5 0a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0-3 0',
  settings: 'M4 21v-7M4 10V3M12 21v-9M12 8V3M20 21v-5M20 12V3M1 14h6M9 8h6M17 16h6',
  plus: 'M12 5v14M5 12h14', x: 'M18 6L6 18M6 6l12 12', check: 'M20 6L9 17l-5-5',
  trash: 'M3 6h18M8 6V4h8v2M19 6l-1 14H6L5 6M10 11v6M14 11v6',
  edit: 'M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4z', play: 'M6 4l14 8-14 8z',
  search: 'M11 11m-7 0a7 7 0 1 0 14 0a7 7 0 1 0-14 0M21 21l-4.3-4.3',
  refresh: 'M21 12a9 9 0 1 1-3-6.7L21 8M21 3v5h-5', back: 'M15 18l-6-6 6-6', right: 'M9 18l6-6-6-6', down: 'M6 9l6 6 6-6',
  file: 'M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8zM14 3v5h5', filePlus: 'M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8zM14 3v5h5M12 12v6M9 15h6',
  folderPlus: 'M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zM12 11v6M9 14h6',
  download: 'M12 3v12M7 10l5 5 5-5M5 21h14', upload: 'M12 15V3M7 8l5-5 5 5M5 21h14',
  more: 'M5 12h.01M12 12h.01M19 12h.01', lock: 'M5 11h14v10H5zM8 11V7a4 4 0 0 1 8 0v4',
  user: 'M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2M12 11m-4 0a4 4 0 1 0 8 0a4 4 0 1 0-8 0',
  globe: 'M12 12m-9 0a9 9 0 1 0 18 0a9 9 0 1 0-18 0M3 12h18M12 3a14 14 0 0 1 0 18M12 3a14 14 0 0 0 0 18',
  tag: 'M20.6 13.4l-7.2 7.2a2 2 0 0 1-2.8 0L3 13V3h10l7.6 7.6a2 2 0 0 1 0 2.8zM7.5 7.5h.01',
  copy: 'M9 9h11v11H9zM5 15H4V4h11v1', external: 'M14 4h6v6M20 4l-9 9M18 14v6H4V6h6',
  save: 'M5 3h12l4 4v14H5zM8 3v6h8V3M8 21v-7h8v7', sparkles: 'M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8z',
  stop: 'M6 6h12v12H6z', eye: 'M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12zM12 12m-3 0a3 3 0 1 0 6 0a3 3 0 1 0-6 0',
  bot: 'M5 8h14v11H5zM12 4v4M9 13h.01M15 13h.01M3 13v2M21 13v2', server: 'M4 4h16v6H4zM4 14h16v6H4zM8 7h.01M8 17h.01',
  zap: 'M13 2L4 14h7l-1 8 9-12h-7z', undo: 'M9 14L4 9l5-5M4 9h11a5 5 0 0 1 0 10h-3', redo: 'M15 14l5-5-5-5M20 9H9a5 5 0 0 0 0 10h3',
  split: 'M12 3v18M3 5h6v14H3zM15 5h6v14h-6z', alert: 'M12 9v4M12 17h.01M10.3 3.9L1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z',
  star: 'M12 2l3.1 6.3 6.9 1-5 4.9 1.2 6.8-6.2-3.3-6.2 3.3L7 14.2 2 9.3l6.9-1z', branch: 'M6 3v12M18 9a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM6 21a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM18 9a9 9 0 0 1-9 9',
  clock: 'M12 12m-9 0a9 9 0 1 0 18 0a9 9 0 1 0-18 0M12 7v5l3 2', info: 'M12 12m-9 0a9 9 0 1 0 18 0a9 9 0 1 0-18 0M12 16v-4M12 8h.01',
  play2: 'M12 12m-9 0a9 9 0 1 0 18 0a9 9 0 1 0-18 0M10 8l6 4-6 4z', login: 'M15 3h4a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-4M10 17l5-5-5-5M15 12H3',
  logout: 'M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4M16 17l5-5-5-5M21 12H9',
};
B.icon = (name, cls) => {
  const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  s.setAttribute('viewBox', '0 0 24 24'); s.setAttribute('class', 'svg' + (cls ? ' ' + cls : ''));
  const p = document.createElementNS('http://www.w3.org/2000/svg', 'path'); p.setAttribute('d', ICONS[name] || ICONS.file); s.appendChild(p);
  return s;
};

/* ---------- languages (editor/Language.kt) ---------- */
B.LANGS = [
  { id: 'html', label: 'HTML', ext: ['html', 'htm'], run: 'Preview only', rpc: 'html', badge: 'HT', color: '#E44D26', monaco: 'html' },
  { id: 'css', label: 'CSS', ext: ['css'], run: 'No runtime', rpc: 'css', badge: 'CS', color: '#2965F1', monaco: 'css' },
  { id: 'javascript', label: 'JavaScript', ext: ['js', 'mjs', 'cjs', 'jsx'], run: 'Runs with Node', rpc: 'javascript', badge: 'JS', color: '#F0DB4F', fg: '#1a1a1a', monaco: 'javascript' },
  { id: 'typescript', label: 'TypeScript', ext: ['ts', 'tsx', 'mts', 'cts'], run: 'No runtime', rpc: 'typescript', badge: 'TS', color: '#3178C6', monaco: 'typescript' },
  { id: 'python', label: 'Python', ext: ['py', 'pyw'], run: 'Runs with Python', rpc: 'python', badge: 'PY', color: '#3776AB', monaco: 'python' },
  { id: 'java', label: 'Java', ext: ['java'], run: 'No runtime', rpc: 'java', badge: 'JV', color: '#E76F00', monaco: 'java' },
  { id: 'c', label: 'C', ext: ['c', 'h'], run: 'No runtime', rpc: 'c', badge: 'C', color: '#5C6BC0', monaco: 'c' },
  { id: 'cpp', label: 'C++', ext: ['cpp', 'cc', 'cxx', 'hpp', 'hh', 'hxx'], run: 'No runtime', rpc: 'cpp', badge: 'C+', color: '#00599C', monaco: 'cpp' },
  { id: 'kotlin', label: 'Kotlin', ext: ['kt', 'kts'], run: 'No runtime', rpc: 'kotlin', badge: 'KT', color: '#7F52FF', monaco: 'kotlin' },
  { id: 'json', label: 'JSON', ext: ['json', 'jsonc'], run: 'No runtime', rpc: 'json', badge: '{}', color: '#6B7280', monaco: 'json' },
  { id: 'markdown', label: 'Markdown', ext: ['md', 'markdown'], run: 'No runtime', rpc: 'markdown', badge: 'MD', color: '#4B5563', monaco: 'markdown' },
  { id: 'plain', label: 'Plain text', ext: [], run: 'No runtime', rpc: null, badge: 'TXT', color: '#52525B', monaco: 'plaintext' },
];
B.langOf = (name) => {
  const l = name.toLowerCase();
  if (l === 'dockerfile' || l === '.gitignore' || l === '.env') return B.LANGS[B.LANGS.length - 1];
  const ext = l.includes('.') ? l.split('.').pop() : '';
  return B.LANGS.find(x => x.ext.includes(ext)) || B.LANGS[B.LANGS.length - 1];
};
B.langBadge = (lang, size = 36) => h('div', { class: 'badge', style: { width: size + 'px', height: size + 'px', background: lang.color, color: lang.fg || '#fff', fontSize: Math.round(size * 0.36) + 'px' } }, lang.badge);

/* ---------- settings (data/Settings.kt) ---------- */
const DEFAULTS = {
  themeMode: 1, accent: 0, amoled: true, animations: true, fontSize: 14, tabSize: 2, useSpaces: true, lineNumbers: true, wordWrap: false,
  autoIndent: true, autoClose: true, autoSave: false, highlightLine: true, minimap: false, showHiddenFiles: false, gitName: '', gitEmail: '',
  rpc: { enabled: false, privateMode: false, showProject: true, showFile: true, showLanguage: true, showElapsed: true, shareEditing: true, shareTerminal: true, shareBot: true, shareGit: true, shareBuild: true },
  welcomeDone: false, tourDone: false, christmas: true,
};
function loadSettings() {
  try { const s = JSON.parse(localStorage.getItem('bloom.settings') || '{}'); return Object.assign({}, DEFAULTS, s, { rpc: Object.assign({}, DEFAULTS.rpc, s.rpc || {}) }); } catch (e) { return JSON.parse(JSON.stringify(DEFAULTS)); }
}
B.S = loadSettings();
B.saveSettings = () => { try { localStorage.setItem('bloom.settings', JSON.stringify(B.S)); } catch (e) {} };
B.set = (k, v) => { B.S[k] = v; B.saveSettings(); if (['themeMode', 'accent', 'amoled', 'animations', 'christmas'].includes(k)) B.applyTheme(); B.emit('settings', k); };
B.setRpc = (k, v) => { B.S.rpc[k] = v; B.saveSettings(); B.emit('rpc-settings', k); };
B.indentUnit = () => (B.S.useSpaces ? ' '.repeat(B.S.tabSize) : '\t');
B.on = (ev, fn) => { (B.listeners[ev] = B.listeners[ev] || []).push(fn); };
B.emit = (ev, ...a) => (B.listeners[ev] || []).forEach(f => { try { f(...a); } catch (e) { console.error(e); } });

B.ACCENTS = [
  ['Mono', '#E0E0E0', '#111111'], ['Cobalt', '#8FB4FF', '#315FCB'], ['Moss', '#9BD67A', '#3F7D26'], ['Amber', '#F2B35C', '#A8620A'], ['Coral', '#FF8A78', '#C0432F'],
  ['Violet', '#B79CFF', '#6A47D6'], ['Teal', '#5FD3C4', '#0E7C70'], ['Pink', '#FF9EC4', '#C2255C'], ['Sky', '#7CD4FF', '#0B7BB5'],
];
B.isDark = () => B.S.themeMode === 0 ? matchMedia('(prefers-color-scheme: dark)').matches : B.S.themeMode !== 2;
B.applyTheme = () => {
  const dark = B.isDark(), a = B.ACCENTS[Math.min(B.S.accent, B.ACCENTS.length - 1)], accent = B.festive && B.festive() ? (dark ? '#FF6B6B' : '#C1121F') : dark ? a[1] : a[2], black = B.S.amoled;
  const t = dark ? (black ? {
    bg: '#000000', field: '#141416', 'field-focus': '#1e1e21', tile: '#121214', 'tile-high': '#1c1c1f', divider: '#232326', chrome: 'rgba(19,19,19,.95)', container: '#141416', 'editor-bg': '#000000',
  } : {
    bg: '#111113', field: '#1a1a1d', 'field-focus': '#242428', tile: '#18181b', 'tile-high': '#242428', divider: '#2c2c30', chrome: 'rgba(28,28,31,.95)', container: '#1a1a1d', 'editor-bg': '#111113',
  }) : {
    bg: '#ffffff', field: '#f1f1f3', 'field-focus': '#e8e8eb', tile: '#ededef', 'tile-high': '#e3e3e6', divider: '#e2e2e5', chrome: 'rgba(250,250,250,.95)', container: '#f1f1f3', 'editor-bg': '#ffffff',
  };
  const common = dark ? { on: '#ffffff', muted: '#9a9aa0', placeholder: '#77777d', success: '#7fd68a', warning: '#f2b35c', error: '#ff7a70', outline: '#3a3a3e', 'on-accent': '#000000', gutter: '#55555b', 'chrome-line': 'rgba(255,255,255,.06)', scrim: 'rgba(0,0,0,.55)' }
    : { on: '#000000', muted: '#66666c', placeholder: '#8e8e94', success: '#2e7d32', warning: '#a8620a', error: '#b3261e', outline: '#bdbdc2', 'on-accent': '#ffffff', gutter: '#9a9aa0', 'chrome-line': 'rgba(0,0,0,.07)', scrim: 'rgba(0,0,0,.4)' };
  const root = document.documentElement.style;
  for (const [k, v] of Object.entries(Object.assign({}, t, common, { accent }))) root.setProperty('--' + k, v);
  root.setProperty('--selection', accent + '52');
  document.body.classList.toggle('no-anim', !B.S.animations);
  B.window('win:theme', t.bg, common.on);
  B.emit('theme');
};
B.window = (...a) => B.call(...a).catch(() => {});

/* ---------- dialogs ---------- */
const overlay = () => document.getElementById('overlay');
B.modal = (build, { wide = false, dismiss = true } = {}) => new Promise((resolve) => {
  const scrim = h('div', { class: 'scrim' });
  const box = h('div', { class: 'dialog' + (wide ? ' wide' : '') });
  const close = (v) => { scrim.remove(); document.removeEventListener('keydown', onKey, true); resolve(v); };
  const onKey = (e) => { if (e.key === 'Escape' && dismiss) { e.stopPropagation(); close(undefined); } };
  document.addEventListener('keydown', onKey, true);
  scrim.addEventListener('mousedown', (e) => { if (e.target === scrim && dismiss) close(undefined); });
  scrim.append(box); overlay().append(scrim); build(box, close);
});
const acts = (close, ok, label, destructive, extra) => h('div', { class: 'acts' }, extra || null, h('button', { class: 'tb m', onclick: () => close(undefined) }, 'Cancel'), h('button', { class: 'tb' + (destructive ? ' d' : ''), onclick: ok }, label));
B.confirm = (title, text, label = 'OK', destructive = false) => B.modal((box, close) => {
  box.append(h('h2', null, title), h('p', null, text), acts(close, () => close(true), label, destructive));
}).then(v => v === true);
B.prompt = (title, initial = '', { placeholder = 'Name', message, label = 'OK', validate, secret = false } = {}) => B.modal((box, close) => {
  const inp = h('input', { type: secret ? 'password' : 'text', placeholder, value: initial, spellcheck: 'false' });
  const err = h('div', { class: 'err' });
  const field = h('div', { class: 'field' }, inp);
  const submit = () => { const v = inp.value.trim(); const e = validate ? validate(v) : null; if (e) { err.textContent = e; field.classList.add('err'); return; } close(v); };
  inp.addEventListener('keydown', (e) => { if (e.key === 'Enter') submit(); }); inp.addEventListener('input', () => { err.textContent = ''; field.classList.remove('err'); });
  box.append(h('h2', null, title), message ? h('p', null, message) : null, field, err, acts(close, submit, label));
  setTimeout(() => { inp.focus(); inp.select(); }, 30);
}).then(v => (v === undefined ? null : v));
B.toast = (msg) => { const t = document.getElementById('toast'); t.textContent = msg; t.classList.add('show'); clearTimeout(B._tt); B._tt = setTimeout(() => t.classList.remove('show'), 3000); };
B.menu = (x, y, items) => {
  const m = h('div', { class: 'menu' }, items.filter(Boolean).map(it => h('button', { class: it.destructive ? 'd' : '', onclick: () => { cleanup(); it.run(); } }, it.icon ? B.icon(it.icon) : null, it.label)));
  const host = h('div', { style: { position: 'fixed', inset: 0, pointerEvents: 'auto', zIndex: 109 } });
  const cleanup = () => { host.remove(); m.remove(); };
  host.addEventListener('mousedown', cleanup); host.addEventListener('contextmenu', (e) => { e.preventDefault(); cleanup(); });
  document.body.append(host, m);
  const r = m.getBoundingClientRect(); m.style.left = Math.min(x, innerWidth - r.width - 8) + 'px'; m.style.top = Math.min(y, innerHeight - r.height - 8) + 'px';
};
B.err = (e) => B.toast(String((e && e.message) || e).replace(/^Error invoking remote method '[^']+': (Error: )?/, ''));

/* ---------- components ---------- */
B.btn = (label, onclick, { icon, secondary, destructive, small, disabled } = {}) => h('button', { class: 'btn' + (secondary ? ' secondary' : '') + (destructive ? ' destructive' : '') + (small ? ' small' : ''), onclick, disabled: disabled ? true : false }, icon ? B.icon(icon) : null, label);
B.ibtn = (icon, title, onclick, { plain, small, disabled } = {}) => h('button', { class: 'ibtn' + (plain ? ' plain' : '') + (small ? ' sm' : ''), title, onclick, disabled: disabled ? true : false }, B.icon(icon));
B.chip = (label, selected, onclick, icon) => h('button', { class: 'chip' + (selected ? ' sel' : ''), onclick }, icon ? B.icon(icon) : null, label);
B.field = ({ value = '', placeholder = '', icon, secret, multi, oninput, onenter, mono } = {}) => {
  const inp = multi ? h('textarea', { rows: 3, placeholder, spellcheck: 'false' }) : h('input', { type: secret ? 'password' : 'text', placeholder, spellcheck: 'false' });
  inp.value = value; if (oninput) inp.addEventListener('input', () => oninput(inp.value)); if (onenter) inp.addEventListener('keydown', (e) => { if (e.key === 'Enter' && !e.shiftKey) onenter(inp.value); });
  const f = h('label', { class: 'field' + (multi ? ' multi' : '') }, icon ? B.icon(icon) : null, inp); f.input = inp; return f;
};
B.label = (t) => h('div', { class: 'label' }, t);
B.card = (...rows) => h('div', { class: 'card' }, rows);
B.row = (icon, title, subtitle, { onclick, trailing } = {}) => h('div', { class: 'row' + (onclick ? ' click' : ''), onclick }, h('div', { class: 'ico' }, B.icon(icon)), h('div', { class: 'txt' }, h('div', { class: 't' }, title), subtitle ? h('div', { class: 's' }, subtitle) : null), trailing || null);
B.switchEl = (on, onchange, disabled) => { const s = h('div', { class: 'switch' + (on ? ' on' : '') + (disabled ? ' dis' : '') }); s.addEventListener('click', (e) => { e.stopPropagation(); if (disabled) return; on = !on; s.classList.toggle('on', on); onchange(on); }); return s; };
B.switchRow = (icon, title, sub, on, onchange, disabled) => { const sw = B.switchEl(on, onchange, disabled); const r = B.row(icon, title, sub, { onclick: () => sw.click(), trailing: sw }); return r; };
B.empty = (icon, title, text, actionLabel, action) => h('div', { class: 'empty' }, h('div', { class: 'circ' }, B.icon(icon)), h('h2', null, title), h('p', null, text), actionLabel ? B.btn(actionLabel, action) : null);
B.loading = () => h('div', { class: 'empty' }, h('div', { class: 'spinner' }));
B.topbar = (title, { subtitle, onBack, actions = [] } = {}) => h('div', { class: 'topbar' + (onBack ? ' back' : '') },
  onBack ? B.ibtn('back', 'Back', onBack) : h('img', { class: 'logo', src: 'logo.png' }),
  h('div', { class: 'titles' }, h('h1', null, title), subtitle ? h('div', { class: 'sub' }, subtitle) : null),
  h('div', { class: 'actions' }, actions));
B.screen = (...kids) => h('div', { class: 'screen' }, kids);
B.ago = (ms) => { const s = Math.max(1, Math.round((Date.now() - ms) / 1000)); if (s < 60) return s + 's ago'; const m = Math.round(s / 60); if (m < 60) return m + 'm ago'; const hh = Math.round(m / 60); if (hh < 24) return hh + 'h ago'; return Math.round(hh / 24) + 'd ago'; };
B.run = async (fn) => { try { return await fn(); } catch (e) { B.err(e); return undefined; } };

/* ---------- templates (data/Templates.kt) ---------- */
const botIndex = `// The token comes from the DISCORD_TOKEN environment variable. Never paste it into this file.
// Create a .env file in this project folder with a line  DISCORD_TOKEN=your-token  (it is git-ignored),
// or run in the terminal:  set DISCORD_TOKEN=your-token
try { require('dotenv').config(); } catch (e) { /* dotenv is optional; plain environment variables work too */ }
const { Client, Events, GatewayIntentBits } = require('discord.js');

const token = process.env.DISCORD_TOKEN;
if (!token) {
  console.error('DISCORD_TOKEN is not set. Add it to a .env file in this project folder or set it in the terminal.');
  process.exit(1);
}

const client = new Client({ intents: [GatewayIntentBits.Guilds] });

client.once(Events.ClientReady, (c) => {
  console.log(\`Ready! Logged in as \${c.user.tag}\`);
});

client.on(Events.InteractionCreate, async (interaction) => {
  if (!interaction.isChatInputCommand()) return;
  if (interaction.commandName === 'ping') {
    await interaction.reply(\`Pong! \${client.ws.ping}ms\`);
  }
});

client.on(Events.Error, (err) => console.error('Client error:', err));
process.on('unhandledRejection', (err) => console.error('Unhandled rejection:', err));

client.login(token);
`;
const botDeploy = `// Registers slash commands. Run once after editing the command list:  node deploy-commands.js
// Needs DISCORD_TOKEN and CLIENT_ID (in the .env file or the environment). Set GUILD_ID to register in one server instantly.
try { require('dotenv').config(); } catch (e) { /* dotenv is optional */ }
const { REST, Routes, SlashCommandBuilder } = require('discord.js');

const { DISCORD_TOKEN, CLIENT_ID, GUILD_ID } = process.env;
if (!DISCORD_TOKEN || !CLIENT_ID) {
  console.error('Set DISCORD_TOKEN and CLIENT_ID first: add them to a .env file in this project folder.');
  process.exit(1);
}

const commands = [
  new SlashCommandBuilder().setName('ping').setDescription('Replies with Pong!').toJSON(),
];

const rest = new REST({ version: '10' }).setToken(DISCORD_TOKEN);
const route = GUILD_ID ? Routes.applicationGuildCommands(CLIENT_ID, GUILD_ID) : Routes.applicationCommands(CLIENT_ID);

rest.put(route, { body: commands })
  .then((data) => console.log(\`Registered \${data.length} command(s).\`))
  .catch((err) => { console.error(err); process.exit(1); });
`;
B.TEMPLATES = [
  { id: 'discordbot', title: 'Discord.js bot', description: 'discord.js v14 slash-command bot starter files.', lang: 'javascript', files: {
    'package.json': '{\n  "name": "discord-bot",\n  "version": "1.0.0",\n  "private": true,\n  "main": "index.js",\n  "scripts": {\n    "start": "node index.js",\n    "deploy": "node deploy-commands.js"\n  },\n  "dependencies": {\n    "discord.js": "^14.16.3",\n    "dotenv": "^16.4.5"\n  }\n}\n',
    'index.js': botIndex, 'deploy-commands.js': botDeploy, '.gitignore': 'node_modules/\n.env\n',
    'README.md': '# Discord bot\n\n1. Open the Terminal tab and run `npm install`.\n2. Create a `.env` file with `DISCORD_TOKEN=your-token` and `CLIENT_ID=your-app-id`.\n3. `node deploy-commands.js` once, then `node index.js`.\n' } },
  { id: 'node', title: 'Node.js', description: 'Plain Node.js project with npm.', lang: 'javascript', files: {
    'package.json': '{\n  "name": "node-app",\n  "version": "1.0.0",\n  "private": true,\n  "main": "index.js",\n  "scripts": {\n    "start": "node index.js"\n  }\n}\n',
    'index.js': "console.log('Hello from Node.js', process.version);\n", '.gitignore': 'node_modules/\n.env\n' } },
  { id: 'web', title: 'Web page', description: 'HTML, CSS and JavaScript with live preview.', lang: 'html', files: {
    'index.html': '<!DOCTYPE html>\n<html lang="en">\n<head>\n  <meta charset="UTF-8">\n  <meta name="viewport" content="width=device-width, initial-scale=1.0">\n  <title>My page</title>\n  <link rel="stylesheet" href="style.css">\n</head>\n<body>\n  <h1>Hello, BloomCode</h1>\n  <button id="btn">Click me</button>\n  <script src="script.js"></script>\n</body>\n</html>\n',
    'style.css': 'body {\n  font-family: system-ui, sans-serif;\n  margin: 2rem;\n}\n\nbutton {\n  padding: 0.6rem 1rem;\n  border-radius: 999px;\n}\n',
    'script.js': "document.getElementById('btn').addEventListener('click', () => {\n  alert('Hello from JavaScript');\n});\n" } },
  { id: 'typescript', title: 'TypeScript', description: 'Install typescript with npm and compile with npx tsc.', lang: 'typescript', files: {
    'index.ts': "const greet = (name: string): string => `Hello, ${name}`;\nconsole.log(greet('world'));\n",
    'tsconfig.json': '{\n  "compilerOptions": {\n    "target": "ES2022",\n    "module": "commonjs",\n    "outDir": "dist",\n    "strict": true\n  }\n}\n',
    'package.json': '{\n  "name": "ts-app",\n  "version": "1.0.0",\n  "private": true\n}\n' } },
  { id: 'python', title: 'Python', description: 'Runs with Python if it is installed on this PC.', lang: 'python', files: { 'main.py': "def main():\n    print('Hello, world')\n\n\nif __name__ == '__main__':\n    main()\n" } },
  { id: 'java', title: 'Java', description: 'Needs a JDK on this PC to run.', lang: 'java', files: { 'Main.java': 'public class Main {\n    public static void main(String[] args) {\n        System.out.println("Hello, world");\n    }\n}\n' } },
  { id: 'c', title: 'C', description: 'Needs a C compiler on this PC to run.', lang: 'c', files: { 'main.c': '#include <stdio.h>\n\nint main(void) {\n    printf("Hello, world\\n");\n    return 0;\n}\n' } },
  { id: 'cpp', title: 'C++', description: 'Needs a C++ compiler on this PC to run.', lang: 'cpp', files: { 'main.cpp': '#include <iostream>\n\nint main() {\n    std::cout << "Hello, world" << std::endl;\n    return 0;\n}\n' } },
  { id: 'kotlin', title: 'Kotlin', description: 'Editing only unless kotlinc is installed.', lang: 'kotlin', files: { 'main.kt': 'fun main() {\n    println("Hello, world")\n}\n' } },
  { id: 'blank', title: 'Blank', description: 'An empty project.', lang: 'markdown', files: { 'README.md': '# New project\n' } },
];
B.langById = (id) => B.LANGS.find(l => l.id === id) || B.LANGS[B.LANGS.length - 1];
