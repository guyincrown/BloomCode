'use strict';
// BloomCode Desktop (Windows). Main process: windowing, project files, terminal, git, GitHub, Discord Rich Presence.
const { app, BrowserWindow, ipcMain, dialog, shell, safeStorage, clipboard } = require('electron');
const path = require('path');
const fs = require('fs');
const os = require('os');
const { spawn, spawnSync } = require('child_process');

const git = require('isomorphic-git');
const http = require('isomorphic-git/http/node');
const AdmZip = require('adm-zip');

const GITHUB_CLIENT_ID = process.env.BLOOM_GITHUB_CLIENT_ID || 'Ov23liF0Kecm13zvvZ9l';
const DISCORD_APP_ID = process.env.DISCORD_APPLICATION_ID || '1581243410042454161';
const SCOPES = 'repo workflow read:user';

let win = null;
const projectsRoot = () => path.join(app.getPath('documents'), 'BloomCode');
const secretsFile = () => path.join(app.getPath('userData'), 'secrets.bin');

// ---------- helpers ----------
function ensureRoot() { fs.mkdirSync(projectsRoot(), { recursive: true }); }
function validName(n) { return typeof n === 'string' && n.trim().length > 0 && !/[\\/:*?"<>|]/.test(n) && n !== '.' && n !== '..' && n.length <= 80; }
function projectDir(name) {
  if (!validName(name)) throw new Error('Invalid project name');
  return path.join(projectsRoot(), name);
}
/** Resolve rel inside the project folder; refuses anything that escapes it. */
function safe(project, rel) {
  const base = projectDir(project);
  const full = path.resolve(base, rel || '.');
  if (full !== base && !full.startsWith(base + path.sep)) throw new Error('Path is outside the project');
  return full;
}
const SKIP_EXPORT = new Set(['node_modules', '.git']);
const TEXT_LIMIT = 2 * 1024 * 1024;
// .env files hold bot tokens, so they never leave in an export. The .example template is safe.
const isEnvFile = (n) => /^\.env(\..+)?$/i.test(n) && !/\.example$/i.test(n);

function readSecrets() {
  try {
    const raw = fs.readFileSync(secretsFile());
    const txt = safeStorage.isEncryptionAvailable() ? safeStorage.decryptString(raw) : raw.toString('utf8');
    return JSON.parse(txt);
  } catch (e) { return {}; }
}
function writeSecrets(o) {
  const txt = JSON.stringify(o);
  fs.mkdirSync(path.dirname(secretsFile()), { recursive: true });
  fs.writeFileSync(secretsFile(), safeStorage.isEncryptionAvailable() ? safeStorage.encryptString(txt) : Buffer.from(txt));
}
const getToken = () => readSecrets().github || '';

function copyDir(src, dst) {
  fs.mkdirSync(dst, { recursive: true });
  for (const e of fs.readdirSync(src, { withFileTypes: true })) {
    const s = path.join(src, e.name), d = path.join(dst, e.name);
    if (e.isDirectory()) copyDir(s, d); else fs.copyFileSync(s, d);
  }
}

// ---------- window ----------
function createWindow() {
  win = new BrowserWindow({
    width: 1280, height: 820, minWidth: 900, minHeight: 600,
    backgroundColor: '#000000', title: 'BloomCode', autoHideMenuBar: true,
    icon: path.join(__dirname, 'build', 'icon.png'),
    titleBarStyle: 'hidden',
    titleBarOverlay: { color: '#000000', symbolColor: '#ffffff', height: 38 },
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, nodeIntegration: false, sandbox: false, webSecurity: true },
  });
  win.setMenuBarVisibility(false);
  win.loadFile(path.join(__dirname, 'renderer', 'index.html'));
  win.webContents.setWindowOpenHandler(({ url }) => { if (/^https?:/.test(url)) shell.openExternal(url); return { action: 'deny' }; });
  win.on('closed', () => { win = null; });
}
app.whenReady().then(() => { ensureRoot(); createWindow(); });
app.on('window-all-closed', () => { killAllTerms(); rpcShutdown(); app.quit(); });

const handle = (name, fn) => ipcMain.handle(name, async (_e, ...args) => {
  try { return { ok: true, value: await fn(...args) }; } catch (err) { return { ok: false, error: String((err && err.message) || err) }; }
});

handle('win:theme', (bg, fg) => { if (win && win.setTitleBarOverlay) { try { win.setTitleBarOverlay({ color: bg, symbolColor: fg, height: 38 }); } catch (e) {} } });
handle('app:openExternal', (url) => { if (/^https?:\/\//.test(url)) shell.openExternal(url); });
// The webhook link is a secret: keep it encrypted by the OS, or not at all.
const hookFile = () => require('path').join(app.getPath('userData'), 'webhook.bin');
handle('forge:hookGet', async () => {
  try { return require('electron').safeStorage.decryptString(require('fs').readFileSync(hookFile())); } catch (e) { return ''; }
});
handle('forge:hookSet', async (link) => {
  const { safeStorage } = require('electron');
  if (safeStorage.isEncryptionAvailable()) require('fs').writeFileSync(hookFile(), safeStorage.encryptString(String(link)));
});
handle('forge:hookInfo', async (link) => {
  if (!/^https:\/\/((canary|ptb)\.)?discord(app)?\.com\/api\/(v\d+\/)?webhooks\/\d+\/[\w-]+(\?thread_id=\d+)?$/.test(link)) return null;
  try {
    const res = await fetch(link.split('?')[0], { signal: AbortSignal.timeout(15000) });
    if (!res.ok) return null;
    const j = await res.json();
    return { name: j.name || 'Webhook', avatar: j.avatar ? `https://cdn.discordapp.com/avatars/${j.id}/${j.avatar}.png?size=128` : 'https://cdn.discordapp.com/embed/avatars/0.png' };
  } catch (e) { return null; }
});
handle('forge:webhook', async (link, payload) => {
  if (!/^https:\/\/((canary|ptb)\.)?discord(app)?\.com\/api\/(v\d+\/)?webhooks\/\d+\/[\w-]+(\?thread_id=\d+)?$/.test(link)) throw new Error('That is not a Discord webhook link.');
  const url = new URL(link);
  if (payload.components) url.searchParams.set('with_components', 'true');
  const res = await fetch(url, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload), signal: AbortSignal.timeout(15000) })
    .catch(() => { throw new Error('Could not send. Check your connection.'); });
  if (!res.ok) throw new Error(`Discord refused it (${res.status}): ${(await res.text()).slice(0, 200)}`);
});
handle('app:copy', (t) => clipboard.writeText(String(t)));
handle('app:info', () => ({ version: app.getVersion(), root: projectsRoot(), platform: process.platform }));
handle('app:revealRoot', () => shell.openPath(projectsRoot()));

// ---------- projects ----------
handle('projects:list', () => {
  ensureRoot();
  return fs.readdirSync(projectsRoot(), { withFileTypes: true }).filter(e => e.isDirectory() && !e.name.startsWith('.'))
    .map(e => {
      const p = path.join(projectsRoot(), e.name);
      let linked = false; try { linked = fs.existsSync(path.join(p, '.git')); } catch (x) {}
      return { name: e.name, mtime: fs.statSync(p).mtimeMs, linked };
    }).sort((a, b) => b.mtime - a.mtime);
});
handle('projects:create', (name, files) => {
  const dir = projectDir(name);
  if (fs.existsSync(dir)) throw new Error('A project with that name already exists');
  fs.mkdirSync(dir, { recursive: true });
  for (const [rel, text] of Object.entries(files || {})) {
    const f = safe(name, rel); fs.mkdirSync(path.dirname(f), { recursive: true }); fs.writeFileSync(f, text, 'utf8');
  }
  return name;
});
handle('projects:rename', (name, to) => {
  const a = projectDir(name), b = projectDir(to);
  if (fs.existsSync(b)) throw new Error('A project with that name already exists');
  fs.renameSync(a, b);
});
handle('projects:delete', (name) => { fs.rmSync(projectDir(name), { recursive: true, force: true }); });
handle('projects:reveal', (name) => shell.openPath(projectDir(name)));
handle('projects:importZip', async () => {
  const r = await dialog.showOpenDialog(win, { title: 'Import ZIP', filters: [{ name: 'ZIP', extensions: ['zip'] }], properties: ['openFile'] });
  if (r.canceled || !r.filePaths[0]) return null;
  const zip = new AdmZip(r.filePaths[0]);
  let name = path.basename(r.filePaths[0], path.extname(r.filePaths[0])).replace(/[\\/:*?"<>|]/g, '_') || 'imported';
  let final = name, n = 2; while (fs.existsSync(projectDir(final))) final = name + ' ' + n++;
  const dir = projectDir(final); fs.mkdirSync(dir, { recursive: true });
  const entries = zip.getEntries().filter(e => !e.entryName.startsWith('__MACOSX'));
  // strip one common top folder
  const tops = new Set(entries.map(e => e.entryName.split('/')[0]));
  const strip = tops.size === 1 && entries.some(e => e.entryName.includes('/')) ? [...tops][0] + '/' : '';
  for (const e of entries) {
    let rel = e.entryName; if (strip && rel.startsWith(strip)) rel = rel.slice(strip.length);
    if (!rel || rel.endsWith('/')) continue;
    const f = path.resolve(dir, rel);
    if (!f.startsWith(dir + path.sep)) continue; // zip-slip guard
    fs.mkdirSync(path.dirname(f), { recursive: true }); fs.writeFileSync(f, e.getData());
  }
  return final;
});
handle('projects:exportZip', async (name) => {
  const r = await dialog.showSaveDialog(win, { title: 'Export ZIP', defaultPath: name + '.zip', filters: [{ name: 'ZIP', extensions: ['zip'] }] });
  if (r.canceled || !r.filePath) return null;
  const zip = new AdmZip(); const base = projectDir(name);
  (function add(dir, rel) {
    for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
      if (SKIP_EXPORT.has(e.name) || isEnvFile(e.name)) continue;
      const full = path.join(dir, e.name), r2 = rel ? rel + '/' + e.name : e.name;
      if (e.isDirectory()) add(full, r2); else zip.addLocalFile(full, rel);
    }
  })(base, '');
  zip.writeZip(r.filePath);
  return r.filePath;
});
handle('projects:importFolder', async () => {
  const r = await dialog.showOpenDialog(win, { title: 'Import folder', properties: ['openDirectory'] });
  if (r.canceled || !r.filePaths[0]) return null;
  let name = path.basename(r.filePaths[0]).replace(/[\\/:*?"<>|]/g, '_'); let final = name, n = 2;
  while (fs.existsSync(projectDir(final))) final = name + ' ' + n++;
  copyDir(r.filePaths[0], projectDir(final));
  return final;
});

// ---------- files ----------
handle('files:list', (project, rel) => {
  const dir = safe(project, rel || '.');
  return fs.readdirSync(dir, { withFileTypes: true }).filter(e => e.name !== '.git').map(e => ({
    name: e.name, rel: ((rel && rel !== '.') ? rel.replace(/\\/g, '/') + '/' : '') + e.name, dir: e.isDirectory(),
  })).sort((a, b) => (b.dir - a.dir) || a.name.localeCompare(b.name, undefined, { sensitivity: 'base' }));
});
handle('files:read', (project, rel) => {
  const f = safe(project, rel); const st = fs.statSync(f);
  if (st.size > TEXT_LIMIT) return { tooLarge: true };
  const buf = fs.readFileSync(f);
  if (buf.includes(0)) return { binary: true };
  return { text: buf.toString('utf8') };
});
handle('files:write', (project, rel, text) => { const f = safe(project, rel); fs.mkdirSync(path.dirname(f), { recursive: true }); fs.writeFileSync(f, text, 'utf8'); });
handle('files:create', (project, rel, isDir, text) => {
  const f = safe(project, rel); if (fs.existsSync(f)) throw new Error('That name already exists');
  if (isDir) fs.mkdirSync(f, { recursive: true }); else { fs.mkdirSync(path.dirname(f), { recursive: true }); fs.writeFileSync(f, text || '', 'utf8'); }
});
handle('files:rename', (project, rel, to) => {
  const a = safe(project, rel), b = safe(project, to); if (fs.existsSync(b)) throw new Error('That name already exists');
  fs.mkdirSync(path.dirname(b), { recursive: true }); fs.renameSync(a, b);
});
handle('files:delete', (project, rel) => { fs.rmSync(safe(project, rel), { recursive: true, force: true }); });
handle('files:reveal', (project, rel) => shell.showItemInFolder(safe(project, rel)));
handle('files:openInBrowser', async (project, rel) => {
  if (!/\.html?$/i.test(rel)) throw new Error('Only HTML files can be opened in the browser');
  const error = await shell.openPath(safe(project, rel)); if (error) throw new Error(error);
});
handle('files:abs', (project, rel) => safe(project, rel));
handle('files:search', (project, query, opts) => {
  // plain / regex search across text files (used by Hub > Search "local" and editor find in files)
  const base = projectDir(project); const out = []; const max = 300;
  let re; try { re = new RegExp(opts && opts.regex ? query : query.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'), (opts && opts.caseSensitive) ? 'g' : 'gi'); } catch (e) { throw new Error('Invalid regex'); }
  (function walk(dir) {
    for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
      if (out.length >= max) return; if (e.name === '.git' || e.name === 'node_modules') continue;
      const full = path.join(dir, e.name);
      if (e.isDirectory()) { walk(full); continue; }
      let st; try { st = fs.statSync(full); } catch (x) { continue; } if (st.size > TEXT_LIMIT) continue;
      let buf; try { buf = fs.readFileSync(full); } catch (x) { continue; } if (buf.includes(0)) continue;
      buf.toString('utf8').split(/\r?\n/).forEach((line, i) => { re.lastIndex = 0; if (out.length < max && re.test(line)) out.push({ rel: path.relative(base, full).replace(/\\/g, '/'), line: i + 1, text: line.trim().slice(0, 200) }); });
    }
  })(base);
  return out;
});

// ---------- terminal (per-command shell like the Android terminal; cd/export carry over in the renderer) ----------
const terms = new Map();
function killTree(child) {
  try {
    if (process.platform === 'win32') spawnSync('taskkill', ['/pid', String(child.pid), '/T', '/F']);
    else child.kill('SIGKILL');
  } catch (e) {}
}
function killAllTerms() { for (const c of terms.values()) killTree(c); terms.clear(); }
ipcMain.on('term:run', (e, id, cmd, cwd, env) => {
  const send = (kind, data) => { if (win && !win.isDestroyed()) win.webContents.send('term:event', { id, kind, data }); };
  let child;
  try {
    child = spawn(cmd, { shell: true, cwd, env: Object.assign({}, process.env, env || {}), windowsHide: true });
  } catch (err) { send('data', String(err.message || err) + '\r\n'); send('exit', 1); return; }
  terms.set(id, child);
  child.stdout.on('data', d => send('data', d.toString('utf8')));
  child.stderr.on('data', d => send('data', d.toString('utf8')));
  child.on('error', err => send('data', String(err.message || err) + '\r\n'));
  child.on('close', code => { terms.delete(id); send('exit', code === null ? 130 : code); });
});
ipcMain.on('term:stdin', (e, id, text) => { const c = terms.get(id); if (c && c.stdin && c.stdin.writable) c.stdin.write(text); });
ipcMain.on('term:kill', (e, id) => { const c = terms.get(id); if (c) killTree(c); });
handle('term:which', (name) => {
  const r = spawnSync(process.platform === 'win32' ? 'where' : 'which', [name], { encoding: 'utf8', windowsHide: true });
  return r.status === 0 ? r.stdout.split(/\r?\n/)[0] : null;
});
handle('term:resolveCd', (cwd, target, project) => {
  const base = projectDir(project);
  const dest = path.resolve(cwd, target === '~' || !target ? base : target.replace(/^~[\\/]/, base + path.sep));
  if (!fs.existsSync(dest) || !fs.statSync(dest).isDirectory()) throw new Error('cd: no such directory: ' + target);
  return dest;
});
handle('term:projectDir', (project) => projectDir(project));

// ---------- git (isomorphic-git, no system git needed) ----------
const gitAuth = () => ({ onAuth: () => ({ username: getToken(), password: 'x-oauth-basic' }) });
const D = (project) => projectDir(project);
handle('git:isRepo', async (p) => fs.existsSync(path.join(D(p), '.git')));
handle('git:init', async (p) => { await git.init({ fs, dir: D(p), defaultBranch: 'main' }); });
handle('git:clone', async (url, name) => {
  let final = name, n = 2; while (fs.existsSync(projectDir(final))) final = name + ' ' + n++;
  const dir = projectDir(final);
  await git.clone({ fs, http, dir, url, singleBranch: false, depth: 50, ...gitAuth(), onProgress: (p) => { if (win) win.webContents.send('git:progress', p.phase + (p.total ? ' ' + Math.round(100 * p.loaded / p.total) + '%' : '')); } });
  return final;
});
handle('git:status', async (p) => {
  const dir = D(p); const branch = await git.currentBranch({ fs, dir, fullname: false }).catch(() => null);
  const m = await git.statusMatrix({ fs, dir });
  const files = [];
  for (const [file, head, work, stage] of m) {
    if (head === 1 && work === 1 && stage === 1) continue;
    let state = 'modified';
    if (head === 0 && work === 2 && stage === 0) state = 'untracked';
    else if (head === 0) state = 'added';
    else if (work === 0) state = 'deleted';
    const staged = stage !== head ? (stage === 0 ? 'deleted' : (head === 0 ? 'added' : 'modified')) : null;
    const unstaged = (work !== stage && !(head === 0 && stage === 0 && work === 2)) ? true : (head === 0 && stage === 0 && work === 2);
    files.push({ path: file, state, staged: stage !== head && !(head === 0 && stage === 0), unstaged: work !== stage || (head === 0 && stage === 0 && work === 2) });
  }
  const remotes = await git.listRemotes({ fs, dir }).catch(() => []);
  return { branch, files, remote: remotes[0] ? remotes[0].url : null };
});
handle('git:stage', async (p, paths) => { for (const f of paths) { if (fs.existsSync(path.join(D(p), f))) await git.add({ fs, dir: D(p), filepath: f }); else await git.remove({ fs, dir: D(p), filepath: f }); } });
handle('git:unstage', async (p, paths) => { for (const f of paths) await git.resetIndex({ fs, dir: D(p), filepath: f }); });
handle('git:discard', async (p, filepath, untracked) => { if (untracked) fs.rmSync(safe(p, filepath), { force: true, recursive: true }); else await git.checkout({ fs, dir: D(p), filepaths: [filepath], force: true }); });
handle('git:commit', async (p, message, name, email) => {
  if (!message || !message.trim()) throw new Error('Write a commit message first');
  return git.commit({ fs, dir: D(p), message: message.trim(), author: { name: name || 'BloomCode', email: email || 'user@bloomcode.local' } });
});
handle('git:push', async (p) => {
  if (!getToken()) throw new Error('Sign in to GitHub in the Hub first');
  const dir = D(p); const branch = await git.currentBranch({ fs, dir });
  const r = await git.push({ fs, http, dir, remote: 'origin', ref: branch, ...gitAuth() });
  if (r && r.ok === false) throw new Error(r.error || 'Push was rejected');
  return true;
});
handle('git:pull', async (p, name, email) => {
  const dir = D(p); const branch = await git.currentBranch({ fs, dir });
  await git.pull({ fs, http, dir, ref: branch, singleBranch: true, fastForwardOnly: false, author: { name: name || 'BloomCode', email: email || 'user@bloomcode.local' }, ...gitAuth() });
  return true;
});
handle('git:fetch', async (p) => { await git.fetch({ fs, http, dir: D(p), remote: 'origin', ...gitAuth() }); });
handle('git:log', async (p) => {
  const logs = await git.log({ fs, dir: D(p), depth: 60 });
  return logs.map(l => ({ oid: l.oid, short: l.oid.slice(0, 7), message: l.commit.message.trim(), author: l.commit.author.name, time: l.commit.author.timestamp * 1000 }));
});
handle('git:branches', async (p) => ({ current: await git.currentBranch({ fs, dir: D(p) }), list: await git.listBranches({ fs, dir: D(p) }) }));
handle('git:checkout', async (p, ref) => { await git.checkout({ fs, dir: D(p), ref }); });
handle('git:branch', async (p, name) => { await git.branch({ fs, dir: D(p), ref: name, checkout: true }); });
handle('git:setRemote', async (p, url) => { await git.addRemote({ fs, dir: D(p), remote: 'origin', url, force: true }); });
handle('git:headContent', async (p, filepath) => {
  try {
    const oid = await git.resolveRef({ fs, dir: D(p), ref: 'HEAD' });
    const { blob } = await git.readBlob({ fs, dir: D(p), oid, filepath });
    return Buffer.from(blob).toString('utf8');
  } catch (e) { return ''; }
});

// ---------- GitHub ----------
async function ghFetch(method, url, body, token) {
  const headers = { Accept: 'application/vnd.github+json', 'User-Agent': 'BloomCode-Desktop', 'X-GitHub-Api-Version': '2022-11-28' };
  const t = token === undefined ? getToken() : token;
  if (t) headers.Authorization = 'Bearer ' + t;
  if (body) headers['Content-Type'] = 'application/json';
  const res = await fetch(url.startsWith('http') ? url : 'https://api.github.com' + url, { method, headers, body: body ? JSON.stringify(body) : undefined, redirect: 'follow' });
  const text = await res.text(); let json = null; try { json = text ? JSON.parse(text) : null; } catch (e) { json = null; }
  return { status: res.status, ok: res.ok, json, text };
}
handle('gh:api', (method, url, body) => ghFetch(method, url, body));
handle('gh:hasToken', () => !!getToken());
handle('gh:sealSecret', async (publicKeyB64, value) => {
  const sodium = require('libsodium-wrappers'); await sodium.ready;
  const key = sodium.from_base64(publicKeyB64, sodium.base64_variants.ORIGINAL);
  return sodium.to_base64(sodium.crypto_box_seal(sodium.from_string(value), key), sodium.base64_variants.ORIGINAL);
});
handle('gh:signOut', () => { const s = readSecrets(); delete s.github; writeSecrets(s); });
handle('gh:setToken', async (tok) => {
  const r = await ghFetch('GET', '/user', null, tok);
  if (!r.ok) throw new Error('GitHub did not accept that token');
  const s = readSecrets(); s.github = tok; writeSecrets(s); return r.json.login;
});
handle('gh:deviceStart', async () => {
  const res = await fetch('https://github.com/login/device/code', { method: 'POST', headers: { Accept: 'application/json', 'Content-Type': 'application/x-www-form-urlencoded' }, body: new URLSearchParams({ client_id: GITHUB_CLIENT_ID, scope: SCOPES }) });
  const j = await res.json(); if (!j.device_code) throw new Error(j.error_description || 'Could not start sign-in');
  return { deviceCode: j.device_code, userCode: j.user_code, uri: j.verification_uri, interval: j.interval || 5, expiresIn: j.expires_in || 900 };
});
handle('gh:devicePoll', async (deviceCode) => {
  const res = await fetch('https://github.com/login/oauth/access_token', { method: 'POST', headers: { Accept: 'application/json', 'Content-Type': 'application/x-www-form-urlencoded' }, body: new URLSearchParams({ client_id: GITHUB_CLIENT_ID, device_code: deviceCode, grant_type: 'urn:ietf:params:oauth:grant-type:device_code' }) });
  const j = await res.json();
  if (j.access_token) { const s = readSecrets(); s.github = j.access_token; writeSecrets(s); return { done: true }; }
  return { done: false, error: j.error || 'unknown' };
});

// ---------- Discord Rich Presence (local Discord desktop app over IPC) ----------
let rpcClient = null, rpcReady = false, rpcConnecting = false, rpcRetry = 0;
const rpcStatus = (s) => { if (win && !win.isDestroyed()) win.webContents.send('rpc:status', s); };
async function rpcConnect() {
  if (rpcClient || rpcConnecting) return; rpcConnecting = true;
  try {
    const { Client } = require('@xhayper/discord-rpc');
    const c = new Client({ clientId: DISCORD_APP_ID });
    c.on('ready', () => { rpcReady = true; rpcStatus('connected'); });
    c.on('disconnected', () => { rpcReady = false; rpcClient = null; rpcStatus('disconnected'); });
    await c.login(); rpcClient = c; rpcRetry = 0;
  } catch (e) { rpcClient = null; rpcReady = false; rpcStatus('Discord is not running'); }
  rpcConnecting = false;
}
function rpcShutdown() { try { if (rpcClient) rpcClient.destroy(); } catch (e) {} rpcClient = null; rpcReady = false; }
handle('rpc:set', async (activity) => {
  if (!activity) { if (rpcClient && rpcClient.user) { try { await rpcClient.user.clearActivity(); } catch (e) {} } return; }
  if (!rpcClient) await rpcConnect();
  if (!rpcClient || !rpcClient.user) return;
  const a = { details: activity.details, state: activity.state, largeImageKey: activity.largeImageKey || 'bloomcode_logo', largeImageText: activity.largeImageText || 'BloomCode' };
  if (activity.smallImageKey) { a.smallImageKey = activity.smallImageKey; a.smallImageText = activity.smallImageText; }
  if (activity.startTimestamp) a.startTimestamp = new Date(activity.startTimestamp);
  try { await rpcClient.user.setActivity(a); } catch (e) { rpcStatus('Could not update presence'); }
});
handle('rpc:disable', async () => { if (rpcClient && rpcClient.user) { try { await rpcClient.user.clearActivity(); } catch (e) {} } rpcShutdown(); rpcStatus('off'); });

// ---------- bots: long-running project processes with auto-restart ----------
const bots = new Map(); // project -> { child, cmd, wanted, fails, timer, since, log, running }
function botLog(b, text) { b.log = (b.log + text).slice(-20000); }
function botKill(child) {
  if (!child) return;
  if (process.platform === 'win32') killTree(child); else { try { process.kill(-child.pid, 'SIGKILL'); } catch (e) {} }
}
function botSpawn(name, b) {
  const started = Date.now(); let done = false;
  const end = (why) => {
    if (done) return; done = true; b.running = false; botLog(b, `\n[stopped: ${why}]\n`);
    if (!b.wanted) return;
    b.fails = Date.now() - started > 60000 ? 0 : b.fails + 1;
    if (b.fails >= 5) { b.wanted = false; botLog(b, '[crashed 5 times in a row, not restarting]\n'); return; }
    b.timer = setTimeout(() => botSpawn(name, b), 2000 * (b.fails + 1));
  };
  try {
    b.child = spawn(b.cmd, { shell: true, cwd: projectDir(name), windowsHide: true, detached: process.platform !== 'win32' });
  } catch (e) { end(e.message); return; }
  b.running = true; b.since = started; botLog(b, `> ${b.cmd}\n`);
  b.child.stdout.on('data', d => botLog(b, d.toString('utf8')));
  b.child.stderr.on('data', d => botLog(b, d.toString('utf8')));
  b.child.on('error', e => end(e.message));
  b.child.on('close', code => end('exit code ' + code));
}
function botStop(name) { const b = bots.get(name); if (!b) return; b.wanted = false; clearTimeout(b.timer); if (b.running) botKill(b.child); }
const botHandle = (ch, fn) => ipcMain.handle(ch, (e, ...a) => { try { return { ok: true, value: fn(...a) }; } catch (err) { return { ok: false, error: String(err.message || err) }; } });
botHandle('bots:start', (name, cmd) => {
  projectDir(name); const old = bots.get(name); if (old && (old.running || old.wanted)) return;
  const b = { cmd, wanted: true, fails: 0, log: old ? old.log : '', running: false }; bots.set(name, b); botSpawn(name, b);
});
botHandle('bots:stop', botStop);
botHandle('bots:status', () => Object.fromEntries([...bots].map(([n, b]) => [n, { running: b.running, wanted: b.wanted, since: b.since, log: b.log }])));
app.on('will-quit', () => { for (const n of bots.keys()) botStop(n); });

// ---------- BotForge ----------
const forgeGen = require('./forge-gen');
botHandle('forge:load', (name) => { try { return JSON.parse(fs.readFileSync(safe(name, 'botforge-desktop.json'), 'utf8')); } catch (e) { if (e.code === 'ENOENT') return []; throw e; } });
botHandle('forge:save', (name, flows) => fs.writeFileSync(safe(name, 'botforge-desktop.json'), JSON.stringify(flows, null, 2)));
botHandle('forge:export', (name, flows, lang) => {
  const py = lang === 'py';
  fs.writeFileSync(safe(name, py ? 'forge_bot.py' : 'forge-bot.js'), py ? require('./forge-gen-py').generatePy(flows) : forgeGen.generate(flows));
  const add = (file, text) => { try { fs.writeFileSync(safe(name, file), text, { flag: 'wx' }); return true; } catch (e) { if (e.code === 'EEXIST') return false; throw e; } };
  const ig = safe(name, '.gitignore'); const old = fs.existsSync(ig) ? fs.readFileSync(ig, 'utf8') : '';
  if (!old.split(/\r?\n/).includes('.env')) fs.writeFileSync(ig, old + (old && !old.endsWith('\n') ? '\n' : '') + '.env\nnode_modules\n');
  add('.env', 'DISCORD_TOKEN=\n');
  if (py) return add('requirements.txt', 'discord.py>=2.6,<3\n');
  return add('package.json', JSON.stringify({ name: 'forge-bot', private: true, scripts: { start: 'node --env-file=.env forge-bot.js' }, dependencies: { 'discord.js': '^14' } }, null, 2));
});
