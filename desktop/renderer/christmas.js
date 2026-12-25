'use strict';
// Christmas 2026 (ui/components/Christmas.kt): 1 December to 6 January, while the "Christmas theme" setting is on.
(function () {
  const { h } = B;
  const SEEN = 'bloom.welcome2026Seen';
  // Read before the welcome sheet runs: true means BloomCode was already used on this PC, so this launch is an update.
  const updated = B.S.welcomeDone === true;
  const inSeason = (d = new Date()) => d.getMonth() === 11 || (d.getMonth() === 0 && d.getDate() <= 6);
  B.festive = () => B.S.christmas !== false && inSeason();

  /* ---------- scene, drawn in code ---------- */
  const rand = (seed) => () => (seed = (seed * 16807) % 2147483647) / 2147483647;
  function scene(canvas, still) {
    const screen = canvas.getContext('2d', { alpha: false }), back = document.createElement('canvas'), r = rand(25);
    let g = screen;
    const stars = Array.from({ length: 70 }, () => [r(), r() * 0.65, 0.5 + r() * 1.3, r() * 6.28]);
    const flakes = Array.from({ length: 80 }, () => [r(), r(), 1 + r() * 2.4, 1 + Math.floor(r() * 3), r() * 6.28]);
    const circle = (x, y, rad, c) => { g.fillStyle = c; g.beginPath(); g.arc(x, y, rad, 0, 7); g.fill(); };
    const poly = (c, pts) => { g.fillStyle = c; g.beginPath(); pts.forEach((p, i) => (i ? g.lineTo(...p) : g.moveTo(...p))); g.fill(); };
    const line = (c, w, pts) => { g.strokeStyle = c; g.lineWidth = w; g.lineCap = 'round'; g.beginPath(); pts.forEach((p, i) => (i ? g.lineTo(...p) : g.moveTo(...p))); g.stroke(); };
    const tree = (x, base, s) => {
      g.fillStyle = '#5b3a22'; g.fillRect(x - s * 0.05, base - s * 0.12, s * 0.1, s * 0.12);
      for (let i = 0; i < 3; i++) { const top = base - s + i * s * 0.22, half = s * (0.2 + i * 0.08); poly(i % 2 ? '#0b6b3a' : '#138a4e', [[x, top], [x + half, top + s * 0.44], [x - half, top + s * 0.44]]); }
      circle(x, base - s, s * 0.05, '#ffd43b');
    };
    const treeLights = (x, base, s, t) => [[0, -0.74], [-0.09, -0.5], [0.1, -0.42], [-0.16, -0.24], [0.04, -0.22], [0.2, -0.2]].forEach(([dx, dy], i) => circle(x + dx * s, base + dy * s, s * 0.025, ((i + Math.floor(t * 2)) % 2) ? '#ffd43b' : '#ff6b6b'));
    const snowman = (x, base, s, t) => {
      const at = (px, py) => [x + (px - 0.5) * s, base + (py - 0.95) * s], wave = Math.sin(t * 4) * 0.05;
      [[0.37, 0.14, wave], [0.63, 0.86, -wave]].forEach(([from, to, w]) => { const hand = at(to, 0.43 + w); line('#8b5a2b', s * 0.022, [at(from, 0.56), hand]); circle(...hand, s * 0.045, '#e5383b'); });
      circle(...at(0.5, 0.74), s * 0.21, '#f4f7fa'); circle(...at(0.5, 0.52), s * 0.16, '#f4f7fa'); circle(...at(0.5, 0.33), s * 0.13, '#f4f7fa');
      circle(...at(0.455, 0.31), s * 0.016, '#22262b'); circle(...at(0.545, 0.31), s * 0.016, '#22262b');
      poly('#f08a24', [at(0.5, 0.335), at(0.61, 0.362), at(0.5, 0.375)]);
      g.fillStyle = '#e5383b'; g.fillRect(...at(0.38, 0.42), s * 0.24, s * 0.06); g.fillRect(...at(0.54, 0.44), s * 0.07, s * 0.18);
      [0.54, 0.64, 0.74].forEach(y => circle(...at(0.47, y), s * 0.016, '#f08a24'));
      g.fillStyle = '#e5383b'; g.beginPath(); g.moveTo(...at(0.37, 0.24)); g.quadraticCurveTo(...at(0.47, 0.01), ...at(0.71, 0.14)); g.lineTo(...at(0.61, 0.24)); g.fill();
      g.fillStyle = '#fff'; g.fillRect(...at(0.36, 0.21), s * 0.28, s * 0.055); circle(...at(0.71, 0.145), s * 0.035, '#fff');
    };
    const sleigh = (x, y, s) => {
      const c = '#d9a066';
      for (let i = 0; i < 3; i++) { // reindeer
        const rx = x + s * (1.5 + i * 1.1), ry = y - s * 0.12 * i;
        g.fillStyle = c; g.beginPath(); g.ellipse(rx, ry, s * 0.34, s * 0.17, -0.15, 0, 7); g.fill();
        line(c, s * 0.12, [[rx + s * 0.22, ry - s * 0.06], [rx + s * 0.42, ry - s * 0.34]]); circle(rx + s * 0.46, ry - s * 0.36, s * 0.11, c);
        line(c, s * 0.04, [[rx + s * 0.42, ry - s * 0.45], [rx + s * 0.34, ry - s * 0.68], [rx + s * 0.46, ry - s * 0.6]]);
        [[-0.2, -0.38], [-0.1, -0.16], [0.14, 0.3], [0.24, 0.48]].forEach(([a, b]) => line(c, s * 0.06, [[rx + a * s, ry + s * 0.08], [rx + b * s, ry + s * 0.4]]));
        if (i === 2) circle(rx + s * 0.57, ry - s * 0.34, s * 0.07, '#ff4d4d');
      }
      line('#c9a227', s * 0.03, [[x + s * 0.4, y - s * 0.1], [x + s * 3.9, y - s * 0.45]]);
      poly(c, [[x - s * 0.6, y - s * 0.35], [x - s * 0.35, y + s * 0.18], [x + s * 0.55, y + s * 0.18], [x + s * 0.7, y - s * 0.18], [x + s * 0.2, y - s * 0.12]]);
      line(c, s * 0.07, [[x - s * 0.5, y + s * 0.34], [x + s * 0.62, y + s * 0.34], [x + s * 0.8, y + s * 0.16]]);
      circle(x, y - s * 0.34, s * 0.2, c); circle(x + s * 0.06, y - s * 0.58, s * 0.13, c); circle(x - s * 0.35, y - s * 0.38, s * 0.24, c);
    };
    const firework = (x, y, size, p, color) => {
      if (p > 1) return;
      g.globalAlpha = 1 - p;
      for (let i = 0; i < 18; i++) { const a = (i / 18) * 6.283, d = size * (1 - (1 - p) * (1 - p)); circle(x + Math.cos(a) * d, y + Math.sin(a) * d + p * p * size * 0.35, 2.4, color); }
      g.globalAlpha = 1;
    };
    const hill = (color, W, H, top, amp, ph) => { g.fillStyle = color; g.beginPath(); g.moveTo(0, H); for (let x = 0; x <= W + 16; x += 16) g.lineTo(x, H * top + Math.sin((x / W) * 5 + ph) * H * amp); g.lineTo(W, H); g.fill(); };
    let W = 0, H = 0, dpr = 1, unit = 0;
    // Everything that never moves is painted once here, then copied onto the screen each frame.
    function paintBack() {
      dpr = Math.min(devicePixelRatio || 1, 1.5);
      canvas.width = back.width = Math.round(W * dpr); canvas.height = back.height = Math.round(H * dpr);
      g = back.getContext('2d'); g.setTransform(dpr, 0, 0, dpr, 0, 0);
      const sky = g.createLinearGradient(0, 0, 0, H); sky.addColorStop(0, '#070b1d'); sky.addColorStop(1, '#22386b'); g.fillStyle = sky; g.fillRect(0, 0, W, H);
      const moon = Math.min(W, H) * 0.06, mx = W * 0.86, my = H * 0.14;
      circle(mx, my, moon * 1.7, 'rgba(255,240,200,.10)'); circle(mx, my, moon, '#fff0c8');
      unit = Math.min(W * 0.34, H * 0.27);
      hill('#9fb6e0', W, H, 0.8, 0.025, 1);
      tree(W * 0.14, H * 0.86, unit); tree(W * 0.86, H * 0.85, unit * 1.1);
      hill('#e8eefb', W, H, 0.87, 0.015, 3.6);
      g = screen;
    }
    const start = performance.now();
    let last = 0;
    function draw(now) {
      if (!canvas.isConnected) return;
      if (!still) requestAnimationFrame(draw);
      if (!still && now - last < 32) return; // about 30 frames a second is plenty for snow
      last = now;
      const t = still ? 0 : (now - start) / 1000;
      if (W !== canvas.clientWidth || H !== canvas.clientHeight) { W = canvas.clientWidth; H = canvas.clientHeight; if (!W || !H) return; paintBack(); }
      g.setTransform(1, 0, 0, 1, 0, 0); g.drawImage(back, 0, 0); g.setTransform(dpr, 0, 0, dpr, 0, 0);
      g.fillStyle = '#fff';
      stars.forEach(([x, y, rad, ph]) => { g.globalAlpha = 0.45 + 0.45 * Math.sin(t * 2 + ph); g.fillRect(x * W, y * H, rad * 1.7, rad * 1.7); }); g.globalAlpha = 1;
      if (!still) {
        [['#ffd43b', 0.16, 0.24, 0], ['#ff6b6b', 0.8, 0.34, 1.3], ['#7cd4ff', 0.3, 0.12, 2.6]].forEach(([c, x, y, off]) => firework(x * W, y * H, Math.min(W, H) * 0.11, ((t + off) % 4) / 1.5, c));
        const fly = (t % 11) / 11, s = Math.min(W, H) * 0.045;
        sleigh(-6 * s + fly * (W + 12 * s), H * (0.2 - 0.09 * fly) + Math.sin(t * 2) * 4, s);
      }
      treeLights(W * 0.14, H * 0.86, unit, t); treeLights(W * 0.86, H * 0.85, unit * 1.1, t + 0.5);
      snowman(W * 0.5, H * 0.875, Math.min(W * 0.55, H * 0.36), t);
      // All flakes in one path: one fill instead of eighty.
      g.fillStyle = 'rgba(255,255,255,.8)'; g.beginPath();
      flakes.forEach(([x, y, rad, falls, ph]) => { const px = (x + 0.015 * Math.sin(t + ph)) * W, py = ((y + t * falls * 0.035) % 1) * H; g.moveTo(px + rad, py); g.arc(px, py, rad, 0, 7); });
      g.fill();
    }
    requestAnimationFrame(draw);
    if (still) window.addEventListener('resize', () => requestAnimationFrame(draw));
  }

  /* ---------- the one-time greeting ---------- */
  B.christmasWelcome = async function () {
    if (!updated || !B.festive() || localStorage.getItem(SEEN)) return;
    try { localStorage.setItem(SEEN, '1'); } catch (e) {} // marked as it appears, so it can never show twice
    await new Promise((done) => {
      const canvas = h('canvas');
      const close = () => { el.remove(); document.removeEventListener('keydown', key, true); done(); };
      const key = (e) => { e.stopPropagation(); if (e.key === 'Escape') { e.preventDefault(); close(); } };
      const go = B.btn('Start coding', close);
      const el = h('div', { class: 'xmas', role: 'dialog', 'aria-label': 'Merry Christmas' }, canvas,
        h('div', { class: 'xmas-text' }, h('div', { class: 'merry' }, 'Merry'), h('div', { class: 'big' }, 'Christmas'),
          h('p', null, 'Thank you for building with BloomCode. Wishing you happy holidays, bug-free code and a wonderful 2027.')),
        h('div', { class: 'xmas-go' }, go));
      document.body.append(el); document.addEventListener('keydown', key, true); go.focus();
      scene(canvas, !B.S.animations);
    });
  };

  /* ---------- the rest of the season ---------- */
  B.christmasBanner = () => h('div', { class: 'xmas-banner' }, h('i', { class: 'lights' }),
    h('div', { class: 't' }, 'Merry Christmas!'), h('div', { class: 's' }, 'Happy coding this holiday. From Bloom.'));
  B.christmasSnow = () => {
    const r = rand(7);
    return h('div', { class: 'xmas-snow', 'aria-hidden': 'true' }, Array.from({ length: 20 }, () => {
      const size = 2 + r() * 4, secs = 9 + r() * 12;
      return h('i', { style: `left:${r() * 100}%;width:${size}px;height:${size}px;animation-duration:${secs}s;animation-delay:-${r() * secs}s` });
    }));
  };
})();
