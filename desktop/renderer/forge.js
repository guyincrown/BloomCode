'use strict';
// BotForge tab: visual flows, saved per project, exported to discord.js.
(function () {
  const { h } = B;
  const KINDS = [['slash', 'Slash command'], ['prefix', 'Prefix command'], ['contains', 'Message contains'], ['join', 'Member joins'], ['leave', 'Member leaves']];
  const STEPS = [['message', 'Send message', 'Message'], ['embed', 'Send embed', 'Description'], ['card', 'Components v2 card', 'Body'], ['wait', 'Wait', 'Seconds'], ['role', 'Add role', 'Role ID'], ['button', 'Button', 'Message above the button']];
  const input = (obj, k, label, save) => h('input', { class: 'botcmd', placeholder: label, 'aria-label': label, value: obj[k] || '', oninput: (e) => { obj[k] = e.target.value; save(); } });
  B.screens.forge = function () {
    const body = h('div', { class: 'body' });
    const el = B.screen(B.topbar('BotForge', { subtitle: 'Build a bot without writing code' }), body);
    let name = null, flows = [], queue = Promise.resolve();
    const save = () => { const n = name, copy = JSON.parse(JSON.stringify(flows)); queue = queue.then(() => B.call('forge:save', n, copy)).catch(B.err); };
    const change = () => { save(); draw(); };
    const select = h('select', { class: 'botcmd', 'aria-label': 'Project', onchange: (e) => open(e.target.value) });
    const list = h('div');
    let designs = [];
    const link = h('input', { class: 'botcmd', type: 'password', placeholder: 'Discord webhook link', 'aria-label': 'Discord webhook link' });
    const hookCard = h('div', { style: 'display:flex;align-items:center;gap:10px;margin:8px 0' });
    let hookTimer;
    const showHook = () => {
      clearTimeout(hookTimer);
      B.clear(hookCard);
      const value = link.value.trim();
      hookTimer = setTimeout(async () => {
        const info = await B.call('forge:hookInfo', value).catch(() => null);
        if (!info || link.value.trim() !== value) return;
        B.clear(hookCard);
        hookCard.append(h('img', { src: info.avatar, alt: '', style: 'width:40px;height:40px;border-radius:50%' }), h('b', null, info.name));
      }, 400);
    };
    link.addEventListener('input', showHook);
    (async () => {
      let old = '';
      try { old = localStorage.getItem('forge.webhook') || ''; } catch (e) {}
      try {
        if (old) { await B.call('forge:hookSet', old); localStorage.removeItem('forge.webhook'); }
        link.value = old || await B.call('forge:hookGet') || '';
      } catch (e) { link.value = old; }
      showHook();
    })();
    const pick = h('select', { class: 'botcmd', 'aria-label': 'Embed or design' });
    const send = B.btn('Send to webhook', () => B.run(async () => {
      const a = designs[pick.value];
      if (!a) throw new Error('Add a "Send embed" or "Components v2 card" step first.');
      const title = (a.title || '').trim(), text = (a.text || '').trim();
      if (!title || !text) throw new Error('Fill in the title and text first.');
      if (title.length > 256) throw new Error('The title is over 256 characters.');
      if (text.length > (a.type === 'embed' ? 4096 : 3900)) throw new Error('The text is too long for Discord.');
      const payload = a.type === 'embed' ? { embeds: [{ title, description: text, color: 0x8FB4FF }] }
        : { flags: 32768, components: [{ type: 17, accent_color: 0x8FB4FF, components: [{ type: 10, content: '## ' + title }, { type: 14 }, { type: 10, content: text }] }] };
      await B.call('forge:webhook', link.value.trim(), payload);
      await B.call('forge:hookSet', link.value.trim()).catch(() => {});
      B.toast('Sent');
    }));
    function listDesigns() {
      const chosen = designs[pick.value];
      designs = flows.flatMap(f => f.steps.filter(a => a.type === 'embed' || a.type === 'card'));
      B.clear(pick);
      designs.forEach((a, i) => pick.append(h('option', { value: i }, `${i + 1}. ${a.type === 'embed' ? 'Embed' : 'Card'}: ${a.title || a.text || 'untitled'}`)));
      if (designs.includes(chosen)) pick.value = designs.indexOf(chosen);
    }
    pick.addEventListener('focus', listDesigns);
    function draw() {
      B.clear(list);
      listDesigns();
      flows.forEach((f, i) => {
        list.append(h('div', { class: 'card botcard' },
          h('div', { class: 'bothead' }, h('b', null, KINDS.find(k => k[0] === f.kind)[1]), B.btn('Delete', () => { flows.splice(i, 1); change(); }, { small: true, destructive: true })),
          f.kind === 'join' || f.kind === 'leave' ? input(f, 'channel', 'Channel ID', save) : input(f, 'name', { slash: 'ping', prefix: '!ping', contains: 'hello' }[f.kind], save),
          f.steps.map((a, j) => {
            const view = h('div', { class: 'dpreview' });
            const paint = () => {
              const t = (v, d) => (v || d).replaceAll('{user}', () => '@Div').replaceAll('{server}', () => 'My Server');
              B.clear(view);
              view.append(h('b', null, 'My Bot'), a.type === 'embed' || a.type === 'card'
                ? h('div', { class: 'dembed' }, h('b', null, t(a.title, 'Title')), h('div', null, t(a.text, '...')))
                : h('div', null, t(a.text, '...')));
              if (a.type === 'button') view.append(h('span', { class: 'dbtn' }, a.title || 'Click'));
            };
            const typed = () => { save(); paint(); };
            const shows = a.type === 'message' || a.type === 'embed' || a.type === 'card' || a.type === 'button';
            if (shows) paint();
            const s = STEPS.find(x => x[0] === a.type);
            return h('div', { class: 'forgestep' }, h('span', null, s[1]), a.type === 'embed' || a.type === 'card' || a.type === 'button' ? input(a, 'title', a.type === 'button' ? 'Button label' : 'Title', typed) : null, input(a, 'text', s[2], typed), a.type === 'button' ? input(a, 'reply', 'Reply when clicked', save) : null, input(a, 'ifRole', 'Only if role ID (optional)', save),
              B.btn('Up', () => { if (j) { f.steps.splice(j - 1, 0, f.steps.splice(j, 1)[0]); change(); } }, { small: true, secondary: true }),
              B.btn('Remove', () => { f.steps.splice(j, 1); change(); }, { small: true, secondary: true }), shows ? view : null);
          }),
          h('div', { class: 'bothead' }, STEPS.map(([type, label]) => B.btn(label, () => { f.steps.push({ type, id: Math.random().toString(36).slice(2, 10).padEnd(8, '0') }); change(); }, { small: true, secondary: true })))));
      });
    }
    async function open(n) { await queue; const loaded = await B.run(() => B.call('forge:load', n)); name = n; flows = Array.isArray(loaded) ? loaded : []; draw(); }
    (async () => {
      try {
        const projects = await B.call('projects:list');
        if (!projects.length) { body.append(B.empty('bot', 'No projects yet', 'Create a project, then build its bot here.', 'Go to Projects', () => B.go('projects'))); return; }
        for (const p of projects) select.append(h('option', { value: p.name }, p.name));
        const add = KINDS.map(([kind, label]) => B.btn('New ' + label.toLowerCase(), () => { flows.push({ kind, name: '', steps: [] }); change(); }, { small: true }));
        const exp = B.btn('Export to discord.js', () => B.run(async () => {
          await queue; const made = await B.call('forge:export', name, flows);
          B.toast(made ? 'Exported. Add your token to .env, then run npm install' : 'Exported forge-bot.js. Start it with: node --env-file=.env forge-bot.js');
        }));
        const py = B.btn('Export to Python', () => B.run(async () => {
          await queue; await B.call('forge:export', name, flows, 'py');
          B.toast('Exported. Add your token to .env, run pip install discord.py, then start: python forge_bot.py');
        }), { secondary: true });
        body.append(h('div', { class: 'card botcard' }, select, h('span', { class: 'botstate' }, 'Use {user} and {server} in messages and embeds'), h('div', { class: 'bothead' }, add), exp, py), h('div', { class: 'card botcard' }, link, hookCard, pick, send), list);
        await open(projects[0].name);
      } catch (e) { B.err(e); }
    })();
    return el;
  };
})();
