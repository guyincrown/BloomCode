'use strict';
// Projects tab (ui/screens/ProjectsScreen.kt)
(function () {
  const { h } = B;
  B.state = { tab: 'projects', project: localStorage.getItem('bloom.project') || null, pendingCommand: null };
  B.setProject = (name) => {
    if (B.state.project === name) return;
    B.state.project = name;
    try { name ? localStorage.setItem('bloom.project', name) : localStorage.removeItem('bloom.project'); } catch (e) {}
    B.emit('project', name);
  };

  async function newProjectSheet(onCreated) {
    await B.modal((box, close) => {
      let chosen = B.TEMPLATES[0];
      const name = B.field({ placeholder: 'Project name' });
      const err = h('div', { class: 'err' });
      const list = h('div', { style: { display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '8px', maxHeight: '300px', overflow: 'auto' } });
      const draw = () => {
        B.clear(list);
        for (const t of B.TEMPLATES) {
          const l = B.langById(t.lang);
          list.append(h('button', { class: 'tilebtn' + (t === chosen ? ' cur' : ''), onclick: () => { chosen = t; draw(); } },
            B.langBadge(l, 34), h('div', { class: 'grow' }, h('div', { class: 'nm' }, t.title), h('div', { class: 'muted', style: { fontSize: '11px', fontWeight: 500 } }, t.description))));
        }
      };
      draw();
      const create = async () => {
        const n = name.input.value.trim();
        if (!n) { err.textContent = 'Enter a name'; return; }
        if (/[\\/:*?"<>|]/.test(n)) { err.textContent = 'Names cannot contain \\ / : * ? " < > |'; return; }
        try { await B.call('projects:create', n, chosen.files); close(n); } catch (e) { err.textContent = String(e.message).replace(/^Error invoking remote method '[^']+': (Error: )?/, ''); }
      };
      name.input.addEventListener('keydown', (e) => { if (e.key === 'Enter') create(); });
      box.append(h('h2', null, 'New project'), name, err, h('div', { class: 'muted' }, 'Template'), list,
        h('div', { class: 'acts' }, h('button', { class: 'tb m', onclick: () => close(undefined) }, 'Cancel'), h('button', { class: 'tb', onclick: create }, 'Create')));
      setTimeout(() => name.input.focus(), 30);
    }, { wide: true }).then(n => { if (n) onCreated(n); });
  }

  B.screens = B.screens || {};
  B.screens.projects = function () {
    const root = B.screen(); const body = h('div', { class: 'body' }); let list = null;
    const open = (n) => { B.setProject(n); B.go('code'); };
    const load = async () => {
      B.clear(body); body.append(B.loading());
      try { list = await B.call('projects:list'); } catch (e) { B.err(e); list = []; }
      B.clear(body);
      if (!list.length) { body.append(B.empty('folder', 'No projects yet', 'Create one from a template, import a ZIP or folder, or clone a repository from the Hub tab.', 'New project', () => newProjectSheet(open))); return; }
      const grid = h('div', { class: 'grid' });
      for (const p of list) {
        const more = h('button', { class: 'ibtn plain sm', title: 'More', onclick: (e) => {
          e.stopPropagation(); const r = e.currentTarget.getBoundingClientRect();
          B.menu(r.left - 140, r.bottom + 4, [
            { label: 'Rename', icon: 'edit', run: async () => { const to = await B.prompt('Rename project', p.name, { label: 'Rename', validate: v => (!v ? 'Enter a name' : /[\\/:*?"<>|]/.test(v) ? 'Invalid characters' : null) }); if (to && to !== p.name) { await B.run(async () => { await B.call('projects:rename', p.name, to); if (B.state.project === p.name) B.setProject(to); load(); }); } } },
            { label: 'Show in Explorer', icon: 'folder', run: () => B.run(() => B.call('projects:reveal', p.name)) },
            { label: 'Export ZIP', icon: 'upload', run: () => B.run(async () => { const f = await B.call('projects:exportZip', p.name); if (f) B.toast('Exported to ' + f); }) },
            { label: 'Delete', icon: 'trash', destructive: true, run: async () => { if (await B.confirm('Delete project?', `"${p.name}" and all its files will be removed from this PC.`, 'Delete', true)) await B.run(async () => { await B.call('projects:delete', p.name); if (B.state.project === p.name) B.setProject(null); load(); }); } },
          ]);
        } }, B.icon('more'));
        grid.append(h('div', { class: 'tilebtn' + (B.state.project === p.name ? ' cur' : ''), style: { cursor: 'pointer' }, onclick: () => open(p.name) },
          h('div', { class: 'badge', style: { width: '40px', height: '40px', background: 'var(--tile-high)', color: 'var(--accent)', borderRadius: '14px' } }, B.icon('folder')),
          h('div', { class: 'grow' }, h('div', { class: 'nm' }, p.name), h('div', { class: 'muted', style: { fontSize: '12px', fontWeight: 500 } }, p.linked ? 'Linked to GitHub' : B.ago(p.mtime))),
          B.state.project === p.name ? B.icon('check') : null, more));
      }
      body.append(grid);
    };
    const importZip = () => B.run(async () => { const n = await B.call('projects:importZip'); if (n) { B.toast('Imported ' + n); open(n); } });
    const importFolder = () => B.run(async () => { const n = await B.call('projects:importFolder'); if (n) { B.toast('Imported ' + n); open(n); } });
    root.append(B.topbar('Projects', { subtitle: B.state.project ? 'Open: ' + B.state.project : undefined, actions: [
      B.ibtn('download', 'Import ZIP', importZip), B.ibtn('folderPlus', 'Import folder', importFolder), B.ibtn('plus', 'New project', () => newProjectSheet(open)),
    ] }));
    if (B.festive()) root.append(B.christmasSnow(), B.christmasBanner());
    root.append(body);
    load();
    return root;
  };
  B.newProjectSheet = newProjectSheet;
})();
