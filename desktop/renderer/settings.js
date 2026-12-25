'use strict';
// Settings tab (ui/screens/SettingsScreen.kt)
(function () {
  const { h } = B;
  const seg = (items, value, onchange) => { const el = h('div', { class: 'seg' }); const draw = (v) => { B.clear(el); for (const [k, l] of items) el.append(h('button', { class: k === v ? 'sel' : '', onclick: () => { onchange(k); draw(k); } }, l)); }; draw(value); return el; };
  const stepper = (value, min, max, onchange, suffix = '') => { const lab = h('span', { style: { minWidth: '44px', textAlign: 'center' } }, value + suffix); let v = value; const set = (n) => { v = Math.min(max, Math.max(min, n)); lab.textContent = v + suffix; onchange(v); }; return h('div', { style: { display: 'flex', alignItems: 'center', gap: '6px' } }, B.ibtn('x', '-', () => set(v - 1), { small: true }), lab, B.ibtn('plus', '+', () => set(v + 1), { small: true })); };
  const sw = (icon, title, sub, key, extra) => B.switchRow(icon, title, sub, !!B.S[key], (v) => { B.set(key, v); if (extra) extra(v); });

  B.screens.settings = function () {
    const root = B.screen(); const body = h('div', { class: 'body' });
    const accents = h('div', { class: 'accents' });
    const drawAccents = () => { B.clear(accents); B.ACCENTS.forEach((a, i) => accents.append(h('button', { title: a[0], class: i === B.S.accent ? 'sel' : '', style: { background: B.isDark() ? a[1] : a[2] }, onclick: () => { B.set('accent', i); drawAccents(); } }))); };
    drawAccents();
    body.append(
      B.label('Appearance'),
      B.card(B.row('eye', 'Theme', 'System, dark or light', { trailing: seg([[0, 'System'], [1, 'Dark'], [2, 'Light']], B.S.themeMode, (v) => { B.set('themeMode', v); drawAccents(); }) }),
        h('div', { class: 'label', style: { padding: '8px 18px 0' } }, 'Accent colour'), accents,
        sw('settings', 'Black background', 'Pure black canvas in dark mode', 'amoled'), sw('zap', 'Animations', 'Springs, fades and the sliding tab pill', 'animations'), sw('zap', 'Christmas theme', 'Red accent and snow from 1 December to 6 January', 'christmas')),
      B.label('Editor'),
      B.card(B.row('code', 'Font size', 'Editor text size', { trailing: stepper(B.S.fontSize, 10, 28, v => B.set('fontSize', v)) }), B.row('code', 'Tab size', 'Spaces per indent', { trailing: stepper(B.S.tabSize, 2, 8, v => B.set('tabSize', v)) }),
        sw('code', 'Indent with spaces', 'Off uses tab characters', 'useSpaces'), sw('code', 'Line numbers', null, 'lineNumbers'), sw('code', 'Word wrap', 'Wrap long lines', 'wordWrap'), sw('code', 'Auto indent', null, 'autoIndent'),
        sw('code', 'Auto close brackets and quotes', null, 'autoClose'), sw('save', 'Auto save', 'Saves 0.8 s after you stop typing', 'autoSave'), sw('code', 'Highlight current line', null, 'highlightLine'), sw('split', 'Minimap', 'Overview of the whole file', 'minimap'),
        sw('eye', 'Show hidden files', 'Dot files in the file tree', 'showHiddenFiles', () => B.emit('tree'))),
      B.label('Git identity'),
      B.card(h('div', { style: { padding: '10px 14px', display: 'flex', flexDirection: 'column', gap: '10px' } },
        B.field({ placeholder: 'Name', icon: 'user', value: B.S.gitName, oninput: v => B.set('gitName', v) }), B.field({ placeholder: 'Email', icon: 'git', value: B.S.gitEmail, oninput: v => B.set('gitEmail', v) }))),
      B.label('Discord Rich Presence'), B.card(...B.rpcSettingsRows()),
      B.label('Help'),
      B.card(B.row('play2', 'App tour', 'Meet Bloom and see every tab again', { onclick: () => B.tour() }),
        B.row('folder', 'Projects folder', 'Open the folder where your projects live', { onclick: () => B.call('app:revealRoot').catch(B.err) })),
      B.label('About'),
      B.card(B.row('info', 'BloomCode for PC', 'Version ' + (B.info ? B.info.version : '1.0.0') + ' · Developer: guyincrown'), B.row('external', 'Discord community', 'discord.gg/a5MYaZCCdk', { onclick: () => B.call('app:openExternal', 'https://discord.gg/a5MYaZCCdk') })),
      h('div', { style: { height: '24px' } }));
    root.append(B.topbar('Settings', { subtitle: 'Customise BloomCode' }), body); return root;
  };
})();
