// Rooftops, kites and the wire, painted the way the app paints them.

export const INK = '#26104a', MILK = '#fff4d6', MARIGOLD = '#ffb20f', RANI = '#e5156b', PEACOCK = '#00a3a1', RED = '#e32d1c', COBALT = '#2340b5', PARROT = '#4db33d', SKY = '#45b8e6', HAZE = '#8fd6ee';
export const LANE = [RANI, PEACOCK];
const calm = matchMedia('(prefers-reduced-motion: reduce)');
const ease = x => { x = Math.min(1, Math.max(0, x)); return x * x * (3 - 2 * x); };
export const mix = (a, b, k) => { const p = s => [1, 3, 5].map(i => parseInt(s.slice(i, i + 2), 16)), x = p(a), y = p(b); return '#' + x.map((v, i) => Math.round(v + (y[i] - v) * k).toString(16).padStart(2, '0')).join(''); };

export class Painter {
  constructor(canvas) { this.canvas = canvas; this.g = canvas.getContext('2d'); }

  /** [s]: what to show. fight, alone, points and aspect of the face, level, finger. */
  paint(s, now) {
    const box = this.canvas.getBoundingClientRect(), dpr = Math.min(devicePixelRatio || 1, 2.5), w = Math.round(box.width * dpr), h = Math.round(box.height * dpr);
    if (this.canvas.width !== w || this.canvas.height !== h) { this.canvas.width = w; this.canvas.height = h; }
    Object.assign(this, { w, h, u: dpr, t: calm.matches ? 2 : now / 1000, big: Math.min(h * 0.085, w * 0.11), tall: h > w });
    this.sky(); if (s.fight) this.fight(s); else this.idle(s);
    this.people(s); this.roofs(); this.band(0); this.band(h - 15 * dpr);
  }
  high(v) { return this.h * (0.70 - 0.46 * v); }
  hand(lane) { return [this.w * (lane ? 0.83 : 0.17), this.h * 0.84]; }

  sky() {
    const { g, w, h, t } = this; g.fillStyle = SKY; g.fillRect(0, 0, w, h); g.fillStyle = HAZE; g.fillRect(0, h * 0.62, w, h * 0.38);
    const r = Math.min(w, h); this.dot(w / 2, h * 0.66, r * 0.3, mix(HAZE, MILK, 0.5)); this.dot(w / 2, h * 0.66, r * 0.19, MILK);
    for (let i = 0; i < 9; i++) this.kite(w * ((i * 0.131 + 0.05 + Math.sin(t * 0.12 + i) * 0.012) % 1), h * (0.2 + (i * 37 % 41) / 41 * 0.3 + Math.sin(t * 0.5 + i * 2) * 0.01), r * (0.014 + i % 3 * 0.004), mix([RED, MARIGOLD, PARROT, COBALT][i % 4], SKY, 0.35), Math.sin(t + i) * 14, false);
  }

  idle(s) {
    const { w, t } = this;
    for (const lane of s.rival ? [1, 0] : [0]) { // Above the paper on a tall screen, beside it on a wide one.
      const spread = this.tall ? 0.2 : 0.38, x = w * (0.5 + (lane ? spread : s.rival || !this.tall ? -spread : 0)) + Math.sin(t * 0.9 + lane) * 12 * this.u, y = this.high((this.tall ? 0.95 : 0.6) + lane * 0.06 + 0.04 * Math.sin(t * 1.3 + lane * 2)); this.string(this.hand(lane), [x, y], lane); this.kite(x, y, this.big * 1.35, LANE[lane], Math.sin(t * 1.1 + lane) * 9); }
  }

  fight(s) {
    const f = s.fight, { g, w, h, t, u } = this, hot = f.phase === 'PECH';
    const wire = f.wireBefore + (f.wire - f.wireBefore) * (f.phase === 'SHOW' ? ease(f.spent / 900) : 1), y = this.high(wire);
    this.wire(y, hot);
    const near = { SHOW: 0, PECH: ease(f.spent / 900), AFTER: 1 - ease((f.spent - 900) / 1200), DONE: 0 }[f.phase];
    for (const lane of s.alone ? [0] : [1, 0]) {
      const side = lane ? 1 : -1, x = w * (0.5 + side * (0.17 - 0.215 * near)) + Math.sin(t * 1.1 + lane) * 5 * u, k = this.high(f.height[lane]), a = f.spent / 1000;
      const burnt = f.phase === 'AFTER' && f.shocked[lane], cut = f.phase === 'AFTER' && !burnt && f.winner === 1 - lane && !f.shocked.some(Boolean);
      if (cut) this.kite(x + a * w * 0.16 * side, k - Math.sin(a * 2) * 24 * u + a * a * h * 0.05, this.big, LANE[lane], a * 95 * side);
      else if (burnt) { this.kite(x, y + a * a * h * 0.26, this.big, mix(LANE[lane], INK, 0.72), a * 210, false); if (f.spent < 700) this.bolt(x, y, this.big * 1.9 * (1 - f.spent / 900)); }
      else { this.string(this.hand(lane), [x, k], lane); this.kite(x, k, this.big, LANE[lane], side * 6 - (f.height[lane] - 0.5) * 10 * side + Math.sin(t * 2.3 + lane) * 5); }
    }
    if (hot && near > 0.9 && !s.alone) this.bolt(w / 2, this.high((f.height[0] + f.height[1]) / 2) + this.big * 2.1, this.big * 0.34);
    g.globalAlpha = 1;
    const n = s.alone ? 5 : 3, r = 11 * u;
    for (const lane of s.alone ? [0] : [0, 1]) for (let i = 0; i < n; i++) { const d = (26 + i * 26) * u; this.kite(lane ? w - d : d, 38 * u, r, (s.alone ? s.marks[i] : i < f.score[lane]) ? LANE[lane] : mix(SKY, INK, 0.25), 0, false); }
  }

  wire(y, hot) {
    const { g, w, h, t, u } = this, a = w * 0.02, b = w * 0.98;
    for (const x of [a, b]) { this.line([[x, y - 22 * u], [x, h]], INK, 8 * u); this.line([[x - 14 * u, y - 7 * u], [x + 14 * u, y - 7 * u]], INK, 5 * u); this.dot(x, y, 4 * u, MILK); }
    if (hot) { g.globalAlpha = 0.35 + 0.2 * Math.sin(t * 18); this.line([[a, y], [b, y]], RED, 14 * u); g.globalAlpha = 1; }
    this.line([[a, y], [b, y]], INK, 4.5 * u);
    if (hot) { for (let i = 0; i < 6; i++) if ((Math.trunc(t * 11) + i) % 3 === 0) this.bolt(w * (0.1 + 0.8 * ((i * 0.37 + Math.trunc(t * 2.2 + i) * 0.31) % 1)), y, 8 * u); }
    else for (const [i, k] of [0.2, 0.25, 0.79].entries()) { const x = w * k, v = y - 9 * u - Math.abs(Math.sin(t * 2 + i)) * 2 * u; this.oval(x, v, 5.5 * u, 9 * u, PARROT, 1.8 * u); this.dot(x + 1.5 * u, v - 3 * u, 1.4 * u, INK); this.dot(x + 5 * u, v - 2 * u, 2.2 * u, RED); }
  }

  people(s) {
    const tall = this.h * 0.24, wide = this.w * 0.3;
    for (const lane of s.alone || !s.rival && !s.fight ? [0] : [0, 1]) {
      const cx = this.w * (lane ? 0.85 : 0.15), top = this.h * 0.665;
      if (lane === 0 && s.points) this.mask(s.points, s.aspect, cx, top, wide, tall, LANE[0]); else if (s.fight || lane) this.phone(cx, top + tall * 0.5, tall * 0.62, LANE[lane], lane === 1);
    }
  }

  /** The player's own face as a painted mask, straight from the points the camera gives. */
  mask(p, aspect, cx, top, wide, tall, color) {
    const { g, u } = this, xs = OVAL.map(i => (1 - p[i].x) * aspect), ys = OVAL.map(i => p[i].y), x0 = Math.min(...xs), x1 = Math.max(...xs), y0 = Math.min(...ys), y1 = Math.max(...ys), k = Math.min(wide / (x1 - x0), tall / (y1 - y0)) * 0.92;
    const at = i => [cx + ((1 - p[i].x) * aspect - (x0 + x1) / 2) * k, top + tall / 2 + (p[i].y - (y0 + y1) / 2) * k];
    const shape = (ids, fill, line = 2) => { g.beginPath(); ids.forEach((i, n) => g[n ? 'lineTo' : 'moveTo'](...at(i))); g.closePath(); g.fillStyle = fill; g.fill(); if (line) { g.strokeStyle = INK; g.lineWidth = line * u; g.lineJoin = 'round'; g.stroke(); } };
    const [hx, hy] = at(10), r = (x1 - x0) * k * 0.5;
    for (let i = 0; i < 9; i++) { g.save(); g.translate(hx, hy + r); g.rotate((-64 + i * 16) * Math.PI / 180); this.oval(0, -r * 1.12, r * 0.14, r * 0.3, i % 2 ? MILK : RED, 2 * u); g.restore(); }
    shape(OVAL, color, 3.5); shape(BROWS[0], INK, 1); shape(BROWS[1], INK, 1); shape(EYES[0], MILK); shape(EYES[1], MILK);
    for (const i of [468, 473]) if (p[i]) { const [x, y] = at(i); this.dot(x, y, r * 0.075, INK); }
    shape(LIPS, RED); shape(MOUTH, INK, 0); const [bx, by] = at(9); this.dot(bx, by, r * 0.07, MARIGOLD);
  }

  phone(x, y, tall, color, friend) {
    const { g, t, u } = this, w = tall * 0.62; g.beginPath(); g.roundRect(x - w / 2, y - tall / 2, w, tall, tall * 0.12); g.fillStyle = color; g.fill(); g.strokeStyle = INK; g.lineWidth = 3 * u; g.stroke();
    g.fillStyle = MILK; g.fillRect(x - w * 0.38, y - tall * 0.38, w * 0.76, tall * 0.7);
    if (friend) { for (const s of [-1, 1]) this.dot(x + s * w * 0.17, y - tall * 0.12, tall * 0.05, INK); this.line([[x - w * 0.17, y + tall * 0.1], [x + w * 0.17, y + tall * 0.1]], INK, 3 * u); }
    else this.dot(x, y + Math.sin(t * 2.4) * tall * 0.14, tall * 0.09, color);
  }

  roofs() {
    const { g, w, h, u } = this, far = mix('#3b1c78', HAZE, 0.35);
    [0.27, 0.36, 0.47, 0.56, 0.65].forEach((x, i) => { const top = h * (0.8 + (i * 3 % 4) * 0.025); g.fillStyle = far; g.fillRect(w * x, top, w * 0.1, h - top); if (i % 2 === 0) { g.fillStyle = INK; g.fillRect(w * (x + 0.03), top - h * 0.035, w * 0.035, h * 0.035); } });
    for (const lane of [0, 1]) {
      const c = mix(LANE[lane], INK, 0.3), x0 = lane ? w * 0.69 : -4 * u, wide = w * 0.31 + 8 * u, top = h * 0.88;
      g.fillStyle = c; g.fillRect(x0, top, wide, h); g.fillStyle = mix(c, '#ffffff', 0.3); g.fillRect(x0, top + 3 * u, wide, 4 * u); g.strokeStyle = INK; g.lineWidth = 3 * u; g.strokeRect(x0, top, wide, h);
      for (let i = 0; i * 18 * u < wide; i++) { g.fillStyle = i % 2 ? INK : MARIGOLD; g.fillRect(x0 + i * 18 * u, top + 11 * u, 18 * u, 7 * u); }
    }
  }

  band(y) {
    const { g, w, u } = this, b = 15 * u; g.fillStyle = RED; g.fillRect(0, y, w, b);
    for (let x = 0; x < w; x += b) { g.beginPath(); g.moveTo(x, y + b); g.lineTo(x + b / 2, y + b * 0.25); g.lineTo(x + b, y + b); g.fillStyle = MARIGOLD; g.fill(); }
    this.line([[0, y ? y : b], [w, y ? y : b]], INK, 3 * u);
  }

  kite(x, y, r, color, turn, tail = true) {
    const { g, t } = this; g.save(); g.translate(x, y); g.rotate(turn * Math.PI / 180); g.scale(r / 10, r / 10); g.lineJoin = 'round'; g.strokeStyle = INK;
    const path = (pts, fill, line) => { g.beginPath(); pts.forEach(([a, b], i) => g[i ? 'lineTo' : 'moveTo'](a, b)); g.closePath(); if (fill) { g.fillStyle = fill; g.fill(); } if (line) { g.lineWidth = line; g.stroke(); } };
    if (tail) { g.beginPath(); g.moveTo(0, 12); g.bezierCurveTo(Math.sin(t * 5) * 5, 18, -Math.sin(t * 5) * 6, 23, Math.sin(t * 5 + 1) * 4, 30); g.lineWidth = 1.5; g.stroke(); }
    path([[0, 7], [4, 13], [-4, 13]], MARIGOLD, 1.1); path([[0, -10], [9, 0], [0, 10], [-9, 0]], color); path([[0, -10], [9, 0], [-9, 0]], mix(color, '#ffffff', 0.3)); this.dot(0, 2.8, 2.3, MILK);
    g.lineWidth = 0.9; g.beginPath(); g.moveTo(0, -10); g.lineTo(0, 10); g.moveTo(-9, 0); g.quadraticCurveTo(0, -8, 9, 0); g.stroke(); path([[0, -10], [9, 0], [0, 10], [-9, 0]], null, 1.4); g.restore();
  }
  string(a, b, lane) { const { g, t, u } = this, sag = 20 * u + Math.sin(t * 1.7 + lane) * 5 * u; for (const [c, w] of [[INK, 3.6], [MILK, 1.4]]) { g.beginPath(); g.moveTo(...a); g.quadraticCurveTo((a[0] + b[0]) / 2, (a[1] + b[1]) / 2 + sag, ...b); g.strokeStyle = c; g.lineWidth = w * u; g.stroke(); } }
  bolt(x, y, r) { if (r <= 0) return; const { g, t } = this, turn = Math.trunc(t * 14) * 1.1; g.beginPath(); for (let i = 0; i < 16; i++) { const a = turn + i * Math.PI / 8, k = i % 2 ? r * 0.42 : r; g.lineTo(x + Math.cos(a) * k, y + Math.sin(a) * k); } g.closePath(); g.fillStyle = MARIGOLD; g.fill(); g.strokeStyle = INK; g.lineWidth = Math.max(2, r * 0.13); g.lineJoin = 'round'; g.stroke(); }
  dot(x, y, r, c) { const { g } = this; g.beginPath(); g.arc(x, y, r, 0, 7); g.fillStyle = c; g.fill(); }
  oval(x, y, rx, ry, c, line) { const { g } = this; g.beginPath(); g.ellipse(x, y, rx, ry, 0, 0, 7); g.fillStyle = c; g.fill(); if (line) { g.strokeStyle = INK; g.lineWidth = line; g.stroke(); } }
  line(pts, c, w) { const { g } = this; g.beginPath(); pts.forEach((p, i) => g[i ? 'lineTo' : 'moveTo'](...p)); g.strokeStyle = c; g.lineWidth = w; g.lineCap = 'round'; g.stroke(); }
}

const OVAL = [10, 338, 297, 332, 284, 251, 389, 356, 454, 323, 361, 288, 397, 365, 379, 378, 400, 377, 152, 148, 176, 149, 150, 136, 172, 58, 132, 93, 234, 127, 162, 21, 54, 103, 67, 109];
const EYES = [[33, 7, 163, 144, 145, 153, 154, 155, 133, 173, 157, 158, 159, 160, 161, 246], [263, 249, 390, 373, 374, 380, 381, 382, 362, 398, 384, 385, 386, 387, 388, 466]];
const BROWS = [[70, 63, 105, 66, 107, 55, 65, 52, 53, 46], [300, 293, 334, 296, 336, 285, 295, 282, 283, 276]];
const LIPS = [61, 146, 91, 181, 84, 17, 314, 405, 321, 375, 291, 409, 270, 269, 267, 0, 37, 39, 40, 185];
const MOUTH = [78, 95, 88, 178, 87, 14, 317, 402, 318, 324, 308, 415, 310, 311, 312, 13, 82, 81, 80, 191];
