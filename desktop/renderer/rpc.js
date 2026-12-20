'use strict';
// Discord Rich Presence for PC (rpc/PresenceComposer.kt, RpcManager.kt). Talks to the Discord desktop app over local IPC.
(function () {
  const { h } = B;
  const R = { status: 'off', ctx: { file: null, lang: null, activity: 'idle', since: Date.now(), last: Date.now(), hub: null, repo: null }, timer: null, lastSent: '' };
  window.bloom.onRpcStatus((s) => { R.status = s; B.emit('rpc-status'); });
  const touch = () => { R.ctx.last = Date.now(); };
  ['mousedown', 'keydown', 'wheel'].forEach(e => window.addEventListener(e, touch, true));

  B.on('ide', (ev) => {
    const c = R.ctx; touch();
    if (ev.type === 'editing' || ev.type === 'opened' || ev.type === 'saved') { c.file = ev.file; c.lang = ev.lang; c.activity = ev.type === 'saved' ? 'editing' : 'editing'; }
    else if (ev.type === 'terminalStart') c.activity = /discord|bot|index\.js|npm start/i.test(ev.cmd) ? 'bot' : /npm i|npm install|yarn|pip install/i.test(ev.cmd) ? 'install' : 'terminal';
    else if (ev.type === 'terminalDone') c.activity = 'editing';
    else if (ev.type === 'git') c.activity = 'git:' + ev.what;
    else if (ev.type === 'hub') { c.activity = 'hub'; c.hub = ev.page; }
    else if (ev.type === 'build') c.activity = 'build';
    schedule();
  });
  B.on('tab', (t) => { if (t === 'terminal') R.ctx.activity = 'terminal'; else if (t === 'git') R.ctx.activity = 'git'; else if (t === 'hub') R.ctx.activity = 'hub'; else if (t === 'code' || t === 'projects') R.ctx.activity = R.ctx.file ? 'editing' : 'browsing'; touch(); schedule(); });
  B.on('rpc-settings', () => { const r = B.S.rpc; if (!r.enabled) { B.call('rpc:disable').catch(() => {}); R.lastSent = ''; B.emit('rpc-status'); } else { R.lastSent = ''; schedule(); } });

  // Single place that enforces privacy (PresenceComposer): returns null when nothing may be shown.
  function compose() {
    const r = B.S.rpc, c = R.ctx; if (!r.enabled) return null;
    const idle = Date.now() - c.last > 60000;
    const a = { largeImageKey: 'bloomcode_logo', largeImageText: 'BloomCode' };
    if (r.privateMode) { a.details = 'Using BloomCode'; a.state = idle ? 'Idle' : 'Coding'; if (r.showElapsed) a.startTimestamp = c.since; return a; }
    const act = idle ? 'idle' : c.activity; const share = { editing: r.shareEditing, terminal: r.shareTerminal, install: r.shareTerminal, bot: r.shareBot, git: r.shareGit, 'git:commit': r.shareGit, 'git:push': r.shareGit, 'git:pull': r.shareGit, build: r.shareBuild, hub: r.shareGit };
    if (!idle && share[act] === false) return null;
    const lines = { idle: 'Idle', editing: c.file && r.showFile ? 'Editing ' + c.file.split('/').pop() : 'Editing code', terminal: 'Using the terminal', install: 'Installing dependencies', bot: 'Running a Discord.js bot', git: 'Working with Git', 'git:commit': 'Committing changes', 'git:push': 'Pushing to GitHub', 'git:pull': 'Pulling from GitHub', build: 'Building', browsing: 'Browsing projects',
      hub: ({ profile: 'Managing a profile', account: 'Managing a GitHub account', repos: 'Browsing GitHub repositories', actions: 'Watching GitHub Actions', pages: 'Managing GitHub Pages', releases: 'Managing releases', secrets: 'Managing repository secrets', search: 'Searching GitHub code', settings: 'Adjusting Hub settings' })[c.hub] || 'Using the Hub' };
    a.details = lines[act] || 'Using BloomCode';
    if (r.showProject && B.state.project) a.state = B.state.project;
    if (r.showLanguage && c.lang && c.lang.rpc && act === 'editing') { a.smallImageKey = 'lang_' + c.lang.rpc; a.smallImageText = c.lang.label; }
    if (r.showElapsed) a.startTimestamp = c.since;
    return a;
  }
  let debounce = null;
  function schedule() { clearTimeout(debounce); debounce = setTimeout(send, 2500); }
  async function send() {
    const a = compose(); const key = JSON.stringify(a && Object.assign({}, a, { startTimestamp: 0 }));
    if (key === R.lastSent) return; R.lastSent = key;
    try { await B.call('rpc:set', a); } catch (e) {}
  }
  setInterval(() => { if (B.S.rpc.enabled) send(); }, 15000); // also catches the "Idle" transition after 1 minute

  B.rpcSettingsRows = function () {
    const r = B.S.rpc; const sw = (icon, t, s, k, dis) => B.switchRow(icon, t, s, !!r[k], v => { B.setRpc(k, v); redraw(); }, dis);
    const box = h('div', { style: { display: 'contents' } }); let redraw = () => {};
    const status = () => ({ off: 'Off', connected: 'Connected to Discord', disconnected: 'Discord closed' })[R.status] || R.status;
    const draw = () => {
      B.clear(box); const on = B.S.rpc.enabled;
      box.append(B.switchRow('bot', 'Show BloomCode on Discord', 'Status: ' + (on ? status() : 'Off') + '. Needs the Discord desktop app to be running.', on, v => { B.setRpc('enabled', v); draw(); }),
        sw('lock', 'Private mode', 'Only shows "Using BloomCode". Nothing else is shared', 'privateMode', !on),
        sw('folder', 'Show project name', null, 'showProject', !on || B.S.rpc.privateMode), sw('file', 'Show file name', null, 'showFile', !on || B.S.rpc.privateMode),
        sw('code', 'Show language icon', null, 'showLanguage', !on || B.S.rpc.privateMode), sw('clock', 'Show elapsed time', null, 'showElapsed', !on),
        sw('edit', 'Editing', null, 'shareEditing', !on || B.S.rpc.privateMode), sw('terminal', 'Terminal', null, 'shareTerminal', !on || B.S.rpc.privateMode),
        sw('bot', 'Bot', null, 'shareBot', !on || B.S.rpc.privateMode), sw('git', 'Git & GitHub', null, 'shareGit', !on || B.S.rpc.privateMode), sw('zap', 'Builds', null, 'shareBuild', !on || B.S.rpc.privateMode),
        h('div', { class: 'muted', style: { padding: '4px 20px 10px', fontSize: '12px', fontWeight: 500 } }, 'Command text, env values, secret names, commit messages and your GitHub login are never sent. "Idle" starts after 1 minute without activity.'));
    };
    redraw = draw; draw(); B.on('rpc-status', () => { if (box.isConnected) draw(); });
    return [box];
  };
})();
