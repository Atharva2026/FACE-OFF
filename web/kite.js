// The kite fight's rules and the link format. This mirrors KiteFight.kt, Flight.kt and Parcel.kt in the app, and
// test/kite.test.mjs holds both to the same example. Change one and the other has to change too.

export const ROUNDS = 5, SAMPLES = 46, GRID = 200, LOW = 0.42, HIGH = 0.8;
const MS = { SHOW: 3200, PECH: 3000, AFTER: 2600, DONE: 0 };
const LAG_MS = 110, FIRST_MS = 8000, TOUCH_MS = 100, GRACE_MS = 300, LAST_MS = 400, CLOSE = 0.02;
const NAME = 24, FLYERS = 5, KITE = 2, CARD = 1, VERSION = 1;
const clamp = (v, a, b) => Math.min(b, Math.max(a, v));

// ---- the link ----

export class BadParcel extends Error { constructor(why) { super(why); this.why = why; } }
const bad = why => { throw new BadParcel(why); };

const TABLE = Uint32Array.from({ length: 256 }, (_, n) => { for (let k = 0; k < 8; k++) n = n & 1 ? 0xEDB88320 ^ (n >>> 1) : n >>> 1; return n; });
function check(b) { let c = ~0; for (const x of b) c = TABLE[(c ^ x) & 255] ^ (c >>> 8); c = ~c >>> 0; return [c >>> 24, c >>> 16 & 255, c >>> 8 & 255, c & 255]; }
const letters = b => btoa(String.fromCharCode(...b)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');

export function pack(kind, body, version = VERSION) { const inside = [0x46, 0x4F, version, kind, ...body]; return letters([...inside, ...check(inside)]); }

export function open(kind, text) {
  if (text.length > 6000) bad('NOT_OURS');
  const t = text.trim(), code = t.slice(t.lastIndexOf('#') + 1).replace(/^faceoff:/, '');
  if (!/^Rk8[A-Za-z0-9_-]*$/.test(code)) bad('NOT_OURS');
  let all; try { all = Uint8Array.from(atob(code.replace(/-/g, '+').replace(/_/g, '/')), c => c.charCodeAt(0)); } catch { bad('DAMAGED'); }
  if (all.length < 4) bad('DAMAGED');
  if (all[2] > VERSION) bad('NEWER');
  if (all.length < 8 || letters(all) !== code) bad('DAMAGED');
  const inside = all.slice(0, -4), sum = check(inside);
  if (sum.some((v, i) => v !== all[all.length - 4 + i])) bad('DAMAGED');
  if (all[3] !== kind) bad(all[3] === CARD ? 'CARD' : 'OTHER_KIND');
  return inside.slice(4);
}

/** A name as it may be shown: one line, no hidden characters, cut between letters. */
export function tidy(s, bytes = NAME) {
  const line = s.replace(/[\s\p{Z}]+/gu, ' ').trimStart().replace(/(?![\u200C\u200D])\p{C}/gu, '');
  let out = '', used = 0; const e = new TextEncoder();
  for (const c of line) { const n = e.encode(c).length; if (used + n > bytes) break; used += n; out += c; }
  return out.trim();
}

// ---- a flight ----

export class Flight {
  constructor(wire, high, names) { this.wire = wire; this.high = high; this.names = names; this.wires = wire.map(w => w / GRID); }
  at(round, ms) {
    const h = this.high[clamp(round - 1, 0, ROUNDS - 1)], x = clamp(ms, 0, MS.PECH) * (SAMPLES - 1) / MS.PECH, i = Math.min(Math.trunc(x), SAMPLES - 2);
    return (h[i] + (h[i + 1] - h[i]) * (x - i)) / GRID;
  }
  during(f) {
    if (f.phase === 'PECH') return this.at(f.round, f.spent);
    if (f.phase !== 'SHOW') return f.height[1];
    const from = f.round === 1 ? 0 : this.at(f.round - 1, MS.PECH), k = clamp(f.spent / f.length, 0, 1);
    return from + (this.at(f.round, 0) - from) * (k * k * (3 - 2 * k));
  }
  fight() { return new KiteFight({ goal: 3, course: this.wires, rival: this }); }
  code() {
    const b = [...this.wire, ...this.high.flat(), this.names.length];
    for (const n of this.names) { const t = new TextEncoder().encode(tidy(n)); b.push(t.length, ...t); }
    return pack(KITE, b);
  }
}

export function readFlight(text) {
  const b = open(KITE, text); let i = 0;
  const u8 = () => i < b.length ? b[i++] : bad('DAMAGED');
  const wire = Array.from({ length: ROUNDS }, u8);
  if (!wire.every(w => w >= Math.trunc(LOW * GRID) - 1 && w <= Math.trunc(HIGH * GRID) + 1)) bad('DAMAGED');
  const high = Array.from({ length: ROUNDS }, () => Array.from({ length: SAMPLES }, u8));
  const n = u8(); if (n > FLYERS) bad('DAMAGED');
  const names = Array.from({ length: n }, () => {
    const len = u8(); if (len > NAME || i + len > b.length) bad('DAMAGED');
    try { return tidy(new TextDecoder('utf-8', { fatal: true }).decode(b.slice(i, i += len))); } catch { bad('DAMAGED'); }
  });
  if (i !== b.length) bad('DAMAGED');
  return new Flight(wire, high, names.filter(Boolean));
}

// ---- the fight ----

/** Five wires, each at least a hand away from the one before. */
export function course(random = Math.random) {
  const out = [0.6];
  while (out.length <= ROUNDS) { const w = LOW + random() * (HIGH - LOW); if (Math.abs(w - out.at(-1)) >= 0.1) out.push(w); }
  return out.slice(1).map(w => Math.round(w * GRID) / GRID);
}

/** Lane 0 is the person here. Lane 1 is [rival], flown again from its record. */
/** Long enough to read [text] without hurrying. The app has the same rule in Reading.kt. */
export function readMs(text) { const words = text.trim().split(/\s+/).filter(Boolean).length; return words ? 700 + words * 380 + (text.match(/[.!?:]\s/g) ?? []).length * 250 : 0; }

export class KiteFight {
  constructor({ goal, course, rival = null }) {
    Object.assign(this, { goal, course, rival, height: [0, 0], score: [0, 0], shocked: [false, false], phase: 'SHOW', spent: 0, round: 1, wire: course[0], wireBefore: course[0], winner: null, touching: [0, 0], late: [0, 0] });
  }
  get length() { return this.phase === 'SHOW' && this.round === 1 ? FIRST_MS : MS[this.phase]; }
  get leader() { const [a, b] = this.score; return a > b ? 0 : b > a ? 1 : null; }
  advice() { const d = this.wire - this.height[0]; return d < 0.04 ? 'DOWN' : d > 0.16 ? 'UP' : 'GOOD'; }

  step(dt, level) {
    if (this.phase === 'DONE') return null;
    const pull = 1 - Math.exp(-dt / LAG_MS);
    this.height[0] += (clamp(level, 0, 1.3) - this.height[0]) * pull;
    this.height[1] -= this.height[1] * pull;
    this.spent += dt;
    if (this.rival) this.height[1] = this.rival.during(this);
    if (this.phase === 'SHOW') { if (this.spent >= this.length) { this.enter('PECH'); return { is: 'cross' }; } }
    else if (this.phase === 'PECH') {
      if (this.spent > GRACE_MS) {
        for (const i of [0, 1]) { this.touching[i] = this.height[i] >= this.wire ? this.touching[i] + dt : 0; if (this.touching[i] >= TOUCH_MS) this.shocked[i] = true; }
        const out = [0, 1].filter(i => this.shocked[i]);
        if (out.length) { this.end(out.length === 2 ? null : 1 - out[0]); return { is: 'shock', lanes: out }; }
      }
      if (this.spent > MS.PECH - LAST_MS) for (const i of [0, 1]) this.late[i] += this.height[i] * dt;
      if (this.spent >= MS.PECH) {
        const gap = (this.late[0] - this.late[1]) / LAST_MS;
        this.end(Math.abs(gap) < CLOSE ? null : gap > 0 ? 0 : 1);
        return this.winner === null ? { is: 'level' } : { is: 'cut', winner: this.winner };
      }
    } else if (this.spent >= MS.AFTER) {
      if (Math.max(...this.score) >= this.goal || this.round >= ROUNDS) { this.enter('DONE'); return { is: 'over' }; }
      this.round++; this.wireBefore = this.wire; this.wire = this.course[this.round - 1];
      this.shocked = [false, false]; this.touching = [0, 0]; this.late = [0, 0]; this.winner = null;
      this.enter('SHOW'); return { is: 'next' };
    }
    return null;
  }
  end(w) { this.winner = w; if (w !== null) this.score[w]++; this.enter('AFTER'); }
  enter(p) { this.phase = p; this.spent = 0; }
}

/** One person flies five crossings alone, and it is written down. */
export class FlightRecorder {
  constructor(wires = course()) { this.wires = wires; this.fight = new KiteFight({ goal: 99, course: wires }); this.crossings = Array.from({ length: ROUNDS }, () => ({ t: [], h: [], burntAt: -1 })); }
  step(dt, level) {
    const f = this.fight, crossing = f.phase === 'PECH', c = this.crossings[f.round - 1], at = f.spent + dt;
    if (crossing && !c.t.length) { c.t.push(0); c.h.push(f.height[0]); }
    const e = f.step(dt, level);
    if (crossing) { c.t.push(at); c.h.push(f.height[0]); if (e?.is === 'shock') c.burntAt = at; }
    return e;
  }
  get safe() { return this.crossings.filter(c => c.t.length && c.burntAt < 0).length; }
  finish(names) {
    if (this.fight.phase !== 'DONE') return null;
    const wire = this.wires.map(w => Math.round(w * GRID));
    return new Flight(wire, this.crossings.map((c, r) => squeeze(c, wire[r])), names.map(n => tidy(n)).filter(Boolean).slice(-FLYERS));
  }
}

function squeeze(c, wire) {
  return Array.from({ length: SAMPLES }, (_, k) => {
    const t = k * MS.PECH / (SAMPLES - 1); let i = 0; while (i + 1 < c.t.length && c.t[i + 1] <= t) i++;
    const j = Math.min(i + 1, c.t.length - 1), h = i === j ? c.h[i] : c.h[i] + (c.h[j] - c.h[i]) * clamp((t - c.t[i]) / (c.t[j] - c.t[i]), 0, 1);
    const q = clamp(Math.floor(h * GRID + 0.001), 0, 255);
    if (c.burntAt < 0) return Math.min(q, wire - 1);
    return t >= Math.min(c.burntAt - TOUCH_MS, MS.PECH - 300) ? Math.max(q, wire + 2) : q;
  });
}
