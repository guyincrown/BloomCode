'use strict';
// App shell (ui/AppRoot.kt): floating stadium nav, tab switching, welcome + guided tour.
(function () {
  const { h } = B;
  const TABS = [['projects', 'Projects', 'folder'], ['code', 'Code', 'code'], ['terminal', 'Terminal', 'terminal'], ['bots', 'Bots', 'bot'], ['forge', 'BotForge', 'forge'], ['git', 'Git', 'git'], ['hub', 'Hub', 'hub'], ['settings', 'Settings', 'settings']];
  const app = document.getElementById('app'); let nav = null, pill = null, current = null;

  B.go = (tab) => {
    if (B.state.tab === 'code' && tab !== 'code' && B.leaveCode) B.leaveCode();
    const changed = B.state.tab !== tab; B.state.tab = tab; render(); if (changed) B.emit('tab', tab);
  };
  function render() {
    const fn = B.screens[B.state.tab]; if (current) current.remove();
    current = fn(); app.insertBefore(current, nav); movePill(); nav.querySelectorAll('.navtab').forEach(b => b.classList.toggle('sel', b.dataset.k === B.state.tab));
  }
  const RAINBOW = ['#FF4D4D', '#FF9F1C', '#FFD60A', '#34D399', '#38BDF8', '#6366F1', '#A855F7'];
  function movePill() {
    const tab = nav.querySelectorAll('.navtab')[Math.max(0, TABS.findIndex(t => t[0] === B.state.tab))];
    const y = tab.offsetTop + tab.offsetHeight / 2, x = 84, peak = 96, half = 58;
    const arch = `C ${x} ${y - half / 2} ${peak} ${y - half * .45} ${peak} ${y} C ${peak} ${y + half * .45} ${x} ${y + half / 2} ${x} ${y + half}`;
    nav.querySelector('.base').style.d = `path("M ${x} 0 L ${x} ${y - half} ${arch} L ${x} ${nav.clientHeight}")`;
    nav.querySelector('.lit').style.d = `path("M ${x} ${y - half} ${arch}")`;
  }
  function buildNav() {
    pill = document.createElementNS('http://www.w3.org/2000/svg', 'svg'); pill.setAttribute('class', 'string');
    pill.innerHTML = `<defs><linearGradient id="rb" x1="0" y1="0" x2="0" y2="1">${RAINBOW.map((c, i) => `<stop offset="${i / 6}" stop-color="${c}"/>`).join('')}</linearGradient></defs>`
      + '<path class="base" stroke="var(--muted)" stroke-opacity=".3"/><path class="lit" stroke="url(#rb)" stroke-width="3" stroke-linecap="round"/>';
    nav = h('div', { id: 'nav' }, pill, TABS.map(([k, l, i]) => h('button', { class: 'navtab', 'data-k': k, title: l, 'aria-label': l, onclick: () => B.go(k) }, B.icon(i), h('span', null, l))));
    app.append(nav);
    window.addEventListener('resize', movePill);
    window.addEventListener('keydown', (e) => { const t = TABS[+e.key - 1]; if ((e.ctrlKey || e.metaKey) && t && !document.querySelector('.tour')) { e.preventDefault(); B.go(t[0]); } });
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
        h('div', { class: 'dots' }, STEPS.map((_, k) => h('i', { style: k <= i ? `background:${RAINBOW[Math.round(k * 6 / (STEPS.length - 1))]}` : '' }))),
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
    await B.christmasWelcome();
    if (!B.S.tourDone) B.tour();
  }
  start();
})();
