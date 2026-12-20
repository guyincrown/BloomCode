'use strict';
// Bloom, the mascot (ui/components/BloomMascot.kt): vector body, blinking, a talking mouth and a jointed arm that waves, points or thinks.
(function () {
  const NS = 'http://www.w3.org/2000/svg';
  const REST = [10, 4], RAISED = [68, 170], OPEN = [45, 115], EXPLAIN = [30, 125], ON_CHIN = [-14, -145], THUMB = [40, 160];
  // [upper, fore, wrist] the arm reaches for, t seconds into the mood (one short gesture, then it drops).
  function target(mood, t) {
    const win = (a, b) => t >= a && t <= b;
    switch (mood) {
      case 'wave': case 'peek': return win(0.3, 2.4) ? [RAISED[0], RAISED[1], 18 * Math.sin((t - 0.3) * 12)] : [...REST, 0];
      case 'talk': return win(0.3, 1.5) ? [...EXPLAIN, 0] : [...REST, 0];
      case 'present': return win(0.25, 1.8) ? [...OPEN, 0] : [...REST, 0];
      case 'think': return win(0.3, 2.6) ? [...ON_CHIN, 0] : [...REST, 0];
      case 'nod': case 'wink': return win(0.45, 1.6) ? [...THUMB, 0] : [...REST, 0];
      case 'cheer': case 'excited': case 'surprised': return win(0.1, 1.3) ? [...RAISED, 0] : [...REST, 0];
      case 'dance': return [35 + 20 * Math.sin(t * 4.8), 100 + 40 * Math.sin(t * 4.8 - 0.6), 0];
      default: return [...REST, 0];
    }
  }
  const el = (tag, attrs) => { const e = document.createElementNS(NS, tag); for (const k in attrs) e.setAttribute(k, attrs[k]); return e; };

  B.mascot = function ({ size = 160, mood = 'wave', talking = false } = {}) {
    const svg = el('svg', { viewBox: '0 0 240 240', width: size, height: size, class: 'mascot-svg' }); svg.style.overflow = 'hidden'; svg.style.display = 'block';
    const body = el('g', {}); const base = el('g', {}); base.innerHTML = window.MASCOT_SVG.base;
    const mouth = el('g', {}); const lipsFill = el('path', {}), lipsStroke = el('path', { fill: 'none', stroke: '#C4606F', 'stroke-width': 2.6, 'stroke-linejoin': 'round' }), tongue = el('ellipse', { fill: '#FF8FA0', rx: 5.2, ry: 2 });
    mouth.append(lipsFill, tongue, lipsStroke);
    const blink = el('g', {}); blink.innerHTML = window.MASCOT_SVG.blink;
    const armG = el('g', {}); const upperEdge = el('line', { stroke: '#74A56C', 'stroke-width': 27, 'stroke-linecap': 'round' }), foreEdge = el('line', { stroke: '#74A56C', 'stroke-width': 23, 'stroke-linecap': 'round' });
    const upperCloth = el('line', { stroke: '#8FBF86', 'stroke-width': 23, 'stroke-linecap': 'round' }), foreCloth = el('line', { stroke: '#8FBF86', 'stroke-width': 19, 'stroke-linecap': 'round' });
    const hand = el('g', {}); hand.innerHTML = window.MASCOT_SVG.hand; const cuff = el('line', { stroke: '#74A56C', 'stroke-width': 19, 'stroke-linecap': 'round' });
    armG.append(upperEdge, foreEdge, upperCloth, foreCloth, hand, cuff);
    body.append(base, mouth, blink, armG); svg.append(body);

    const arm = { u: REST[0], f: REST[1], w: 0 }; const state = { mood, talking, start: performance.now(), last: performance.now(), nextBlink: performance.now() + 1500, blinkAt: -1, talkOpen: 0 };
    svg.setMood = (m) => { state.mood = m; state.start = performance.now(); }; svg.setTalking = (t) => { state.talking = t; };
    const pt = (o, deg, len) => { const r = deg * Math.PI / 180; return [o[0] + Math.sin(r) * len, o[1] + Math.cos(r) * len]; };

    function frame(now) {
      if (!svg.isConnected && now - state.start > 500) return; // stop when removed from the page
      const dt = Math.min(0.05, (now - state.last) / 1000); state.last = now; const t = (now - state.start) / 1000;
      const [tu, tf, tw] = target(state.mood, t);
      arm.u += (tu - arm.u) * (1 - Math.exp(-9 * dt)); arm.f += (tf - arm.f) * (1 - Math.exp(-7 * dt)); arm.w += (tw - arm.w) * (1 - Math.exp(-20 * dt));
      const shoulder = [178, 198], elbow = pt(shoulder, arm.u, 32), wrist = pt(elbow, arm.f, 44), cuffStart = pt(elbow, arm.f, 38);
      const L = (ln, a, b) => { ln.setAttribute('x1', a[0]); ln.setAttribute('y1', a[1]); ln.setAttribute('x2', b[0]); ln.setAttribute('y2', b[1]); };
      L(upperEdge, shoulder, elbow); L(foreEdge, elbow, wrist); L(upperCloth, shoulder, elbow); L(foreCloth, elbow, wrist); L(cuff, cuffStart, wrist);
      hand.setAttribute('transform', `translate(${wrist[0] - 207} ${wrist[1] - 148}) rotate(${180 - arm.f + arm.w} 207 148)`);
      // body: gentle bob (dance sways a bit more)
      const bob = state.mood === 'dance' ? 3 : 1.6, sway = state.mood === 'dance' ? 3 * Math.sin(t * 4.8) : 0;
      body.setAttribute('transform', `translate(${sway} ${bob * Math.sin(t * 2.2)})`);
      // blink
      if (now > state.nextBlink && state.blinkAt < 0) { state.blinkAt = now; state.nextBlink = now + 2500 + Math.random() * 2500; }
      let lid = 0; if (state.blinkAt >= 0) { const p = (now - state.blinkAt) / 160; if (p >= 1) state.blinkAt = -1; else lid = 1 - Math.abs(2 * p - 1); }
      if (state.mood === 'wink') { const p = (t % 3); lid = p > 2 && p < 2.2 ? 1 : lid; }
      blink.setAttribute('transform', `translate(0 101) scale(1 ${Math.max(0.0001, lid).toFixed(3)}) translate(0 -101)`);
      blink.style.display = lid > 0.01 ? '' : 'none';
      // mouth
      let open = 0; if (state.talking) open = Math.min(1, Math.max(0.05, 0.65 * Math.abs(Math.sin(t * 12)) + 0.35 * Math.abs(Math.sin(t * 19 + 1))));
      const talk = state.talking, left = talk ? 109 : 106.5, top = talk ? 134 - 3 * open : 137.5, bottom = talk ? 139 + 17 * open : 149;
      const d = `M${left} 133Q120 ${top} ${240 - left} 133Q120 ${bottom} ${left} 133Z`;
      lipsFill.setAttribute('d', d); lipsFill.setAttribute('fill', talk ? '#8E3A4A' : '#C4606F'); lipsStroke.setAttribute('d', d);
      const showT = !talk || open > 0.35; tongue.style.display = showT ? '' : 'none'; tongue.setAttribute('cx', 120); tongue.setAttribute('cy', (133 + bottom) / 2 - 1.5);
      requestAnimationFrame(frame);
    }
    requestAnimationFrame(frame);
    // poke: replays the mood's gesture
    svg.addEventListener('click', () => { state.start = performance.now(); });
    svg.style.cursor = 'pointer';
    return svg;
  };
})();
