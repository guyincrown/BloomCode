'use strict';
// Bots tab (ui/screens BotsScreen): keep project bots running while the app is open.
(function () {
  const { h } = B;
  const key = (n) => 'bloom.botcmd.' + n;
  B.screens.bots = function () {
    const body = h('div', { class: 'body' });
    const el = B.screen(B.topbar('Bots', { subtitle: 'Run your bots and restart them if they crash' }), body);
    const cards = new Map();
    function card(name) {
      const cmd = h('input', { class: 'botcmd', value: localStorage.getItem(key(name)) || 'npm start', 'aria-label': 'Start command for ' + name });
      cmd.onchange = () => localStorage.setItem(key(name), cmd.value);
      const state = h('span', { class: 'botstate' }, 'Stopped');
      const log = h('pre', { class: 'botlog' });
      const start = B.btn('Start', () => B.run(async () => { await B.call('bots:start', name, cmd.value.trim() || 'npm start'); await refresh(); }), { small: true });
      const stop = B.btn('Stop', () => B.run(async () => { await B.call('bots:stop', name); await refresh(); }), { small: true, secondary: true });
      cards.set(name, { state, log, start, stop });
      return h('div', { class: 'card botcard' }, h('div', { class: 'bothead' }, h('b', null, name), state), cmd, h('div', { class: 'bothead' }, start, stop), log);
    }
    async function refresh() {
      const all = await B.call('bots:status');
      for (const [name, c] of cards) {
        const s = all[name] || {}; const on = !!(s.running || s.wanted);
        c.state.textContent = s.running ? 'Running' : s.wanted ? 'Restarting' : 'Stopped';
        c.state.classList.toggle('on', !!s.running); c.start.disabled = on; c.stop.disabled = !on;
        if (c.log.textContent !== (s.log || '')) { c.log.textContent = s.log || ''; c.log.scrollTop = c.log.scrollHeight; }
      }
    }
    (async () => {
      try {
        const list = await B.call('projects:list');
        if (!list.length) { body.append(B.empty('terminal', 'No projects yet', 'Create or import a bot project first.', 'Go to Projects', () => B.go('projects'))); return; }
        for (const p of list) body.append(card(p.name));
        await refresh();
        let seen = false;
        const t = setInterval(() => { if (el.isConnected) { seen = true; refresh().catch(() => {}); } else if (seen) clearInterval(t); }, 1000);
      } catch (e) { B.err(e); }
    })();
    return el;
  };
})();
