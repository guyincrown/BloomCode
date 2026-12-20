'use strict';
// App shell (ui/AppRoot.kt): floating stadium nav, tab switching, welcome + guided tour.
(function () {
  const { h } = B;
  const TABS = [['projects', 'Projects', 'folder'], ['code', 'Code', 'code'], ['terminal', 'Terminal', 'terminal'], ['git', 'Git', 'git'], ['hub', 'Hub', 'hub'], ['settings', 'Settings', 'settings']];
  const app = document.getElementById('app'); let nav = null, pill = null, current = null;

  B.go = (tab) => {
    if (B.state.tab === 'code' && tab !== 'code' && B.leaveCode) B.leaveCode();
    const changed = B.state.tab !== tab; B.state.tab = tab; render(); if (changed) B.emit('tab', tab);
  };
  function render() {
    const fn = B.screens[B.state.tab]; if (current) current.remove();
    current = fn(); app.insertBefore(current, nav); movePill(); nav.querySelectorAll('.navtab').forEach(b => b.classList.toggle('sel', b.dataset.k === B.state.tab));
  }
  function movePill() {
    const i = Math.max(0, TABS.findIndex(t => t[0] === B.state.tab)); const slot = (nav.clientWidth - 12) / TABS.length;
    const left = 6 + i * slot + 2, w = slot - 4; pill.style.transition = B.S.animations ? 'left .32s cubic-bezier(.3,1.3,.5,1), width .32s cubic-bezier(.3,1.3,.5,1)' : 'none'; pill.style.left = left + 'px'; pill.style.width = w + 'px';
  }
  function buildNav() {
    pill = h('div', { class: 'pill' });
    nav = h('div', { id: 'nav' }, pill, TABS.map(([k, l, i]) => h('button', { class: 'navtab', 'data-k': k, title: l, 'aria-label': l, onclick: () => B.go(k) }, B.icon(i))));
    app.append(nav);
  }

  /* ---- tour ---- */
  const STEPS = [
    ["Hi, I'm Bloom!", "Welcome to BloomCode. I'll walk you through every tab. Click Next, or Skip if you'd rather explore yourself.", null],
    ['Projects', 'Home base. Create a project from a template, import a ZIP or a folder, or clone a repository from GitHub. Projects live in Documents\\BloomCode.', 'projects'],
    ['Code', 'Open files from the file tree, edit with syntax highlighting and autocomplete, and use Ctrl+F to find and replace. Ctrl+S saves, F5 runs.', 'code'],
    ['Terminal', 'A real terminal on your PC, starting in your project folder. Node, npm, Python and git work if they are installed. Save the commands you use often.', 'terminal'],
    ['Git', 'See your changes, stage, commit, push and pull. No git install needed. Sign in to GitHub in the Hub first.', 'git'],
    ['Hub', 'Browse repositories, watch GitHub Actions, manage Pages, releases and secrets, and search code.', 'hub'],
    ['Settings', 'Pick the theme and accent colour, tune the editor, set your commit name and email, and control Discord Rich Presence.', 'settings'],
    ["You're ready!", 'Create your first project and start coding. You can replay this tour from Settings.', 'projects'],
  ];
  const MOODS = ['wave', 'present', 'talk', 'think', 'nod', 'present', 'talk', 'cheer'];
  B.tour = function () {
    const back = B.state.tab; let i = 0;
    const el = h('div', { class: 'tour' }); document.body.append(el);
    const done = () => { el.remove(); B.set('tourDone', true); B.go(back); };
    const draw = () => {
      const [t, b, tab] = STEPS[i]; if (tab) B.go(tab);
      B.clear(el); el.append(h('div', { class: 'box' }, (() => { const m = B.mascot({ size: 150, mood: MOODS[i] || 'wave', talking: true }); setTimeout(() => m.setTalking && m.setTalking(false), 1800); return m; })(), h('h2', null, t), h('p', null, b),
        h('div', { class: 'dots' }, STEPS.map((_, k) => h('i', { class: k === i ? 'on' : '' }))),
        h('div', { class: 'acts' }, i < STEPS.length - 1 ? B.btn('Skip', done, { secondary: true }) : null, i > 0 ? B.btn('Back', () => { i--; draw(); }, { secondary: true }) : null, B.btn(i === STEPS.length - 1 ? 'Done' : 'Next', () => { if (i === STEPS.length - 1) done(); else { i++; draw(); } }))));
    };
    draw();
  };
  function welcome() {
    return B.modal((box, close) => {
      box.append(h('div', { style: { display: 'flex', flexDirection: 'column', alignItems: 'center', gap: '10px', textAlign: 'center' } }, B.mascot({ size: 130, mood: 'wave' }), h('h2', null, 'Welcome to BloomCode'),
        h('p', null, 'The mobile IDE, now on your PC. Same look, same tabs, with a real terminal.'), B.btn('Get started', () => close(true))));
    }, { dismiss: false });
  }

  async function start() {
    B.applyTheme(); matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => { if (B.S.themeMode === 0) B.applyTheme(); });
    B.info = await B.call('app:info').catch(() => null);
    buildNav(); B.go(B.state.project ? 'code' : 'projects');
    window.addEventListener('resize', movePill);
    if (!B.S.welcomeDone) { await welcome(); B.set('welcomeDone', true); }
    if (!B.S.tourDone) B.tour();
  }
  start();
})();
