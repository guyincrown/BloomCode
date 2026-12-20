'use strict';
// Hub tab (ui/screens/HubScreen.kt + Hub*.kt): GitHub account, repos, Actions, Pages, Releases, Secrets, Search.
(function () {
  const { h } = B;
  const SECTIONS = [['profile', 'Profile', 'user'], ['account', 'GitHub', 'login'], ['repos', 'Repos', 'folder'], ['actions', 'Actions', 'play2'], ['pages', 'Pages', 'globe'],
    ['releases', 'Releases', 'tag'], ['secrets', 'Secrets', 'lock'], ['search', 'Search', 'search'], ['bot', 'Bot', 'bot'], ['server', 'Server', 'server'], ['settings', 'Hub settings', 'settings']];
  const H = B.hub = { section: localStorage.getItem('bloom.hubsection') || 'profile', login: null, user: null, repo: localStorage.getItem('bloom.hubrepo') || null, signedIn: null, device: null };

  async function gh(method, url, body) {
    const r = await B.call('gh:api', method, url, body);
    if (!r.ok) throw new Error((r.json && r.json.message) || ('GitHub returned ' + r.status));
    return r.json;
  }
  B.gh = gh;
  const setRepo = (full) => { H.repo = full; try { full ? localStorage.setItem('bloom.hubrepo', full) : localStorage.removeItem('bloom.hubrepo'); } catch (e) {} };
  async function refreshUser() {
    H.signedIn = await B.call('gh:hasToken').catch(() => false);
    if (H.signedIn) { try { H.user = await gh('GET', '/user'); H.login = H.user.login; } catch (e) { H.user = null; H.login = null; if (/Bad credentials/i.test(e.message)) H.signedIn = false; } } else { H.user = null; H.login = null; }
  }
  const needRepo = () => h('div', { class: 'pad' }, B.empty('folder', 'Pick a repository', 'Choose a repository in the Repos section first.', 'Open Repos', () => { H.section = 'repos'; B.go('hub'); }));
  const needSignIn = (go) => B.empty('login', 'Sign in to GitHub', 'Sign in under the GitHub section to use this page.', 'Sign in', () => { H.section = 'account'; B.go('hub'); });

  B.screens.hub = function () {
    const root = B.screen(); const main = h('div', { class: 'hubmain' }); const nav = h('div', { class: 'hubnav' });
    const draw = () => {
      B.clear(nav);
      for (const [k, l, i] of SECTIONS) nav.append(h('button', { class: H.section === k ? 'sel' : '', onclick: () => { H.section = k; try { localStorage.setItem('bloom.hubsection', k); } catch (e) {} draw(); show(); B.emit('ide', { type: 'hub', page: k, repo: H.repo }); } }, B.icon(i), l));
    };
    const show = async () => {
      B.clear(main); main.append(B.loading());
      if (H.signedIn === null) await refreshUser();
      const f = SECTION_FN[H.section]; B.clear(main);
      try { await f(main); } catch (e) { B.clear(main); main.append(B.empty('alert', 'Something went wrong', String(e.message || e).replace(/^Error invoking remote method '[^']+': (Error: )?/, ''), 'Retry', show)); }
    };
    root.append(B.topbar('Hub', { subtitle: [H.user && H.user.name, H.login && '@' + H.login].filter(Boolean).join(' · ') || undefined, actions: [B.ibtn('refresh', 'Refresh', async () => { H.signedIn = null; show(); })] }),
      h('div', { class: 'body flush' }, h('div', { class: 'hubwrap' }, nav, main)));
    draw(); show(); return root;
  };

  const rerender = () => B.go('hub');
  const link = (url) => B.call('app:openExternal', url).catch(() => {});

  const SECTION_FN = {
    async profile(el) {
      if (!H.signedIn) return el.append(needSignIn());
      const u = H.user; if (!u) return el.append(B.loading());
      el.append(h('div', { class: 'card', style: { padding: '20px', display: 'flex', gap: '18px', alignItems: 'center' } },
        h('img', { src: u.avatar_url, style: { width: '72px', height: '72px', borderRadius: '50%' } }),
        h('div', { style: { flex: 1, minWidth: 0 } }, h('div', { style: { fontSize: '22px' } }, u.name || u.login), h('div', { class: 'muted' }, '@' + u.login), u.bio ? h('div', { class: 'muted', style: { marginTop: '6px', fontWeight: 500 } }, u.bio) : null),
        B.btn('Open on GitHub', () => link(u.html_url), { secondary: true, icon: 'external' })),
        B.label('Stats'), B.card(B.row('folder', u.public_repos + ' public repositories', u.total_private_repos != null ? u.total_private_repos + ' private' : undefined), B.row('user', u.followers + ' followers', u.following + ' following')));
    },
    async account(el) {
      if (H.signedIn) {
        el.append(B.card(B.row('user', H.login ? '@' + H.login : 'Signed in to GitHub', 'Used for the Git tab and the Hub'),
          B.row('logout', 'Sign out', 'Removes the token from this PC', { onclick: async () => { await B.run(() => B.call('gh:signOut')); H.signedIn = false; H.user = null; H.login = null; rerender(); } })),
          h('p', { class: 'muted pad', style: { fontWeight: 500 } }, 'The token is stored encrypted with Windows (DPAPI). It is never written into a project folder, a commit or a backup.'));
        return;
      }
      const box = h('div', { class: 'card', style: { padding: '18px', display: 'flex', flexDirection: 'column', gap: '12px' } });
      el.append(B.label('Sign in'), box);
      if (!H.device) box.append(h('div', { class: 'muted' }, 'Sign in with GitHub to use repositories, Actions, Pages and releases. Git push/pull use the same sign-in.'), B.btn('Sign in with GitHub', async () => {
        try { H.device = await B.call('gh:deviceStart'); } catch (e) { return B.err(e); }
        link(H.device.uri); pollDevice(); rerender();
      }, { icon: 'login' }));
      else box.append(h('div', { class: 'muted' }, 'Enter this code on GitHub'), h('div', { class: 'mono', style: { fontSize: '34px', letterSpacing: '4px' } }, H.device.userCode),
        h('div', { style: { display: 'flex', gap: '8px', flexWrap: 'wrap' } }, B.btn('Copy code', () => { B.call('app:copy', H.device.userCode); B.toast('Code copied'); }, { icon: 'copy', secondary: true }), B.btn('Open github.com/login/device', () => link(H.device.uri), { icon: 'external', secondary: true }), B.btn('Cancel', () => { H.device = null; rerender(); }, { secondary: true })),
        h('div', { class: 'muted' }, 'Waiting for you to approve…'));
      const pat = B.field({ placeholder: 'Personal access token (repo, workflow)', secret: true, icon: 'lock' });
      el.append(B.label('Or use a personal access token'), h('div', { class: 'card', style: { padding: '14px', display: 'flex', gap: '10px' } }, pat, B.btn('Save', async () => { if (!pat.input.value.trim()) return; await B.run(async () => { await B.call('gh:setToken', pat.input.value.trim()); H.signedIn = null; B.toast('Signed in'); rerender(); }); })));
    },
    async repos(el) {
      if (!H.signedIn) return el.append(needSignIn());
      const list = h('div'); const q = B.field({ placeholder: 'Filter repositories', icon: 'search' });
      const acts = h('div', { style: { display: 'flex', gap: '8px', padding: '0 4px 10px' } }, B.btn('New repository', () => newRepo(), { icon: 'plus', small: true }));
      el.append(h('div', { style: { padding: '0 4px 10px' } }, q), acts, list);
      const repos = await gh('GET', '/user/repos?per_page=100&sort=pushed&affiliation=owner,collaborator,organization_member');
      const draw = () => {
        B.clear(list); const f = q.input.value.toLowerCase();
        for (const r of repos.filter(r => r.full_name.toLowerCase().includes(f))) list.append(h('div', { class: 'listitem click', onclick: () => { setRepo(r.full_name); draw(); B.toast('Selected ' + r.full_name); } },
          B.icon(H.repo === r.full_name ? 'check' : 'folder'), h('div', { class: 'grow' }, h('div', { class: 't' }, r.full_name), h('div', { class: 's' }, (r.description || 'No description') + ' · pushed ' + B.ago(Date.parse(r.pushed_at)))),
          r.private ? h('span', { class: 'tag' }, 'Private') : null,
          B.ibtn('download', 'Clone into BloomCode', (e) => { e.stopPropagation(); B.run(async () => { B.toast('Cloning…'); const n = await B.call('git:clone', r.clone_url, r.name); B.setProject(n); B.toast('Cloned ' + n); B.go('code'); }); }, { small: true }),
          B.ibtn('external', 'Open on GitHub', (e) => { e.stopPropagation(); link(r.html_url); }, { small: true })));
      };
      q.input.addEventListener('input', draw); draw();
      async function newRepo() {
        await B.modal((box, close) => {
          const name = B.field({ placeholder: 'Repository name' }), desc = B.field({ placeholder: 'Description (optional)' }); let priv = true;
          box.append(h('h2', null, 'New repository'), name, desc, B.switchRow('lock', 'Private', 'Only you can see it', true, v => { priv = v; }),
            h('div', { class: 'acts' }, h('button', { class: 'tb m', onclick: () => close(undefined) }, 'Cancel'), h('button', { class: 'tb', onclick: async () => { if (!name.input.value.trim()) return; try { const r = await gh('POST', '/user/repos', { name: name.input.value.trim(), description: desc.input.value.trim(), private: priv }); close(r); } catch (e) { B.err(e); } } }, 'Create')));
        }).then(r => { if (r) { setRepo(r.full_name); B.toast('Created ' + r.full_name); rerender(); } });
      }
    },
    async actions(el) {
      if (!H.signedIn) return el.append(needSignIn()); if (!H.repo) return el.append(needRepo());
      el.append(h('div', { class: 'label', style: { paddingTop: 0 } }, H.repo));
      const d = await gh('GET', `/repos/${H.repo}/actions/runs?per_page=30`); const runs = d.workflow_runs || [];
      if (!runs.length) return el.append(B.empty('play2', 'No workflow runs', 'This repository has no GitHub Actions runs yet.'));
      for (const r of runs) {
        const ok = r.conclusion === 'success', bad = r.conclusion === 'failure', run = r.status !== 'completed';
        el.append(h('div', { class: 'listitem click', onclick: () => link(r.html_url) }, B.icon(run ? 'clock' : ok ? 'check' : bad ? 'alert' : 'stop'), h('div', { class: 'grow' }, h('div', { class: 't' }, r.display_title || r.name), h('div', { class: 's' }, `${r.name} · ${r.head_branch} · #${r.run_number} · ${B.ago(Date.parse(r.created_at))}`)),
          h('span', { class: 'tag ' + (ok ? 'ok' : bad ? 'bad' : 'warn') }, run ? r.status : r.conclusion || 'done'),
          run ? B.ibtn('stop', 'Cancel run', (e) => { e.stopPropagation(); B.run(async () => { await gh('POST', `/repos/${H.repo}/actions/runs/${r.id}/cancel`); B.toast('Cancelling…'); setTimeout(rerender, 1200); }); }, { small: true })
            : B.ibtn('refresh', bad ? 'Re-run failed jobs' : 'Re-run', (e) => { e.stopPropagation(); B.run(async () => { await gh('POST', `/repos/${H.repo}/actions/runs/${r.id}/${bad ? 'rerun-failed-jobs' : 'rerun'}`); B.toast('Re-running…'); B.emit('ide', { type: 'build' }); setTimeout(rerender, 1200); }); }, { small: true })));
      }
    },
    async pages(el) {
      if (!H.signedIn) return el.append(needSignIn()); if (!H.repo) return el.append(needRepo());
      let p = null; const r = await B.call('gh:api', 'GET', `/repos/${H.repo}/pages`);
      if (r.ok) p = r.json;
      el.append(h('div', { class: 'label', style: { paddingTop: 0 } }, H.repo));
      if (!p) return el.append(B.empty('globe', 'Pages is off', 'Publish this repository as a website from the main branch.', 'Enable Pages', () => B.run(async () => { const rr = await B.call('gh:api', 'POST', `/repos/${H.repo}/pages`, { source: { branch: 'main', path: '/' } }); if (!rr.ok) throw new Error((rr.json && rr.json.message) || 'Could not enable Pages'); B.toast('Pages enabled'); rerender(); })));
      el.append(B.card(B.row('globe', p.html_url || 'Pages site', 'Status: ' + p.status, { onclick: () => p.html_url && link(p.html_url) }), B.row('branch', 'Source', (p.source && p.source.branch) + ' ' + (p.source && p.source.path)),
        B.row('trash', 'Disable Pages', 'Takes the site offline', { onclick: async () => { if (await B.confirm('Disable Pages?', 'The site will go offline.', 'Disable', true)) B.run(async () => { await gh('DELETE', `/repos/${H.repo}/pages`); rerender(); }); } })));
    },
    async releases(el) {
      if (!H.signedIn) return el.append(needSignIn()); if (!H.repo) return el.append(needRepo());
      el.append(h('div', { style: { display: 'flex', alignItems: 'center', padding: '0 4px 10px', gap: '8px' } }, h('div', { class: 'label', style: { padding: 0, flex: 1 } }, H.repo), B.btn('New release', () => newRelease(), { icon: 'plus', small: true })));
      const rels = await gh('GET', `/repos/${H.repo}/releases?per_page=30`);
      if (!rels.length) el.append(B.empty('tag', 'No releases', 'Create the first release for this repository.'));
      for (const r of rels) el.append(h('div', { class: 'listitem click', onclick: () => link(r.html_url) }, B.icon('tag'), h('div', { class: 'grow' }, h('div', { class: 't' }, r.name || r.tag_name), h('div', { class: 's' }, `${r.tag_name} · ${r.assets.length} asset(s) · ${B.ago(Date.parse(r.published_at || r.created_at))}`)), r.prerelease ? h('span', { class: 'tag' }, 'Pre-release') : null, r.draft ? h('span', { class: 'tag' }, 'Draft') : null,
        B.ibtn('trash', 'Delete release', (e) => { e.stopPropagation(); B.confirm('Delete release?', r.tag_name, 'Delete', true).then(ok => ok && B.run(async () => { await gh('DELETE', `/repos/${H.repo}/releases/${r.id}`); rerender(); })); }, { small: true })));
      async function newRelease() {
        await B.modal((box, close) => {
          const tag = B.field({ placeholder: 'Tag (v1.0.0)' }), name = B.field({ placeholder: 'Title' }), body = B.field({ placeholder: 'Release notes', multi: true }); let pre = false;
          box.append(h('h2', null, 'New release'), tag, name, body, B.switchRow('alert', 'Pre-release', null, false, v => { pre = v; }),
            h('div', { class: 'acts' }, h('button', { class: 'tb m', onclick: () => close(undefined) }, 'Cancel'), h('button', { class: 'tb', onclick: async () => { if (!tag.input.value.trim()) return; try { await gh('POST', `/repos/${H.repo}/releases`, { tag_name: tag.input.value.trim(), name: name.input.value.trim() || tag.input.value.trim(), body: body.input.value, prerelease: pre }); close(true); } catch (e) { B.err(e); } } }, 'Publish')));
        }).then(ok => { if (ok) { B.toast('Release published'); rerender(); } });
      }
    },
    async secrets(el) {
      if (!H.signedIn) return el.append(needSignIn()); if (!H.repo) return el.append(needRepo());
      el.append(h('div', { style: { display: 'flex', alignItems: 'center', padding: '0 4px 10px', gap: '8px' } }, h('div', { class: 'label', style: { padding: 0, flex: 1 } }, H.repo + ' · Actions secrets'), B.btn('Add secret', () => setSecret(''), { icon: 'plus', small: true })));
      const d = await gh('GET', `/repos/${H.repo}/actions/secrets`);
      if (!d.secrets.length) el.append(B.empty('lock', 'No secrets', 'Secret values are write-only: GitHub never shows them again.'));
      for (const s of d.secrets) el.append(h('div', { class: 'listitem' }, B.icon('lock'), h('div', { class: 'grow' }, h('div', { class: 't mono' }, s.name), h('div', { class: 's' }, 'Updated ' + B.ago(Date.parse(s.updated_at)))),
        B.ibtn('edit', 'Update value', () => setSecret(s.name), { small: true }), B.ibtn('trash', 'Delete', () => B.confirm('Delete secret?', s.name, 'Delete', true).then(ok => ok && B.run(async () => { await gh('DELETE', `/repos/${H.repo}/actions/secrets/${s.name}`); rerender(); })), { small: true })));
      async function setSecret(existing) {
        await B.modal((box, close) => {
          const name = B.field({ placeholder: 'SECRET_NAME', value: existing }), val = B.field({ placeholder: 'Value', secret: true });
          box.append(h('h2', null, existing ? 'Update secret' : 'New secret'), name, val, h('p', null, 'The value is encrypted on this PC before it is sent. Secret names and values are never sent to Discord.'),
            h('div', { class: 'acts' }, h('button', { class: 'tb m', onclick: () => close(undefined) }, 'Cancel'), h('button', { class: 'tb', onclick: async () => {
              const n = name.input.value.trim(); if (!/^[A-Za-z_][A-Za-z0-9_]*$/.test(n) || !val.input.value) return B.toast('Use letters, digits and _ for the name');
              try { const k = await gh('GET', `/repos/${H.repo}/actions/secrets/public-key`); const enc = await B.call('gh:sealSecret', k.key, val.input.value); await gh('PUT', `/repos/${H.repo}/actions/secrets/${n}`, { encrypted_value: enc, key_id: k.key_id }); close(true); } catch (e) { B.err(e); } } }, 'Save')));
        }).then(ok => { if (ok) { B.toast('Secret saved'); rerender(); } });
      }
    },
    async search(el) {
      if (!H.signedIn) return el.append(needSignIn());
      const out = h('div'); const q = B.field({ placeholder: H.repo ? 'Search code in ' + H.repo : 'Search code in your repositories', icon: 'search', onenter: go });
      el.append(h('div', { style: { padding: '0 4px 10px' } }, q), out);
      async function go(v) {
        v = (v || '').trim(); if (!v) return; B.clear(out); out.append(B.loading());
        try {
          const qs = encodeURIComponent(v + (H.repo ? ' repo:' + H.repo : ' user:' + H.login)); const d = await gh('GET', `/search/code?q=${qs}&per_page=30`); B.clear(out);
          if (!d.items.length) out.append(B.empty('search', 'No results', 'Nothing matched your search.'));
          for (const it of d.items) out.append(h('div', { class: 'listitem click', onclick: () => link(it.html_url) }, B.langBadge(B.langOf(it.name), 30), h('div', { class: 'grow' }, h('div', { class: 't' }, it.path), h('div', { class: 's' }, it.repository.full_name))));
          B.emit('ide', { type: 'hubSearch' });
        } catch (e) { B.clear(out); out.append(B.empty('alert', 'Search failed', e.message)); }
      }
    },
    async bot(el) { el.append(B.empty('bot', 'Bot', 'This part of the Hub is not built yet. It arrives in the next update.')); },
    async server(el) { el.append(B.empty('server', 'Server', 'This part of the Hub is not built yet. It arrives in the next update.')); },
    async settings(el) {
      el.append(B.label('Active repository'), B.card(B.row('folder', H.repo || 'None selected', 'Used by Actions, Pages, Releases, Secrets and Search', { onclick: () => { H.section = 'repos'; rerender(); } }),
        H.repo ? B.row('x', 'Clear selection', null, { onclick: () => { setRepo(null); rerender(); } }) : null));
    },
  };

  async function pollDevice() {
    const d = H.device; if (!d) return; const end = Date.now() + d.expiresIn * 1000; let wait = d.interval;
    while (H.device === d && Date.now() < end) {
      await new Promise(r => setTimeout(r, wait * 1000));
      if (H.device !== d) return;
      try {
        const r = await B.call('gh:devicePoll', d.deviceCode);
        if (r.done) { H.device = null; H.signedIn = null; B.toast('Signed in to GitHub'); if (B.state.tab === 'hub') rerender(); return; }
        if (r.error === 'slow_down') wait += 5; else if (r.error !== 'authorization_pending') { H.device = null; B.toast('Sign-in failed: ' + r.error); if (B.state.tab === 'hub') rerender(); return; }
      } catch (e) { /* network hiccup, keep polling */ }
    }
    H.device = null; if (B.state.tab === 'hub') rerender();
  }
})();
