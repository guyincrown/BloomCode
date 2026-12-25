'use strict';
// Code tab (ui/CodeScreen.kt, CodeEditor.kt): file tree, tabs, Monaco editor, run/preview.
(function () {
  const { h } = B;
  const base = new URL('../node_modules/monaco-editor/min/', location.href).href;
  let monacoP = null, editor = null, host = null;
  const open = []; // { rel, model, savedAlt, lang, dirty }
  let active = null, treeVisible = true, expanded = new Set(['']), selectedRel = '';
  let lastProject = null, modelSeq = 0;
  // One auto-save timer per file, so typing in one file never cancels the save of another.
  const stopTimer = (f) => clearTimeout(f.timer);
  const autoSaveLater = (f) => { stopTimer(f); if (B.S.autoSave) f.timer = setTimeout(() => save(f), 800); };

  function loadMonaco() {
    if (monacoP) return monacoP;
    monacoP = new Promise((resolve, reject) => {
      if (typeof window.require !== 'function' || !window.require.config) return reject(new Error('Monaco loader missing (run npm install)'));
      window.MonacoEnvironment = { getWorkerUrl: () => 'data:text/javascript;charset=utf-8,' + encodeURIComponent(`self.MonacoEnvironment={baseUrl:'${base}'};importScripts('${base}vs/base/worker/workerMain.js');`) };
      window.require.config({ paths: { vs: base + 'vs' } });
      window.require(['vs/editor/editor.main'], () => resolve(window.monaco), reject);
    });
    return monacoP;
  }
  B.loadMonaco = loadMonaco;
  const rule = (token, c) => ({ token, foreground: c.replace('#', '') });
  function defineThemes(m) {
    const dark = [['keyword', '#C4A1FF'], ['type', '#7FD6C6'], ['string', '#A5D68A'], ['number', '#F2B35C'], ['comment', '#6E6E76'], ['tag', '#FF8A78'], ['attribute.name', '#F2B35C'], ['delimiter', '#9A9AA0'], ['variable.predefined', '#FF8A78'], ['metatag', '#E5C07B']];
    const light = [['keyword', '#7B3FD6'], ['type', '#0E7C70'], ['string', '#3F7D26'], ['number', '#A8620A'], ['comment', '#8E8E94'], ['tag', '#C0432F'], ['attribute.name', '#A8620A'], ['delimiter', '#66666C'], ['variable.predefined', '#C0432F'], ['metatag', '#8A6A00']];
    const cs = getComputedStyle(document.documentElement);
    const bg = cs.getPropertyValue('--editor-bg').trim() || '#000000', sel = cs.getPropertyValue('--selection').trim() || '#3A4A6B';
    const colors = { 'editor.background': bg, 'editorGutter.background': bg, 'editorLineNumber.foreground': cs.getPropertyValue('--gutter').trim(), 'editor.selectionBackground': sel.length === 9 ? sel : sel, 'editorCursor.foreground': cs.getPropertyValue('--accent').trim(), 'editor.lineHighlightBackground': B.isDark() ? '#ffffff0d' : '#0000000b' };
    m.editor.defineTheme('bloom', { base: B.isDark() ? 'vs-dark' : 'vs', inherit: true, rules: (B.isDark() ? dark : light).map(r => rule(r[0], r[1])), colors });
    m.editor.setTheme('bloom');
  }
  function editorOptions() {
    const s = B.S;
    return { fontSize: s.fontSize, tabSize: s.tabSize, insertSpaces: s.useSpaces, lineNumbers: s.lineNumbers ? 'on' : 'off', wordWrap: s.wordWrap ? 'on' : 'off',
      renderLineHighlight: s.highlightLine ? 'line' : 'none', minimap: { enabled: !!s.minimap }, autoIndent: s.autoIndent ? 'advanced' : 'none',
      autoClosingBrackets: s.autoClose ? 'languageDefined' : 'never', autoClosingQuotes: s.autoClose ? 'languageDefined' : 'never', fontFamily: 'Consolas, "Cascadia Mono", ui-monospace, monospace', fontLigatures: false,
      automaticLayout: true, scrollBeyondLastLine: false, smoothScrolling: s.animations, cursorSmoothCaretAnimation: s.animations ? 'on' : 'off', padding: { top: 10, bottom: 10 }, bracketPairColorization: { enabled: true }, roundedSelection: true };
  }
  B.on('settings', () => { if (editor) { editor.updateOptions(editorOptions()); } });
  B.on('theme', () => { if (window.monaco) defineThemes(window.monaco); });

  function isDirty(f) { return f.model.getAlternativeVersionId() !== f.savedAlt; }
  async function save(f) {
    if (!f || !B.state.project || f.model.isDisposed()) return;
    await B.run(async () => { const text = f.model.getValue(), alt = f.model.getAlternativeVersionId(); await B.call('files:write', B.state.project, f.rel, text); if (f.model.isDisposed()) return; f.disk = text; f.savedAlt = alt; f.dirty = isDirty(f); renderTabs(); B.emit('ide', { type: 'saved', file: f.rel, lang: f.lang }); });
  }
  const saveAll = () => Promise.all(open.filter(isDirty).map(save));
  B.saveAll = saveAll;

  async function openFile(rel) {
    selectedRel = rel; const existing = open.find(f => f.rel === rel);
    if (existing) { activate(existing); return; }
    const r = await B.run(() => B.call('files:read', B.state.project, rel)); if (!r) return;
    if (r.tooLarge) { B.toast('Files over 2 MB are not opened in the editor'); return; }
    if (r.binary) { B.toast('Binary files cannot be opened in the editor'); return; }
    const m = await loadMonaco(); const lang = B.langOf(rel.split('/').pop());
    const twin = open.find(f => f.rel === rel); if (twin) { activate(twin); return; } // double click while loading
    // The counter keeps the URI unique after a rename; Uri.from keeps names containing # or ? intact.
    const model = m.editor.createModel(r.text, lang.monaco, m.Uri.from({ scheme: 'file', path: '/' + (++modelSeq) + '/' + B.state.project + '/' + rel }));
    const f = { rel, model, savedAlt: model.getAlternativeVersionId(), lang, dirty: false, disk: r.text };
    model.onDidChangeContent(() => { const d = isDirty(f); if (d !== f.dirty) { f.dirty = d; renderTabs(); } if (f.reloading) return; autoSaveLater(f); if (f === active) B.emit('ide', { type: 'editing', file: f.rel, lang: f.lang }); });
    open.push(f); activate(f);
  }
  function activate(f) {
    active = f; if (editor) editor.setModel(f ? f.model : null);
    renderTabs(); renderEditorBar(); refreshTreeSel(); if (f) B.emit('ide', { type: 'opened', file: f.rel, lang: f.lang });
    localStorage.setItem('bloom.lastfile.' + B.state.project, f ? f.rel : '');
  }
  // Files can change on disk (git pull, branch switch, discard, terminal). Refresh tabs that have no unsaved edits.
  async function reloadClean() {
    for (const f of open.slice()) {
      if (isDirty(f)) continue;
      let r; try { r = await B.call('files:read', B.state.project, f.rel); } catch (e) { if (!isDirty(f) && open.includes(f)) closeFile(f); continue; }
      if (typeof r.text !== 'string' || r.text === f.disk || isDirty(f) || f.model.isDisposed()) continue;
      f.reloading = true; f.model.setValue(r.text); f.reloading = false;
      f.disk = r.text; f.savedAlt = f.model.getAlternativeVersionId(); f.dirty = false; renderTabs();
    }
  }
  async function closeFile(f) {
    stopTimer(f); // otherwise auto-save could write changes the user is about to discard
    if (isDirty(f)) {
      const v = await B.modal((box, close) => box.append(h('h2', null, 'Unsaved changes'), h('p', null, `"${f.rel.split('/').pop()}" has changes that are not saved.`),
        h('div', { class: 'acts' }, h('button', { class: 'tb m', onclick: () => close(undefined) }, 'Cancel'), h('button', { class: 'tb d', onclick: () => close('discard') }, 'Discard'), h('button', { class: 'tb', onclick: () => close('save') }, 'Save'))));
      if (!v) { autoSaveLater(f); return; } if (v === 'save') await save(f);
    }
    const i = open.indexOf(f); if (i < 0) return; open.splice(i, 1); f.model.dispose();
    if (active === f) activate(open[Math.min(i, open.length - 1)] || null); else renderTabs();
    if (!open.length) renderEditorBar();
  }
  async function closeAll() { for (const f of open) { stopTimer(f); f.model.dispose(); } open.length = 0; active = null; if (editor) editor.setModel(null); }

  let tabsEl = null, barEl = null, treeEl = null, titleHost = null;
  function renderTabs() {
    if (!tabsEl) return; B.clear(tabsEl);
    for (const f of open) tabsEl.append(h('div', { class: 'tab' + (f === active ? ' sel' : ''), onclick: () => activate(f), onauxclick: (e) => { if (e.button === 1) closeFile(f); } },
      B.langBadge(f.lang, 18), f.rel.split('/').pop(), f.dirty ? h('span', { class: 'dot' }) : null, h('span', { class: 'x', onclick: (e) => { e.stopPropagation(); closeFile(f); } }, B.icon('x'))));
  }
  function renderEditorBar() {
    if (!barEl) return; B.clear(barEl);
    if (!active) return;
    const pos = editor ? editor.getPosition() : null;
    barEl.append(B.langBadge(active.lang, 18), h('span', null, active.lang.label + ' · ' + active.lang.run), h('span', { style: { flex: 1 } }), h('span', { id: 'cursorpos', class: 'mono' }, pos ? `Ln ${pos.lineNumber}, Col ${pos.column}` : ''));
  }

  function runActive() {
    if (!active) return B.toast('Open a file first');
    saveAll().then(() => {
      const f = active; const name = f.rel;
      if (f.lang.id === 'html') return preview(f.rel);
      const q = '"' + name.replace(/\//g, '\\') + '"';
      const cmd = f.lang.id === 'javascript' ? 'node ' + q : f.lang.id === 'python' ? 'python ' + q : f.lang.id === 'typescript' ? 'npx tsx ' + q : f.lang.id === 'java' ? 'java ' + q : null;
      if (!cmd) return B.toast(f.lang.label + ' has no run command. Use the terminal for compilers you have installed.');
      B.state.pendingCommand = cmd; B.go('terminal');
    });
  }
  async function preview(rel) {
    const abs = await B.run(() => B.call('files:abs', B.state.project, rel)); if (!abs) return;
    const url = 'file:///' + encodeURI(abs.replace(/\\/g, '/')).replace(/#/g, '%23').replace(/\?/g, '%3F');
    const frame = h('iframe', { src: url }); const el = h('div', { class: 'preview' }, B.topbar('Preview', { subtitle: rel, onBack: () => el.remove(), actions: [B.ibtn('refresh', 'Reload', () => { frame.src = url; }), B.ibtn('external', 'Open in browser', () => B.run(() => B.call('files:openInBrowser', B.state.project, rel)))] }), frame);
    document.body.append(el); B.emit('ide', { type: 'build' });
  }

  /* ---- tree ---- */
  const TYPES = [
    { label: 'JavaScript', ext: 'js', starter: "console.log('Hello');\n" }, { label: 'TypeScript', ext: 'ts', starter: "export {};\nconsole.log('Hello');\n" }, { label: 'HTML', ext: 'html', starter: '<!DOCTYPE html>\n<html lang="en">\n<head>\n  <meta charset="UTF-8">\n  <title>Document</title>\n</head>\n<body>\n\n</body>\n</html>\n' },
    { label: 'CSS', ext: 'css', starter: 'body {\n  margin: 0;\n}\n' }, { label: 'Python', ext: 'py', starter: "print('Hello')\n" }, { label: 'Java', ext: 'java', starter: '' }, { label: 'Kotlin', ext: 'kt', starter: '' },
    { label: 'C', ext: 'c', starter: '' }, { label: 'C++', ext: 'cpp', starter: '' }, { label: 'Go', ext: 'go', starter: '' }, { label: 'Rust', ext: 'rs', starter: '' }, { label: 'PHP', ext: 'php', starter: '' },
    { label: 'Ruby', ext: 'rb', starter: '' }, { label: 'Dart', ext: 'dart', starter: '' }, { label: 'Swift', ext: 'swift', starter: '' }, { label: 'Lua', ext: 'lua', starter: '' }, { label: 'Shell', ext: 'sh', starter: '#!/bin/sh\n' },
    { label: 'SQL', ext: 'sql', starter: '' }, { label: 'JSON', ext: 'json', starter: '{\n  \n}\n' }, { label: 'YAML', ext: 'yml', starter: '' }, { label: 'XML', ext: 'xml', starter: '<?xml version="1.0" encoding="UTF-8"?>\n' },
    { label: 'Markdown', ext: 'md', starter: '# Title\n' }, { label: 'package.json', full: 'package.json', starter: '{\n  "name": "app",\n  "version": "1.0.0",\n  "private": true\n}\n' }, { label: '.env', full: '.env', starter: 'DISCORD_TOKEN=\n' },
    { label: '.gitignore', full: '.gitignore', starter: 'node_modules/\n.env\n' }, { label: 'Dockerfile', full: 'Dockerfile', starter: 'FROM node:20-alpine\nWORKDIR /app\nCOPY . .\nCMD ["node", "index.js"]\n' },
  ];
  async function newFileSheet(dirRel) {
    await B.modal((box, close) => {
      let type = null, q = '';
      const name = B.field({ placeholder: 'File name (folders: a/b/file.js)' }); const search = B.field({ placeholder: 'Search file types', icon: 'search', oninput: (v) => { q = v.toLowerCase(); draw(); } });
      const list = h('div', { style: { display: 'flex', flexWrap: 'wrap', gap: '8px', maxHeight: '170px', overflow: 'auto' } }); const starter = h('input', { type: 'checkbox', checked: true });
      const draw = () => { B.clear(list); for (const t of TYPES.filter(t => t.label.toLowerCase().includes(q))) list.append(B.chip(t.label, type === t, () => { type = t; if (t.full) name.input.value = t.full; draw(); })); };
      draw();
      const go = async () => {
        let n = name.input.value.trim(); if (!n) return B.toast('Enter a file name');
        if (type && type.ext && !n.split('/').pop().includes('.')) n += '.' + type.ext;
        const rel = (dirRel ? dirRel + '/' : '') + n;
        try { await B.call('files:create', B.state.project, rel, false, type && starter.checked ? type.starter : ''); close(rel); } catch (e) { B.err(e); }
      };
      name.input.addEventListener('keydown', (e) => { if (e.key === 'Enter') go(); });
      box.append(h('h2', null, 'New file'), name, search, list, h('label', { style: { display: 'flex', gap: '8px', alignItems: 'center' } }, starter, 'Add starter code'),
        h('div', { class: 'acts' }, h('button', { class: 'tb m', onclick: () => close(undefined) }, 'Cancel'), h('button', { class: 'tb', onclick: go }, 'Create')));
      setTimeout(() => name.input.focus(), 30);
    }, { wide: true }).then(async (rel) => { if (rel) { expanded.add(dirRel || ''); await renderTree(); openFile(rel); } });
  }
  async function newFolder(dirRel) {
    const n = await B.prompt('New folder', '', { label: 'Create', placeholder: 'Folder name' }); if (!n) return;
    await B.run(async () => { await B.call('files:create', B.state.project, (dirRel ? dirRel + '/' : '') + n, true); expanded.add(dirRel || ''); renderTree(); });
  }
  function nodeMenu(e, n) {
    e.preventDefault(); const dir = n.dir ? n.rel : n.rel.split('/').slice(0, -1).join('/');
    B.menu(e.clientX, e.clientY, [
      { label: 'New file', icon: 'filePlus', run: () => newFileSheet(dir) }, { label: 'New folder', icon: 'folderPlus', run: () => newFolder(dir) },
      { label: 'Rename', icon: 'edit', run: async () => { const to = await B.prompt('Rename', n.name, { label: 'Rename' }); if (!to || to === n.name) return; const parent = n.rel.split('/').slice(0, -1).join('/'); await B.run(async () => { const next = (parent ? parent + '/' : '') + to; await B.call('files:rename', B.state.project, n.rel, next); // Renaming a folder must move every open file inside it, or saving would recreate the old path.
          for (const f of open.filter(f => f.rel === n.rel || f.rel.startsWith(n.rel + '/'))) {
            f.rel = next + f.rel.slice(n.rel.length); f.lang = B.langOf(f.rel.split('/').pop());
            if (window.monaco) window.monaco.editor.setModelLanguage(f.model, f.lang.monaco);
            if (isDirty(f)) autoSaveLater(f);
          }
          renderTabs(); renderEditorBar(); renderTree(); }); } },
      { label: 'Show in Explorer', icon: 'folder', run: () => B.run(() => B.call('files:reveal', B.state.project, n.rel)) },
      { label: 'Delete', icon: 'trash', destructive: true, run: async () => { if (!(await B.confirm('Delete ' + (n.dir ? 'folder' : 'file') + '?', `"${n.name}" will be removed from this PC.`, 'Delete', true))) return; await B.run(async () => { await B.call('files:delete', B.state.project, n.rel); for (const f of open.filter(f => f.rel === n.rel || f.rel.startsWith(n.rel + '/'))) { f.dirty = false; f.savedAlt = f.model.getAlternativeVersionId(); await closeFile(f); } renderTree(); }); } },
    ]);
  }
  async function renderTree() {
    if (!treeEl || !B.state.project) return;
    const list = treeEl; const frag = document.createDocumentFragment();
    async function walk(rel, depth) {
      let items; try { items = await B.call('files:list', B.state.project, rel || '.'); } catch (e) { return; }
      for (const n of items) {
        if (!B.S.showHiddenFiles && n.name.startsWith('.') && n.name !== '.gitignore' && n.name !== '.env') continue;
        const isOpen = n.dir && expanded.has(n.rel);
        const el = h('div', { class: 'node' + (n.rel === selectedRel ? ' sel' : ''), 'data-rel': n.rel, style: { paddingLeft: 8 + depth * 14 + 'px' },
          onclick: () => { if (n.dir) { isOpen ? expanded.delete(n.rel) : expanded.add(n.rel); renderTree(); } else openFile(n.rel); }, oncontextmenu: (e) => nodeMenu(e, n) },
          n.dir ? B.icon(isOpen ? 'down' : 'right') : B.langBadge(B.langOf(n.name), 16), h('span', { class: 'nm' }, n.name));
        frag.append(el); if (isOpen) await walk(n.rel, depth + 1);
      }
    }
    await walk('', 0); B.clear(list); list.append(frag);
  }
  function refreshTreeSel() { if (!treeEl) return; treeEl.querySelectorAll('.node').forEach(n => n.classList.toggle('sel', n.getAttribute('data-rel') === (active ? active.rel : ''))); }

  /* ---- screen ---- */
  B.screens.code = function () {
    const root = B.screen();
    const project = B.state.project;
    if (!project) { root.append(B.topbar('Code'), B.empty('code', 'No project open', 'Open a project from the Projects tab to start editing.', 'Open Projects', () => B.go('projects'))); return root; }
    if (lastProject !== project) { closeAll(); lastProject = project; expanded = new Set(['']); selectedRel = ''; }
    tabsEl = h('div', { class: 'tabs' }); barEl = h('div', { class: 'editorbar' }); treeEl = h('div', { class: 'list' });
    if (!host) host = h('div', { id: 'monaco' });
    const toggle = () => { treeVisible = !treeVisible; treeCol.style.display = treeVisible ? '' : 'none'; };
    const treeCol = h('div', { class: 'tree', style: { display: treeVisible ? '' : 'none' } },
      h('div', { class: 'hd' }, h('div', { class: 'nm' }, project), B.ibtn('filePlus', 'New file', () => newFileSheet(''), { plain: true, small: true }), B.ibtn('folderPlus', 'New folder', () => newFolder(''), { plain: true, small: true }), B.ibtn('refresh', 'Refresh', () => renderTree(), { plain: true, small: true })), treeEl);
    const empty = h('div', { class: 'empty', style: { display: 'none' } }, h('div', { class: 'circ' }, B.icon('code')), h('h2', null, 'Open a file'), h('p', null, 'Pick a file from the tree, or create a new one.'), B.btn('New file', () => newFileSheet(''), { icon: 'filePlus' }));
    const col = h('div', { class: 'editorcol' }, tabsEl, host, barEl);
    const acts = [
      B.ibtn('undo', 'Undo (Ctrl+Z)', () => editor && editor.trigger('ui', 'undo')), B.ibtn('redo', 'Redo (Ctrl+Y)', () => editor && editor.trigger('ui', 'redo')),
      B.ibtn('search', 'Find (Ctrl+F)', () => editor && editor.trigger('ui', 'actions.find')), B.ibtn('sparkles', 'Format document (Shift+Alt+F)', () => editor && editor.trigger('ui', 'editor.action.formatDocument')),
      B.ibtn('save', 'Save (Ctrl+S)', () => save(active)), B.ibtn('play', 'Run (F5)', runActive), B.ibtn('split', 'Toggle file tree (Ctrl+B)', toggle),
    ];
    root.append(B.topbar('Code', { subtitle: project, actions: acts }), h('div', { class: 'body flush' }, h('div', { class: 'code' }, treeCol, col)));
    root.append(empty);
    renderTabs(); renderEditorBar(); renderTree(); reloadClean();
    loadMonaco().then((m) => {
      if (!editor) {
        defineThemes(m); editor = m.editor.create(host, Object.assign({ model: null, theme: 'bloom' }, editorOptions()));
        editor.addCommand(m.KeyMod.CtrlCmd | m.KeyCode.KeyS, () => save(active));
        editor.onDidChangeCursorPosition((e) => { const el = document.getElementById('cursorpos'); if (el) el.textContent = `Ln ${e.position.lineNumber}, Col ${e.position.column}`; });
      } else { host.style.display = ''; }
      editor.setModel(active ? active.model : null); editor.layout();
      if (!open.length) { const last = localStorage.getItem('bloom.lastfile.' + project); if (last) openFile(last).catch(() => {}); }
    }).catch((e) => { B.clear(col); col.append(B.empty('alert', 'Editor failed to load', String(e.message || e))); });
    return root;
  };
  B.leaveCode = () => { open.forEach(stopTimer); saveAll(); };
  window.addEventListener('keydown', (e) => {
    if (B.state.tab !== 'code') return;
    if (e.key === 'F5') { e.preventDefault(); runActive(); }
    if (e.ctrlKey && e.key.toLowerCase() === 'b') { e.preventDefault(); const t = document.querySelector('.tree'); if (t) { treeVisible = !treeVisible; t.style.display = treeVisible ? '' : 'none'; } }
  });
  window.addEventListener('beforeunload', () => { saveAll(); });
  B.on('project', () => { closeAll(); lastProject = null; }); // also covers delete and re-create under the same name
})();
