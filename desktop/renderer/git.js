'use strict';
// Git tab (ui/screens/GitScreen.kt): status, stage, commit, push/pull, branches, history. Uses isomorphic-git, no git install needed.
(function () {
  const { h } = B;
  let view = 'changes', selected = null, diffEditor = null;
  const ST = { untracked: ['U', 'untracked'], added: ['A', 'added'], modified: ['M', 'modified'], deleted: ['D', 'deleted'] };

  B.screens.git = function () {
    const root = B.screen(); const project = B.state.project;
    if (!project) { root.append(B.topbar('Git'), B.empty('git', 'No project open', 'Open a project from the Projects tab to use Git.', 'Open Projects', () => B.go('projects'))); return root; }
    const main = h('div', { class: 'body flush' }); const chips = h('div', { class: 'chips' }); const acts = h('div', { style: { display: 'contents' } });
    root.append(B.topbar('Git', { subtitle: project, actions: [acts] }), chips, main);
    if (B._gitOff) B._gitOff();
    const off = window.bloom.onGitProgress((p) => { const e = document.getElementById('gitprog'); if (e) e.textContent = p; });

    async function render() {
      B.clear(main); B.clear(chips); B.clear(acts);
      let repo = false; try { repo = await B.call('git:isRepo', project); } catch (e) {}
      if (!repo) {
        main.append(B.empty('git', 'Not a Git repository', 'Initialize a repository for this project, or clone one from the Hub tab.', 'Initialize repository', () => B.run(async () => { await B.call('git:init', project); B.toast('Repository created'); render(); })));
        return;
      }
      let st; try { st = await B.call('git:status', project); } catch (e) { B.err(e); return; }
      const sub = root.querySelector('.sub'); if (sub) sub.textContent = project + ' · ' + (st.branch || 'detached');
      for (const [k, l, i] of [['changes', 'Changes', 'edit'], ['history', 'History', 'clock'], ['branches', 'Branches', 'branch']]) chips.append(B.chip(l + (k === 'changes' && st.files.length ? ' (' + st.files.length + ')' : ''), view === k, () => { view = k; render(); }, i));
      const busy = async (label, fn) => { B.toast(label + '…'); await B.run(async () => { await fn(); B.toast(label + ' done'); }); render(); };
      acts.append(B.ibtn('refresh', 'Refresh', render),
        B.ibtn('download', 'Pull', () => busy('Pull', async () => { await B.call('git:pull', project, B.S.gitName, B.S.gitEmail); B.emit('ide', { type: 'git', what: 'pull' }); })),
        B.ibtn('upload', 'Push', () => busy('Push', async () => { if (!st.remote) { const u = await B.prompt('Remote URL', '', { placeholder: 'https://github.com/you/repo.git', label: 'Set remote' }); if (!u) throw new Error('No remote set'); await B.call('git:setRemote', project, u); } await B.call('git:push', project); B.emit('ide', { type: 'git', what: 'push' }); })));
      if (view === 'changes') await changes(st); else if (view === 'history') await history(); else await branches(st);
    }

    async function changes(st) {
      const wrap = h('div', { class: 'gitwrap' }); const left = h('div', { class: 'gcol' }); const right = h('div', { class: 'gcol', style: { background: 'var(--editor-bg)' } });
      wrap.append(left, right); main.append(wrap);
      const msg = B.field({ placeholder: 'Commit message', multi: true });
      const list = h('div', { style: { flex: 1, overflow: 'auto' } });
      if (!st.files.length) list.append(h('div', { class: 'muted', style: { padding: '24px', textAlign: 'center' } }, 'Working tree clean'));
      const stagedFiles = st.files.filter(f => f.staged), other = st.files.filter(f => f.unstaged || !f.staged);
      const group = (title, files, stagedGroup) => {
        if (!files.length) return;
        list.append(h('div', { class: 'label', style: { padding: '12px 14px 4px', display: 'flex', alignItems: 'center' } }, h('span', { style: { flex: 1 } }, title + ' · ' + files.length),
          B.btn(stagedGroup ? 'Unstage all' : 'Stage all', () => B.run(async () => { await B.call(stagedGroup ? 'git:unstage' : 'git:stage', project, files.map(f => f.path)); render(); }), { small: true, secondary: true })));
        for (const f of files) {
          const [letter, cls] = ST[f.state] || ['?', 'modified'];
          list.append(h('div', { class: 'gfile' + (selected === f.path ? ' sel' : ''), onclick: () => { selected = f.path; showDiff(right, project, f); list.querySelectorAll('.gfile').forEach(x => x.classList.remove('sel')); event.currentTarget.classList.add('sel'); } },
            h('span', { class: 'st ' + cls }, letter), h('span', { class: 'nm', title: f.path }, f.path),
            h('button', { class: 'ibtn plain sm', title: stagedGroup ? 'Unstage' : 'Stage', onclick: (e) => { e.stopPropagation(); B.run(async () => { await B.call(stagedGroup ? 'git:unstage' : 'git:stage', project, [f.path]); render(); }); } }, B.icon(stagedGroup ? 'back' : 'plus')),
            stagedGroup ? null : h('button', { class: 'ibtn plain sm', title: 'Discard changes', onclick: async (e) => { e.stopPropagation(); if (await B.confirm('Discard changes?', `Changes to "${f.path}" will be lost.`, 'Discard', true)) B.run(async () => { await B.call('git:discard', project, f.path, f.state === 'untracked'); render(); }); } }, B.icon('trash'))));
        }
      };
      group('Staged', stagedFiles, true); group('Changes', other, false);
      const commit = async () => {
        if (!B.S.gitName || !B.S.gitEmail) { B.toast('Set your commit name and email in Settings first'); return; }
        if (!stagedFiles.length && !st.files.length) return B.toast('Nothing to commit');
        await B.run(async () => { if (!stagedFiles.length) await B.call('git:stage', project, st.files.map(f => f.path)); await B.call('git:commit', project, msg.input.value, B.S.gitName, B.S.gitEmail); B.toast('Committed'); B.emit('ide', { type: 'git', what: 'commit' }); render(); });
      };
      left.append(list, h('div', { class: 'commitbox' }, msg, B.btn(stagedFiles.length ? 'Commit staged' : 'Commit all', commit, { icon: 'check' }), h('div', { id: 'gitprog', class: 'muted', style: { fontSize: '12px' } }, st.remote ? 'origin: ' + st.remote : 'No remote yet. Push will ask for one.')));
      right.append(h('div', { class: 'empty' }, h('p', null, 'Select a file to see its changes.')));
      if (selected) { const f = st.files.find(x => x.path === selected); if (f) showDiff(right, project, f); }
    }

    async function history() {
      const col = h('div', { class: 'gcol', style: { margin: '0 12px' } }); main.append(col);
      let log = []; try { log = await B.call('git:log', project); } catch (e) { col.append(B.empty('clock', 'No commits yet', 'Make your first commit from the Changes tab.')); return; }
      if (!log.length) { col.append(B.empty('clock', 'No commits yet', 'Make your first commit from the Changes tab.')); return; }
      for (const c of log) col.append(h('div', { class: 'logrow selectable' }, h('div', { class: 'm' }, c.message.split('\n')[0]), h('div', { class: 's' }, `${c.short} · ${c.author} · ${B.ago(c.time)}`)));
    }

    async function branches(st) {
      const col = h('div', { class: 'gcol', style: { margin: '0 12px', padding: '10px 0' } }); main.append(col);
      let b; try { b = await B.call('git:branches', project); } catch (e) { b = { current: null, list: [] }; }
      col.append(h('div', { style: { padding: '0 14px 10px' } }, B.btn('New branch', async () => { const n = await B.prompt('New branch', '', { placeholder: 'feature/name', label: 'Create' }); if (n) B.run(async () => { await B.call('git:branch', project, n); render(); }); }, { icon: 'plus', small: true })));
      for (const n of b.list) col.append(h('div', { class: 'gfile', onclick: () => { if (n !== b.current) B.run(async () => { await B.call('git:checkout', project, n); B.toast('Switched to ' + n); render(); }); } }, B.icon('branch'), h('span', { class: 'nm' }, n), n === b.current ? B.icon('check') : null));
    }
    render();
    B._gitOff = off;
    return root;
  };

  async function showDiff(host, project, f) {
    B.clear(host); const box = h('div', { style: { flex: 1, minHeight: 0 } }); host.append(box);
    let oldText = '', newText = '';
    try { oldText = f.state === 'untracked' || f.state === 'added' ? '' : await B.call('git:headContent', project, f.path); if (f.state !== 'deleted') { const r = await B.call('files:read', project, f.path); newText = r.text || ''; } } catch (e) {}
    try {
      const m = await B.loadMonaco(); const lang = B.langOf(f.path.split('/').pop());
      if (diffEditor) { try { diffEditor.dispose(); } catch (e) {} }
      diffEditor = m.editor.createDiffEditor(box, { readOnly: true, automaticLayout: true, renderSideBySide: false, fontSize: B.S.fontSize, minimap: { enabled: false }, scrollBeyondLastLine: false });
      diffEditor.setModel({ original: m.editor.createModel(oldText, lang.monaco), modified: m.editor.createModel(newText, lang.monaco) });
    } catch (e) { box.append(h('pre', { class: 'mono selectable', style: { padding: '14px' } }, newText)); }
  }
})();
