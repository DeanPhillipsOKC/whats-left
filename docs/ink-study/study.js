// W-10: one building and one street in three ink styles, light and dark.
// Only uses drawing that Compose Canvas has too: paths, clipping, dashes, gradients, alpha and text.
// Throwaway code. The chosen style is written again in Kotlin.
{
// ---------- What is drawn ----------
// Hardware store, seed 1222, turn 20 of a random raid, copied from raidView. Two of its seven rooms are unseen.
const PLAN = { w: 8, h: 8,
  rooms: [
    { n: 'Shop floor', x: 0, y: 5, w: 8, h: 3, s: 1 },
    { n: 'Workshop', x: 3, y: 2, w: 3, h: 3, s: 2 },
    { n: 'Break room', x: 0, y: 0, w: 3, h: 3, s: 0 },
    { n: 'Bathroom', x: 0, y: 3, w: 3, h: 2, s: 2 },
    { n: 'Stairwell', x: 6, y: 2, w: 2, h: 3, s: 0, here: true },
  ],
  ways: [[3, 7, 'B', 'open'], [1, 0, 'T', 'window'], [0, 3, 'L', 'brokenWindow'], [5, 5, 'T', 'open'], [3, 2, 'L', 'open'],
    [4, 2, 'T', 'locked'], [5, 2, 'T', 'locked'], [1, 5, 'T', 'open'], [6, 5, 'T', 'open', 'A'], [3, 0, 'L', 'braced'], [1, 2, 'B', 'open']],
  dead: [{ l: '1', room: 4, awake: false }, { l: '2', room: 3, awake: true, to: [1, 5, 'T'] }],
  // Decoration only. The game does not have furniture.
  things: [['box', .15, 5.9, .5, 1.8], ['box', 7.3, 6, .5, 1.7], ['box', 4.7, 7.3, 2.1, .5], ['box', 1.2, 7.3, 1.4, .5],
    ['box', 3.15, 4.3, 1.5, .5], ['box', 5.3, 3.2, .5, .9], ['round', 1.5, 1.8, .42], ['round', .85, 1.8, .16], ['round', 2.15, 1.8, .16],
    ['round', 1.5, 2.45, .16], ['box', 2.45, 3.15, .4, .5], ['round', 2.62, 4.55, .22],
    ['line', 6.9, 4.35, 7.85, 4.35], ['line', 6.9, 4.5, 7.85, 4.5], ['line', 6.9, 4.65, 7.85, 4.65], ['line', 6.9, 4.8, 7.85, 4.8]],
};
const STREET = {
  road: [[-20, 236], [90, 240], [200, 226], [310, 206], [420, 210]], width: 54,
  houses: [ // center, size, turn, name, state
    { x: 72, y: 128, w: 82, h: 70, a: .03, n: 'House', done: true }, { x: 194, y: 112, w: 92, h: 84, a: -.05, n: 'Pharmacy' },
    { x: 326, y: 96, w: 104, h: 92, a: -.08, n: 'Hardware store' },
    { x: 78, y: 344, w: 92, h: 74, a: .02, n: 'House' }, { x: 212, y: 332, w: 84, h: 70, a: -.09, n: 'Burned out', ruin: true },
    { x: 334, y: 318, w: 88, h: 76, a: -.03, n: 'House' }],
  trees: [[20, 60, 17], [128, 52, 14], [134, 170, 11], [258, 40, 18], [386, 30, 15], [148, 392, 18], [270, 388, 13], [20, 404, 16], [388, 386, 19], [268, 292, 11], [150, 300, 10]],
  cars: [[128, 228, .05], [246, 226, 1.0], [364, 217, -.05]],
  fences: [[[14, 82], [130, 78], [134, 150]], [[24, 392], [130, 396], [134, 310]], [[286, 376], [388, 372]]],
  walk: [[72, 170], [76, 206], [150, 206], [220, 196], [282, 190]],
  you: [290, 188],
  dead: [{ x: 196, y: 244, n: 3, to: [246, 200] }, { x: 368, y: 244, n: 2 }, { x: 38, y: 262, n: 1 }],
};

// ---------- Tools ----------
const TAU = Math.PI * 2, add = (a, b, k = 1) => [a[0] + b[0] * k, a[1] + b[1] * k], sub = (a, b) => [a[0] - b[0], a[1] - b[1]];
const len = v => Math.hypot(v[0], v[1]), mix = (a, b, t) => [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t];
const unit = v => { const l = len(v) || 1; return [v[0] / l, v[1] / l]; }, side = v => [-v[1], v[0]];
const box = (x, y, w, h) => [[x, y], [x + w, y], [x + w, y + h], [x, y + h]];
const ring = (x, y, r, n = 18) => Array.from({ length: n }, (_, i) => [x + r * Math.cos(i / n * TAU), y + r * Math.sin(i / n * TAU)]);
const turned = ({ x, y, w, h, a }) => box(-w / 2, -h / 2, w, h).map(([u, v]) => [x + u * Math.cos(a) - v * Math.sin(a), y + u * Math.sin(a) + v * Math.cos(a)]);
const dice = seed => () => { seed = seed + 0x6D2B79F5 | 0; let t = Math.imul(seed ^ seed >>> 15, 1 | seed); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296; };

class Pen {
  constructor(c, seed) { this.c = c; this.r = dice(seed); }
  j(k) { return (this.r() - .5) * 2 * k; }
  // The same line drawn by a hand: points along it, each a little off.
  shake(pts, amp, step = 14, closed = false) {
    const out = [], all = closed ? [...pts, pts[0]] : pts;
    for (let i = 1; i < all.length; i++) {
      const n = Math.max(1, Math.round(len(sub(all[i], all[i - 1])) / step));
      for (let k = i === 1 ? 0 : 1; k <= n; k++) out.push(add(mix(all[i - 1], all[i], k / n), [this.j(amp), this.j(amp)]));
    }
    return out;
  }
  path(pts, closed) {
    const c = this.c; c.beginPath(); c.moveTo(...pts[0]);
    for (let i = 1; i < pts.length - 1; i++) c.quadraticCurveTo(...pts[i], ...mix(pts[i], pts[i + 1], .5));
    c.lineTo(...pts[pts.length - 1]); if (closed) c.closePath();
  }
  poly(pts) { const c = this.c; c.beginPath(); pts.forEach((p, i) => i ? c.lineTo(...p) : c.moveTo(...p)); c.closePath(); }
  stroke(pts, w, color, a = 1, dash) {
    const c = this.c; c.save(); c.globalAlpha *= a; c.strokeStyle = color; c.lineWidth = w; c.lineCap = dash ? 'butt' : 'round'; c.lineJoin = 'round';
    if (dash) c.setLineDash(dash); this.path(pts); c.stroke(); c.restore();
  }
  fill(pts, color, a = 1) { const c = this.c; c.save(); c.globalAlpha *= a; c.fillStyle = color; this.poly(pts); c.fill(); c.restore(); }
  soft(pts, color, a) { const c = this.c; c.save(); c.globalAlpha *= a; c.fillStyle = color; this.path(pts, true); c.fill(); c.restore(); }
  inside(pts, draw) { const c = this.c; c.save(); this.poly(pts); c.clip(); draw(); c.restore(); }
  bounds(pts) { const x = pts.map(p => p[0]), y = pts.map(p => p[1]); return [Math.min(...x), Math.min(...y), Math.max(...x), Math.max(...y)]; }
  hatch(pts, angle, gap, draw) {
    const [x0, y0, x1, y1] = this.bounds(pts), m = [(x0 + x1) / 2, (y0 + y1) / 2], R = Math.hypot(x1 - x0, y1 - y0) / 2;
    const d = [Math.cos(angle), Math.sin(angle)], n = side(d);
    this.inside(pts, () => { for (let k = -R; k <= R; k += gap) { const o = add(m, n, k + this.j(gap * .18)); draw(add(o, d, -R), add(o, d, R)); } });
  }
  // A stroke with a changing width, as one filled shape.
  brush(pts, width, color, { a = 1, rough = .18, ends = .5, step = 7 } = {}) {
    const p = this.shake(pts, width * .1, step), L = [], R = [];
    p.forEach((q, i) => {
      const d = unit(sub(p[Math.min(i + 1, p.length - 1)], p[Math.max(i - 1, 0)])), n = side(d), t = i / Math.max(1, p.length - 1);
      const w = width / 2 * (ends + (1 - ends) * Math.min(1, Math.min(t, 1 - t) * 6)) ;
      L.push(add(q, n, w * (1 + this.j(rough)))); R.unshift(add(q, n, -w * (1 + this.j(rough))));
    });
    this.fill([...L, ...R], color, a);
  }
  // A gouge: pointed at both ends.
  gouge(a, b, w, color, al = 1) {
    const d = unit(sub(b, a)), n = side(d), m = mix(a, b, .4 + this.r() * .2);
    this.fill([a, add(m, n, w / 2), b, add(m, n, -w / 2)], color, al);
  }
  text(s, x, y, font, color, halo, hw = 5) {
    const c = this.c; c.font = font; c.textAlign = 'center'; c.textBaseline = 'middle';
    if (halo) { c.strokeStyle = halo; c.lineWidth = hw; c.lineJoin = 'round'; c.strokeText(s, x, y); }
    c.fillStyle = color; c.fillText(s, x, y);
  }
}
const arrow = (a, b, k) => { const d = unit(sub(b, a)), n = side(d); return [b, add(add(b, d, -k), n, k * .55), add(add(b, d, -k), n, -k * .55)]; };

// ---------- The three styles ----------
const STYLES = {
  pen: { title: 'Pen', font: s => `${s}px Kalam, cursive`, bold: s => `700 ${s}px Kalam, cursive`,
    about: 'A fine pen on squared notebook paper. Loose lines, corners that overshoot, colored pencil for the room you are in. The clearest at small size and the closest to a survivor’s own map. It is also the lightest in mood.',
    light: { paper: '#f6f4ec', line: '#1f2c3d', red: '#b8261c', here: '#f3cf4e', grid: '#7f9db5' },
    dark: { paper: '#171c22', line: '#d9e0e6', red: '#ff7a68', here: '#8a6f1c', grid: '#6f8ba3' },
    ground(p, W, H, t) { for (let x = 8; x < W; x += 16) p.stroke([[x, 0], [x, H]], .6, t.grid, .28); for (let y = 8; y < H; y += 16) p.stroke([[0, y], [W, y]], .6, t.grid, .28); },
    unseen(p, area, t) { p.stroke(p.shake(area, .8, 20, true), 1.1, t.line, .5, [5, 6]); },
    room(p, r, rm, t) {
      p.fill(r, t.paper, .85);
      if (rm.here) { p.fill(r, t.here, .28); p.hatch(r, -.9, 4.5, (a, b) => p.stroke(p.shake([a, b], .8, 30), 2.4, t.here, .5)); }
      if (rm.s) p.hatch(r, -.8, rm.s === 1 ? 13 : 6.5, (a, b) => p.stroke(p.shake([a, b], .6, 24), .8, t.line, .38));
    },
    wall(p, a, b, t) {
      const d = unit(sub(b, a)); p.stroke(p.shake([add(a, d, -2.5), add(b, d, 2)], .7), 2.2, t.line);
      p.stroke(p.shake([add(a, d, -1), add(b, d, 3.5)], 1.1), 1.1, t.line, .8);
    },
    thing(p, pts, t, open) { if (!open) p.fill(pts, t.paper); p.stroke(p.shake(pts, .5, 12, !open), 1, t.line, .75); },
    bar(p, a, b, w, color) { p.stroke(p.shake([a, b], .5), w * .8, color); p.stroke(p.shake([a, b], .8), w * .4, color); },
    disc(p, x, y, r, color, full, t) {
      const q = p.shake(ring(x, y, r), .4, 9, true); p.fill(q, full ? color : t.paper); p.stroke(q, 1.5, color);
    },
    road(p, L, R, mid, t) {
      p.fill([...L, ...[...R].reverse()], t.paper, .9);
      for (const e of [L, R]) { p.stroke(p.shake(e, .8, 20), 1.8, t.line); p.stroke(p.shake(e.map(q => add(q, [0, e === L ? -7 : 7])), .8, 20), .8, t.line, .6); }
      p.stroke(mid, 1.2, t.line, .7, [11, 10]);
    },
    house(p, h, q, t) {
      p.fill(q, t.paper);
      const [u, v] = ridge(q), dark = [q[3], q[2], v, u];
      p.hatch(dark, .9 + h.a, h.ruin ? 9 : 4.5, (a, b) => p.stroke(p.shake([a, b], .5, 24), .9, t.line, .6));
      if (h.ruin) { p.hatch(q, -.7, 7, (a, b) => p.stroke(p.shake([a, b], 1.6, 9), .9, t.line, .7)); }
      else for (const [a, b] of [[u, v], [q[0], u], [q[3], u], [q[1], v], [q[2], v]]) p.stroke(p.shake([a, b], .6), 1, t.line, .8);
      q.forEach((a, i) => { if (!h.ruin || i !== 1) this.wall(p, a, q[(i + 1) % 4], t); });
      if (h.done) for (const [a, b] of [[q[0], q[2]], [q[1], q[3]]]) p.stroke(p.shake([a, b], 1.4), 2.6, t.red, .85);
    },
    tree(p, x, y, r, t) {
      const n = Math.round(r * .9), q = []; for (let i = 0; i < n; i++) { const k = r * (1 + p.j(.14)); q.push([x + k * Math.cos(i / n * TAU), y + k * Math.sin(i / n * TAU)]); }
      p.fill(ring(x, y, r), t.paper); p.c.save();
      for (let i = 0; i < n; i++) { const a = q[i], b = q[(i + 1) % n], m = mix(a, b, .5), o = unit(sub(m, [x, y])); p.stroke([a, add(m, o, 4), b], 1.2, t.line, .9); }
      p.c.restore(); for (let i = 0; i < 4; i++) p.stroke([[x + i * 2.4 - 1, y + r * .7 - i], [x + r * .65, y + i * 3 - 2]], .8, t.line, .6);
    },
    fence(p, f, t) { p.stroke(p.shake(f, .7), 1, t.line, .8); posts(f, 11, (a, n) => p.stroke([add(a, n, -3), add(a, n, 3)], 1, t.line, .8)); },
  },

  woodcut: { title: 'Woodcut', font: s => `${s + 1}px "IM Fell DW Pica SC", serif`, bold: s => `${s + 2}px "IM Fell DW Pica SC", serif`,
    about: 'A two-color print from a carved block. What you have not seen is solid black, and each room you enter is cut out of it. The most dread, and it says “unseen” better than the others. It is heavy, so rooms with a lot going on get crowded first.',
    light: { paper: '#e9dfc9', line: '#17130f', red: '#a81f17', here: '#dda43c', block: '#17130f', cut: '#e9dfc9' },
    dark: { paper: '#0f0d0b', line: '#dccfb4', red: '#f0604d', here: '#7d5514', block: '#0f0d0b', cut: '#dccfb4', floor: '#2b251e' },
    ground() {},
    unseen(p, area, t) {
      const [x0, y0, x1, y1] = p.bounds(area), g = 7;
      p.fill(p.shake(box(x0 - g, y0 - g, x1 - x0 + 2 * g, y1 - y0 + 2 * g), 1.6, 9, true), t.block);
      const n = (x1 - x0) * (y1 - y0) / 420;
      p.inside(area, () => { for (let i = 0; i < n; i++) { const a = [x0 + p.r() * (x1 - x0), y0 + p.r() * (y1 - y0)], l = 6 + p.r() * 12; p.gouge(a, add(a, [l, p.j(1.5)]), 1.5, t.cut, t.floor ? .35 : .55); } });
      if (t.floor) p.stroke(p.shake(area, 1, 14, true), 1.6, t.cut, .5);
    },
    room(p, r, rm, t) {
      p.fill(r, rm.here ? t.here : t.floor || t.paper);
      const [x0, y0, x1, y1] = p.bounds(r), gap = rm.s === 1 ? 11 : 5.5;
      if (rm.s) p.inside(r, () => { for (let y = y0 + gap / 2; y < y1; y += gap) for (let x = x0 - p.r() * 20; x < x1;) { const l = 22 + p.r() * 34; p.gouge([x, y + p.j(.5)], [x + l, y + p.j(.5)], rm.s === 1 ? 1.8 : 2.1, t.line, t.floor ? .5 : .75); x += l + 2; } });
    },
    wall(p, a, b, t) { const d = unit(sub(b, a)); p.brush([add(a, d, -2), add(b, d, 2)], 5.4, t.line, { rough: .2, ends: 1, step: 9 }); },
    thing(p, pts, t, open) {
      if (open) return p.brush(pts, 2, t.line, { ends: .3 });
      const q = p.shake(pts, .5, 12, true); p.fill(q, t.line); const [x0, y0, x1, y1] = p.bounds(pts), wide = x1 - x0 > y1 - y0;
      p.inside(pts, () => { for (let k = 2.5; k < (wide ? y1 - y0 : x1 - x0) - 1; k += 3.6) wide ? p.gouge([x0 + 2, y0 + k], [x1 - 2, y0 + k], 1.5, t.floor || t.paper) : p.gouge([x0 + k, y0 + 2], [x0 + k, y1 - 2], 1.5, t.floor || t.paper); });
    },
    bar(p, a, b, w, color) { p.brush([a, b], w * 1.35, color, { ends: .9 }); },
    disc(p, x, y, r, color, full, t) { const q = p.shake(ring(x, y, r, 11), .5, 30, true); p.fill(q, color); if (!full) p.fill(ring(x, y, r - 2.6, 11), t.floor || t.paper); },
    road(p, L, R, mid, t) {
      p.fill([...L, ...[...R].reverse()], t.block); if (t.floor) for (const e of [L, R]) p.brush(e, 3, t.line, { ends: 1 });
      for (let k = 6; k < 50; k += 6) { const row = L.map((a, i) => mix(a, R[i], k / 54)); posts(row, 26, (a, n) => { const d = side(n), o = add(a, d, p.j(12)); if (Math.abs(k - 27) > 4) p.gouge(o, add(o, d, -10 - p.r() * 16), 1.3, t.cut, .55); }); }
      posts(mid, 24, (a, n) => { const d = side(n); p.brush([a, add(a, d, -12)], 3.4, t.cut, { ends: .9 }); });
    },
    house(p, h, q, t) {
      const [u, v] = ridge(q); p.fill(p.shake(q, .8, 12, true), t.line); const bg = t.floor || t.paper;
      if (h.ruin) { for (let i = 0; i < 46; i++) { const a = mix(mix(q[0], q[1], .06 + p.r() * .88), mix(q[3], q[2], .06 + p.r() * .88), .06 + p.r() * .88); p.gouge(a, add(a, [p.j(12), p.j(12)]), 4.5, bg); } return; }
      // Light falls from the top left, so those sides are cut away most.
      const cut = (f, w, gap) => p.inside(f, () => { const [a, b, c2, d2] = f, n = Math.round(len(sub(b, a)) / gap); for (let i = 1; i < n; i++) p.gouge(mix(a, b, i / n), mix(d2, c2, i / n), w, bg); });
      cut([q[0], q[1], v, u], 3.6, 4.6); cut([q[2], q[3], u, v], 1.5, 5.2); cut([q[3], q[0], u, u], 4, 5); cut([q[1], q[2], v, v], 1.4, 6);
      if (h.done) for (const [a, b] of [[q[0], q[2]], [q[1], q[3]]]) p.brush([a, b], 7, t.red, { ends: .8 });
    },
    tree(p, x, y, r, t) {
      p.fill(p.shake(ring(x, y, r, 12), 1.8, 30, true), t.line);
      for (let i = 0; i < 14; i++) { const a = i / 14 * TAU + p.j(.1), d = [Math.cos(a), Math.sin(a)], lit = d[0] + d[1] < .3; p.gouge(add([x, y], d, r * .25), add([x, y], d, r * (lit ? .95 : .6)), lit ? 3 : 1.4, t.floor || t.paper); }
    },
    fence(p, f, t) { p.brush(f, 1.8, t.line, { ends: 1 }); posts(f, 12, (a, n) => p.brush([add(a, n, -4), add(a, n, 4)], 2.6, t.line, { ends: 1 })); },
  },

  wash: { title: 'Wash', font: s => `italic 500 ${s + 1}px Newsreader, Georgia, serif`, bold: s => `600 ${s + 1}px Newsreader, Georgia, serif`,
    about: 'A wet brush and thinned ink. Walls swell and thin out, searched rooms sink into gray, and a lamp lights the room you are in. The saddest and most atmospheric. It has the softest edges, so small details are the hardest to read.',
    light: { paper: '#f1efe9', line: '#25252a', red: '#b4311f', here: '#ffd98a', tone: '#5b616b' },
    dark: { paper: '#14161b', line: '#d3d7de', red: '#ff7d66', here: '#c98f35', tone: '#8b95a6', floor: '#3a404b', sink: '#0d0e12' },
    blot(p, pts, color, a, grow = 2) { // Layers with loose edges, as ink that soaked in.
      const m = p.bounds(pts), c = [(m[0] + m[2]) / 2, (m[1] + m[3]) / 2];
      for (let i = 0; i < 3; i++) { const q = p.shake(pts.map(x => add(x, unit(sub(x, c)), grow * (i - 1))), 1.6 + i, 12, true); p.soft(q, color, a / 3); }
      p.stroke(p.shake(pts, 1.6, 12, true), 1.2, color, a * .8);
    },
    pool(p, x, y, r, color, a) { const c = p.c, g = c.createRadialGradient(x, y, 0, x, y, r); g.addColorStop(0, color); g.addColorStop(1, color + '00'); c.save(); c.globalAlpha *= a; c.fillStyle = g; c.fillRect(x - r, y - r, 2 * r, 2 * r); c.restore(); },
    ground(p, W, H, t) { for (let i = 0; i < 7; i++) this.pool(p, p.r() * W, p.r() * H, 60 + p.r() * 90, t.tone, .1); },
    unseen(p, area, t) {
      this.blot(p, area, t.sink || t.tone, .34, 5); const [x0, y0, x1, y1] = p.bounds(area);
      p.inside(area, () => { for (let i = 0; i < 16; i++) this.pool(p, x0 + p.r() * (x1 - x0), y0 + p.r() * (y1 - y0), 20 + p.r() * 45, t.sink || t.tone, .4); });
    },
    room(p, r, rm, t) {
      p.fill(r, t.floor || t.paper); const [x0, y0, x1, y1] = p.bounds(r), ink = t.sink || t.tone;
      if (rm.here) p.inside(r, () => { this.pool(p, (x0 + x1) / 2, (y0 + y1) / 2, Math.max(x1 - x0, y1 - y0) * .8, t.here, .95); });
      if (rm.s) p.inside(r, () => { this.blot(p, r, ink, rm.s === 1 ? .2 : .44, -2); for (let i = 0; i < 5; i++) this.pool(p, x0 + p.r() * (x1 - x0), y0 + p.r() * (y1 - y0), 18 + p.r() * 30, ink, rm.s === 1 ? .16 : .3); });
    },
    wall(p, a, b, t) {
      const n = side(unit(sub(b, a))); p.brush([a, b], 9, t.tone, { a: .28, rough: .4 }); p.brush([a, b], 4.6, t.line, { rough: .34, ends: .7 });
      if (len(sub(b, a)) > 50) p.stroke(p.shake([mix(a, b, .55), mix(a, b, .93)].map(q => add(q, n, p.j(.9))), .5), .8, t.paper, .7); // Dry brush.
    },
    thing(p, pts, t, open) { if (open) return p.brush(pts, 1.6, t.line, { a: .7 }); this.blot(p, pts, t.tone, .55, 0); p.brush([pts[pts.length - 1], ...pts.slice(Math.floor(pts.length / 2)).reverse()].slice(1), 1.8, t.line, { a: .75 }); },
    bar(p, a, b, w, color) { p.brush([a, b], w * 2.4, color, { a: .25, rough: .4 }); p.brush([a, b], w * 1.25, color, { rough: .3, ends: .6 }); },
    disc(p, x, y, r, color, full, t) {
      if (full) { p.fill(p.shake(ring(x, y, r + 2.5), 1.2, 9, true), color, .3); p.fill(p.shake(ring(x, y, r), .5, 9, true), color); }
      else { p.fill(ring(x, y, r), t.paper); p.brush([...ring(x, y, r - .5), [x + r - .5, y], [x + r * .9, y + 3]], 2.4, color, { ends: .3 }); }
    },
    road(p, L, R, mid, t) {
      const q = [...L, ...[...R].reverse()]; p.fill(q, t.paper, .6); p.fill(p.shake(q, 2, 16, true), t.tone, .2);
      p.inside(q, () => { for (let k = .12; k < 1; k += .13) p.brush(L.map((a, i) => mix(a, R[i], k + p.j(.03))), 7, t.tone, { a: .13, rough: .6 }); });
      p.brush(L, 2.4, t.line, { a: .85, rough: .5 }); p.brush(R, 3.4, t.line, { a: .85, rough: .5 });
      posts(mid, 28, (a, n) => p.brush([a, add(a, side(n), -13)], 2.6, t.paper, { a: .9 }));
    },
    house(p, h, q, t) {
      const [u, v] = ridge(q), fall = q.map(a => add(a, [7, 8])); this.blot(p, fall, t.sink || t.tone, t.sink ? .8 : .3, 1); p.fill(q, t.floor || t.paper);
      this.blot(p, q, t.sink || t.tone, h.ruin ? .75 : .16, 0);
      if (h.ruin) { p.inside(q, () => { for (let i = 0; i < 9; i++) this.pool(p, h.x + p.j(h.w / 2), h.y + p.j(h.h / 2), 12 + p.r() * 18, t.sink || t.line, .55); }); p.brush([q[3], q[0], mix(q[0], q[1], .55)], 4, t.line, { rough: .6 }); p.brush([mix(q[1], q[2], .4), q[2], mix(q[2], q[3], .4)], 4, t.line, { rough: .6 }); return; }
      p.fill(p.shake([q[3], q[2], v, u], .8, 12, true), t.sink || t.tone, .42); p.fill(p.shake([q[1], q[2], v], .8, 12, true), t.sink || t.tone, .3);
      p.brush([u, v], 2, t.line, { a: .7 }); p.brush([q[0], u], 1.3, t.line, { a: .5 }); p.brush([q[1], v], 1.3, t.line, { a: .5 });
      p.brush([q[0], q[1]], 2.4, t.line); p.brush([q[3], q[0]], 2.4, t.line); p.brush([q[1], q[2]], 4.6, t.line, { rough: .35 }); p.brush([q[2], q[3]], 5, t.line, { rough: .35 });
      if (h.done) for (const [a, b] of [[q[0], q[2]], [q[1], q[3]]]) this.bar(p, a, b, 3.6, t.red);
    },
    tree(p, x, y, r, t) {
      this.pool(p, x + 5, y + 6, r * 1.3, t.tone, .6); for (let i = 0; i < 6; i++) p.fill(p.shake(ring(x + p.j(r * .45), y + p.j(r * .45), r * (.45 + p.r() * .25), 10), 1.4, 30, true), t.tone, .26);
      for (let i = 0; i < 8; i++) { const a = p.r() * 1.9 - .3, k = r * (.5 + p.r() * .5); p.fill(ring(x + k * Math.cos(a), y + k * Math.sin(a), 1 + p.r() * 1.8, 7), t.line, .75); }
    },
    fence(p, f, t) { p.brush(f, 1.5, t.line, { a: .65, rough: .6 }); posts(f, 15, (a, n) => p.brush([add(a, n, -3), add(a, n, 3)], 1.8, t.line, { a: .7 })); },
  },
};
function ridge(q) { const a = mix(q[0], q[3], .5), b = mix(q[1], q[2], .5); return [mix(a, b, .26), mix(a, b, .74)]; }
function posts(pts, gap, draw) {
  for (let i = 1; i < pts.length; i++) { const d = sub(pts[i], pts[i - 1]), n = side(unit(d)), k = Math.max(1, Math.round(len(d) / gap)); for (let j = 0; j < k; j++) draw(mix(pts[i - 1], pts[i], (j + .5) / k), n); }
}

// ---------- The two scenes ----------
function building(p, S, t, W, H, small) {
  const q = small ? (H - 18) / PLAN.h : (H - 56) / PLAN.h, ox = (W - q * PLAN.w) / 2, oy = (H - q * PLAN.h) / 2;
  const at = (x, y) => [ox + x * q, oy + y * q], area = r => { const [x, y] = at(r.x, r.y); return box(x, y, r.w * q, r.h * q); };
  const end = ([x, y, s]) => ({ T: [[.2, 0], [.8, 0], [0, 1]], B: [[.2, 1], [.8, 1], [0, -1]], L: [[0, .2], [0, .8], [1, 0]], R: [[1, .2], [1, .8], [-1, 0]] })[s].map((e, i) => i < 2 ? at(x + e[0], y + e[1]) : e);
  S.ground(p, W, H, t); S.unseen(p, box(ox, oy, q * PLAN.w, q * PLAN.h), t);
  for (const r of PLAN.rooms) S.room(p, area(r), r, t);
  for (const [k, a, b, c, d] of PLAN.things) S.thing(p, k === 'box' ? box(...at(a, b), c * q, d * q) : k === 'round' ? ring(...at(a, b), c * q, 14) : [at(a, b), at(c, d)], t, k === 'line');
  // Walls: every edge of a seen room once, broken where a way is.
  const edges = new Map(), put = (o, c, k) => { const m = o + c; edges.has(m) || edges.set(m, new Set()); edges.get(m).add(k); };
  for (const r of PLAN.rooms) { for (let i = 0; i < r.w; i++) { put('h', r.y, r.x + i); put('h', r.y + r.h, r.x + i); } for (let i = 0; i < r.h; i++) { put('v', r.x, r.y + i); put('v', r.x + r.w, r.y + i); } }
  const gaps = new Set(PLAN.ways.map(([x, y, s]) => s === 'T' ? `h${y},${x}` : s === 'B' ? `h${y + 1},${x}` : s === 'L' ? `v${x},${y}` : `v${x + 1},${y}`));
  for (const [m, set] of edges) {
    const o = m[0], c = +m.slice(1), pt = k => o === 'h' ? at(k, c) : at(c, k); let from = null;
    for (let k = 0; k <= 12; k++) {
      if (set.has(k)) { from ??= k; if (gaps.has(`${m},${k}`)) { S.wall(p, pt(from), pt(k + .2), t); from = k + .8; } }
      else if (from !== null) { S.wall(p, pt(from), pt(k), t); from = null; }
    }
  }
  const k = small ? .75 : 1;
  for (const way of PLAN.ways) {
    const [a, b, n] = end(way), o = 5 * k, look = way[3];
    if (look === 'open') for (const e of [a, b]) S.bar(p, add(e, n, -o), add(e, n, o), 3 * k, t.line);
    if (look === 'locked' || look === 'braced') S.bar(p, a, b, 5 * k, t.red);
    if (look === 'braced') { S.bar(p, add(a, n, -o * 1.4), add(b, n, o * 1.4), 2.6 * k, t.red); S.bar(p, add(a, n, o * 1.4), add(b, n, -o * 1.4), 2.6 * k, t.red); }
    if (look === 'window') for (const s of [-1, 1]) S.bar(p, add(a, n, s * 2.4), add(b, n, s * 2.4), 1.3, t.line);
    if (look === 'brokenWindow') for (const [u, v, s] of [[0, .22, 2], [.36, .5, -3], [.62, .7, 3], [.84, 1, -2]]) S.bar(p, mix(a, b, u), add(mix(a, b, v), n, s), 1.8, t.line);
  }
  const floor = r => r.here ? (S === STYLES.woodcut ? t.here : S === STYLES.wash ? t.floor || t.paper : t.paper) : t.floor || t.paper;
  for (const r of PLAN.rooms) { let s = small ? 12 : 15; const f = r.here ? S.bold : S.font; for (p.c.font = f(s); s > 9 && p.c.measureText(r.n).width > r.w * q - 8; p.c.font = f(s)) s--; p.text(r.n, ...at(r.x + r.w / 2, r.y + (small ? .64 : .62)), f(s), t.line, floor(r)); }
  const R = small ? 8 : 11;
  PLAN.rooms.forEach((r, i) => {
    const dead = PLAN.dead.filter(d => d.room === i), n = dead.length + (r.here ? 1 : 0), step = Math.min(R * 2.5, (r.w * q - R * 3) / Math.max(1, n - 1));
    const first = add(at(r.x + r.w / 2, r.y + r.h * .62), [-(n - 1) * step / 2, 0]); let j = 0;
    if (r.here) { S.disc(p, ...first, R * .9, t.line, false, t); p.fill(ring(...first, R * .35), t.line); j = 1; }
    for (const d of dead) {
      const a = add(first, [step * j++, 0]);
      if (d.to) { const [u, v] = end(d.to), b = mix(u, v, .5), m = unit(sub(b, a)), s = add(a, m, R); p.stroke([s, add(b, m, 3)], 2.4 * k, t.red, 1, [5 * k, 4 * k]); p.fill(arrow(s, add(b, m, 9 * k), 9 * k), t.red); }
      S.disc(p, ...a, R, t.red, d.awake, t); p.text(d.l, a[0], a[1] + 1, `700 ${small ? 11 : 14}px system-ui, sans-serif`, d.awake ? t.paper : t.red);
    }
  });
  for (const way of PLAN.ways) if (way[4]) { const [a, b, n] = end(way), m = add(mix(a, b, .5), n, -R); p.fill(ring(...m, R * .85), t.line); p.text(way[4], m[0], m[1] + 1, `700 ${small ? 10 : 13}px system-ui, sans-serif`, t.paper); }
}

function street(p, S, t, W, H) {
  const T = STREET, c = p.c; S.ground(p, W, H, t);
  const curve = []; for (let i = 0; i < T.road.length - 1; i++) for (let k = 0; k < 6; k++) { const a = mix(T.road[i], T.road[i + 1], k / 6); curve.push(a); } curve.push(T.road[T.road.length - 1]);
  for (let n = 0; n < 3; n++) for (let i = 1; i < curve.length - 1; i++) curve[i][1] = (curve[i - 1][1] + curve[i][1] * 2 + curve[i + 1][1]) / 4;
  const L = curve.map(a => add(a, [0, -T.width / 2])), R = curve.map(a => add(a, [0, T.width / 2]));
  for (const f of T.fences) S.fence(p, f, t);
  S.road(p, L, R, curve, t);
  for (const h of T.houses) { // A path from each door to the road.
    const up = h.y < 220, y = curve.reduce((b, a) => Math.abs(a[0] - h.x) < Math.abs(b[0] - h.x) ? a : b)[1] + (up ? -1 : 1) * T.width / 2, from = h.y + (up ? 1 : -1) * h.h / 2;
    for (const d of [-6, 6]) S.thing(p, [[h.x + d, from], [h.x + d, y]], t, true);
  }
  for (const [x, y, r] of T.trees) S.tree(p, x, y, r, t);
  for (const h of T.houses) S.house(p, h, turned(h), t);
  for (const [x, y, a] of T.cars) {
    const car = turned({ x, y, w: 32, h: 16, a }), glass = [turned({ x: x + 5 * Math.cos(a), y: y + 5 * Math.sin(a), w: 4.5, h: 12, a }), turned({ x: x - 9 * Math.cos(a), y: y - 9 * Math.sin(a), w: 3.5, h: 11, a })];
    const body = t.floor || t.paper; p.fill(p.shake(car, .4, 8, true), body); S === STYLES.wash && p.fill(car, t.tone, .3); p.stroke(p.shake(car, .4, 8, true), S === STYLES.pen ? 1.6 : 2.4, t.line); for (const g of glass) p.fill(g, t.line);
  }
  // The way walked so far, over a pale line so that it shows on every ground.
  p.stroke(T.walk, 5.5, t.floor || t.paper, .9); p.stroke(T.walk, 2.4, t.line, 1, [6, 5]);
  for (const h of T.houses) { const y = h.y + (h.done ? h.h / 2 - 12 : 0); let s = 14; for (p.c.font = S.bold(s); p.c.measureText(h.n).width > h.w - 12; p.c.font = S.bold(s)) s--; p.text(h.n, h.x, y, S.bold(s), t.line, t.floor || t.paper, 7); }
  for (const d of T.dead) {
    if (d.to) { const a = [d.x, d.y], m = unit(sub(d.to, a)); p.stroke([add(a, m, 12), d.to], 5, t.floor || t.paper, .9); p.stroke([add(a, m, 12), add(d.to, m, -5)], 2.6, t.red, 1, [6, 4]); p.fill(arrow(a, d.to, 11), t.red); }
    p.fill(ring(d.x, d.y, 14), t.floor || t.paper); S.disc(p, d.x, d.y, 12, t.red, true, t); p.text(d.n, d.x, d.y + 1, '700 14px system-ui, sans-serif', t.paper);
  }
  p.fill(ring(...T.you, 13), t.here); S.disc(p, ...T.you, 11, t.line, false, t); p.fill(ring(...T.you, 4), t.line);
}

// ---------- The page ----------
const SIZE = { building: [400, 420], street: [400, 420], small: [424, 208] };
const $ = id => document.getElementById(id);
function paint(canvas, style, scene, mode, small) {
  const S = STYLES[style], t = S[mode], [W, H] = SIZE[small ? 'small' : scene], k = Math.min(3, Math.max(2, devicePixelRatio || 1));
  canvas.width = W * k; canvas.height = H * k; canvas.style.aspectRatio = `${W}/${H}`;
  const c = canvas.getContext('2d'); c.scale(k, k); c.fillStyle = t.paper; c.fillRect(0, 0, W, H);
  (scene === 'building' ? building : street)(new Pen(c, 7), S, t, W, H, small);
}
const root = document.documentElement, night = root.dataset.theme ? root.dataset.theme === 'dark' : matchMedia('(prefers-color-scheme: dark)').matches;
const now = { style: 'pen', scene: 'building', mode: night ? 'dark' : 'light' };
const CHOICES = { style: Object.entries(STYLES).map(([k, s]) => [k, s.title]), scene: [['building', 'Building'], ['street', 'Street']], mode: [['light', 'Light'], ['dark', 'Dark']] };
const CAPTION = {
  building: 'Hardware store, turn 20 of a real random raid. You are in the stairwell with a sleeper (1), and 2 is walking to the shop floor. Red doors are locked or braced. Denser marks mean a more careful search. The furniture is only decoration.',
  street: 'An invented street, since the game has none yet. The first house is crossed off, the dashed line is where you walked, and red numbers count the dead.',
};
function show() {
  const S = STYLES[now.style], t = S[now.mode];
  for (const g in CHOICES) for (const b of $(g).children) b.setAttribute('aria-pressed', b.value === now[g]);
  $('view').style.cssText = `--paper:${t.paper};--line:${t.line}`; $('about').textContent = S.about; $('cap').textContent = CAPTION[now.scene];
  $('big').setAttribute('aria-label', `${S.title}, ${now.scene}, ${now.mode}`);
  paint($('big'), now.style, now.scene, now.mode); $('smallfig').hidden = now.scene !== 'building';
  if (now.scene === 'building') paint($('small'), now.style, 'building', now.mode, true);
}
for (const g in CHOICES) for (const [v, label] of CHOICES[g]) { const b = document.createElement('button'); b.type = 'button'; b.value = v; b.textContent = label; b.onclick = () => { now[g] = v; show(); }; $(g).append(b); }
function overview() {
  $('all').replaceChildren(...Object.values(STYLES).map(s => { const b = document.createElement('b'); b.textContent = s.title; return b; }));
  for (const scene of ['building', 'street']) for (const mode of ['light', 'dark']) for (const style in STYLES) {
    const b = document.createElement('button'), c = document.createElement('canvas'); b.type = 'button'; b.setAttribute('aria-label', `${STYLES[style].title}, ${scene}, ${mode}`);
    b.append(c); $('all').append(b); paint(c, style, scene, mode); b.onclick = () => { Object.assign(now, { style, scene, mode }); show(); $('view').scrollIntoView(); };
  }
}
const draw = () => { show(); overview(); };
draw();
// Text on a canvas does not wait for its font, so draw again once they are here.
Promise.all(['16px Kalam', '700 16px Kalam', '16px "IM Fell DW Pica SC"', 'italic 500 16px Newsreader', '600 16px Newsreader'].map(f => document.fonts.load(f))).then(draw, () => {});
}
