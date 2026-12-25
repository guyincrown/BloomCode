'use strict';
// Terminal tab (ui/screens/TerminalScreen.kt + terminal/TerminalController.kt). A real shell on this PC, one command at a time,
// with cd / export carried over between commands, Ctrl+C, saved commands and secret redaction.
(function () {
  const { h } = B;
  const T = { out: null, cwd: null, project: null, env: {}, history: [], hi: -1, running: null, seq: 0, saved: [] };
  try { T.saved = JSON.parse(localStorage.getItem('bloom.saved') || 'null') || ['node -v', 'npm install', 'npm start', 'git status']; } catch (e) { T.saved = ['node -v', 'npm install', 'npm start']; }
  const saveSaved = () => { try { localStorage.setItem('bloom.saved', JSON.stringify(T.saved)); } catch (e) {} };

  // core/Redactor.kt
  const SECRET_NAME = /^(.*(TOKEN|SECRET|PASSWORD|PASSWD|API_?KEY|PRIVATE_?KEY|CLIENT_SECRET).*)$/i;
  function redact(text) {
    return text
      .replace(/[MNO][A-Za-z\d_-]{23,25}\.[\w-]{6}\.[\w-]{27,}/g, '[redacted token]')
      .replace(/\bgh[pousr]_[A-Za-z0-9]{30,}\b/g, '[redacted token]').replace(/\bgithub_pat_[A-Za-z0-9_]{30,}\b/g, '[redacted token]')
      .replace(/^([A-Za-z_][A-Za-z0-9_]*)=(.+)$/gm, (m, k, v) => (SECRET_NAME.test(k) ? k + '=[redacted]' : m));
  }
  B.redact = redact;
  const stripAnsi = (s) => s.replace(/\x1b\[[0-9;?]*[ -\/]*[@-~]/g, '').replace(/\x1b\][^\x07]*\x07/g, '').replace(/\r(?!\n)/g, '\n');

  function ensure() {
    if (!T.out) T.out = h('div', { class: 'termout mono selectable' });
    if (T.project !== B.state.project) { T.project = B.state.project; T.cwd = null; }
  }
  async function resetCwd() { if (B.state.project && !T.cwd) { try { T.cwd = await B.call('term:projectDir', B.state.project); } catch (e) { T.cwd = null; } } }
  const line = (txt, cls) => { const el = h('div', { class: cls || '' }, txt); T.out.append(el); T.out.scrollTop = T.out.scrollHeight; return el; };
  const promptText = () => { if (!T.cwd || !T.project) return '>'; const i = T.cwd.indexOf(T.project); return '~' + (i >= 0 ? T.cwd.slice(i + T.project.length).replace(/\\/g, '/') : T.cwd) + ' $'; };

  window.bloom.onTerm((m) => {
    if (!T.running || m.id !== T.running.id) return;
    if (m.kind === 'data') { const t = redact(stripAnsi(m.data)); if (t) { T.out.append(document.createTextNode(t)); T.out.scrollTop = T.out.scrollHeight; } }
    else if (m.kind === 'exit') { if (m.data !== 0) line(`(exit ${m.data})`, 'info'); else line('', ''); T.running = null; B.emit('ide', { type: 'terminalDone' }); refreshBar(); }
  });

  async function exec(raw) {
    const cmd = raw.trim(); if (!cmd && !T.running) return; ensure(); // a bare Enter must reach a waiting program await resetCwd();
    if (!B.state.project) { line('Open a project first.', 'err'); return; }
    if (T.running) { window.bloom.termStdin(T.running.id, raw + '\r\n'); line(raw, 'cmd'); return; }
    if (T.history[T.history.length - 1] !== cmd) T.history.push(cmd); T.hi = -1;
    line(promptText() + ' ' + redact(cmd), 'cmd');
    B.emit('ide', { type: 'terminal', cmd });
    let m;
    if (/^(clear|cls)$/i.test(cmd)) { B.clear(T.out); return; }
    if ((m = /^cd(?:\s+\/d)?\s*(.*)$/i.exec(cmd))) {
      try { T.cwd = await B.call('term:resolveCd', T.cwd, m[1].replace(/^["']|["']$/g, ''), T.project); } catch (e) { line(String(e.message).replace(/^Error invoking remote method '[^']+': (Error: )?/, ''), 'err'); }
      refreshBar(); return;
    }
    if ((m = /^(?:export|set)\s+([A-Za-z_][A-Za-z0-9_]*)=(.*)$/i.exec(cmd))) { T.env[m[1]] = m[2].replace(/^["']|["']$/g, ''); line(m[1] + ' set for this session', 'info'); return; }
    if (/^(unset)\s+(\w+)$/i.test(cmd)) { delete T.env[RegExp.$2]; return; }
    if (/^env$/i.test(cmd)) { line(Object.entries(T.env).map(([k, v]) => k + '=' + v).join('\n') || '(no variables set in this session)', 'info'); return; }
    const id = 't' + (++T.seq); T.running = { id }; refreshBar();
    // Unknown runtimes: say so plainly instead of the raw "not recognized" error.
    const first = cmd.split(/\s+/)[0].toLowerCase().replace(/\.exe$/, '');
    if (['node', 'npm', 'npx', 'python', 'python3', 'pip', 'java', 'javac', 'git', 'go', 'cargo', 'gcc', 'g++', 'kotlinc'].includes(first)) {
      const found = await B.call('term:which', first === 'python3' ? 'python' : first).catch(() => null);
      if (!found) { line(`${first} is not installed or not on PATH. Install it on this PC and restart BloomCode.`, 'err'); T.running = null; refreshBar(); return; }
    }
    window.bloom.termRun(id, cmd, T.cwd, T.env);
    B.emit('ide', { type: 'terminalStart', cmd });
  }
  const interrupt = () => { if (T.running) { window.bloom.termKill(T.running.id); line('^C', 'info'); } };

  let barEl = null, inputEl = null, promptEl = null, savedEl = null, ctrlBtn = null;
  function refreshBar() {
    if (promptEl) promptEl.textContent = T.running ? '▶' : promptText();
    if (ctrlBtn) ctrlBtn.style.display = T.running ? '' : 'none';
  }
  function drawSaved() {
    if (!savedEl) return; B.clear(savedEl);
    for (const c of T.saved) savedEl.append(h('button', { class: 'chip', title: 'Click to run, right-click to remove', onclick: () => exec(c), oncontextmenu: (e) => { e.preventDefault(); T.saved = T.saved.filter(x => x !== c); saveSaved(); drawSaved(); } }, c));
    savedEl.append(h('button', { class: 'chip', title: 'Save the current input as a command', onclick: () => { const v = inputEl.value.trim(); if (!v) return B.toast('Type a command first'); if (!T.saved.includes(v)) { T.saved.push(v); saveSaved(); drawSaved(); } } }, B.icon('plus'), 'Save'));
  }

  B.screens.terminal = function () {
    ensure(); const root = B.screen();
    inputEl = h('input', { spellcheck: 'false', placeholder: B.state.project ? 'Type a command' : 'Open a project first', class: 'mono' });
    promptEl = h('span', { class: 'prompt mono' }); savedEl = h('div', { class: 'saved' });
    ctrlBtn = h('button', { class: 'btn small destructive', style: { display: 'none' }, onclick: interrupt }, B.icon('stop'), 'Ctrl+C');
    inputEl.addEventListener('keydown', (e) => {
      if (e.key === 'Enter') { const v = inputEl.value; inputEl.value = ''; exec(v); }
      else if (e.key === 'ArrowUp') { e.preventDefault(); if (T.history.length) { T.hi = T.hi < 0 ? T.history.length - 1 : Math.max(0, T.hi - 1); inputEl.value = T.history[T.hi]; } }
      else if (e.key === 'ArrowDown') { e.preventDefault(); if (T.hi >= 0) { T.hi++; inputEl.value = T.hi >= T.history.length ? '' : T.history[T.hi]; if (T.hi >= T.history.length) T.hi = -1; } }
      else if (e.ctrlKey && e.key.toLowerCase() === 'c' && T.running && inputEl.selectionStart === inputEl.selectionEnd) { e.preventDefault(); interrupt(); }
    });
    const clearBtn = B.ibtn('trash', 'Clear', () => B.clear(T.out));
    root.append(B.topbar('Terminal', { subtitle: B.state.project ? B.state.project : 'No project open', actions: [ctrlBtn, B.ibtn('folder', 'Show project in Explorer', () => B.state.project && B.call('projects:reveal', B.state.project).catch(B.err)), clearBtn] }),
      h('div', { class: 'body flush' }, h('div', { class: 'term' }, T.out, savedEl, h('div', { class: 'terminput' }, promptEl, inputEl))));
    drawSaved(); resetCwd().then(refreshBar); refreshBar();
    if (!T.out.childNodes.length) line(B.state.project ? 'BloomCode terminal. Commands run on this PC in your project folder. Node, npm, Python and git work if they are installed.' : 'Open a project to use the terminal.', 'info');
    setTimeout(() => { if (B.state.pendingCommand) { const c = B.state.pendingCommand; B.state.pendingCommand = null; exec(c); } inputEl.focus(); }, 60);
    return root;
  };
  B.on('project', () => { if (T.out) { B.clear(T.out); } T.cwd = null; });
  B.termRunning = () => !!T.running;
})();
