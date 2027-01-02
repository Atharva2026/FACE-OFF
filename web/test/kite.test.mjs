import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { BadParcel, FlightRecorder, KiteFight, course, open, pack, readFlight, readMs, tidy } from '../kite.js';
import { Reach } from '../face.js';

// Written by FlightTest.kt: a flight the app recorded, and the fight the app had against it.
const example = JSON.parse(readFileSync(new URL('example.json', import.meta.url)));
const name = e => e.is === 'shock' ? `shock ${e.lanes.join('+')}` : e.is === 'cut' ? `cut ${e.winner}` : e.is;
function play(step, limit = 100000) { const seen = []; for (let i = 0; i < limit; i++) { const e = step(); if (e) { seen.push(name(e)); if (e.is === 'over') return seen; } } throw Error('never ended'); }
function record(aim, dt = 16, names = ['Riya']) { const r = new FlightRecorder(); const seen = play(() => r.step(dt, aim(r.fight))); return { r, seen, flight: r.finish(names) }; }
const why = (w, f) => assert.throws(f, e => e instanceof BadParcel && e.why === w);

test('reads the app’s kite exactly', () => {
  const f = readFlight(`https://example.org/x#${example.code}`);
  f.wires.forEach((w, i) => assert.ok(Math.abs(w - example.wires[i]) < 1e-6));
  example.at.forEach((row, r) => row.forEach((h, i) => assert.ok(Math.abs(f.at(r + 1, i * 125) - h) < 1e-5, `round ${r + 1} at ${i * 125}`)));
  assert.deepEqual(f.names, ['Riya', 'अमन']);
});
test('has the same fight the app had', () => {
  const f = readFlight(example.code).fight();
  assert.deepEqual(play(() => f.step(16, f.wire - 0.07)), example.events); assert.deepEqual(f.score, example.score);
});
test('writes the same letters back', () => assert.equal(readFlight(example.code).code(), example.code));

test('whoever stays clear stays clear in the link, and whoever burns burns', () => {
  for (let n = 0; n < 60; n++) for (const dt of [7, 16.7, 33, 50]) {
    const { flight, seen } = record(f => f.round % 2 === 0 && f.phase === 'PECH' && f.spent > 900 ? f.wire + 0.05 : f.wire - 0.012 + 0.02 * Math.sin(f.spent / 90), dt);
    const alone = seen.filter(e => /shock|cut|level/.test(e)).map(e => e.startsWith('shock')), g = readFlight(flight.code()).fight();
    const ghost = play(() => g.step(dt, 0.05)).filter(e => /shock|cut|level/.test(e)).map(e => e === 'shock 1');
    assert.deepEqual(ghost, alone.slice(0, ghost.length)); assert.ok(ghost.length >= 3);
  }
});
test('an unfinished flight is not a kite', () => { const r = new FlightRecorder(); for (let i = 0; i < 900; i++) r.step(16, 0.4); assert.equal(r.finish(['A']), null); });
test('keeps the last five flyers', () => assert.deepEqual(record(f => f.wire - 0.1, 16, [...'ABCDEF']).flight.names, [...'BCDEF']));
test('wires sit in the sky, apart from each other', () => { for (let n = 0; n < 300; n++) { const c = course(); assert.equal(c.length, 5); c.forEach((w, i) => { assert.ok(w >= 0.415 && w <= 0.805); if (i) assert.ok(Math.abs(w - c[i - 1]) > 0.09); }); } });

test('says what is wrong with a link', () => {
  why('NOT_OURS', () => readFlight('hello')); why('NOT_OURS', () => readFlight('')); why('NOT_OURS', () => readFlight('<img src=x onerror=alert(1)>'));
  why('DAMAGED', () => readFlight(example.code.slice(0, -9))); why('DAMAGED', () => readFlight(example.code.replace('Rk8BA', 'Rk8BB')));
  why('NEWER', () => readFlight(pack(2, [1], 9))); why('CARD', () => readFlight(pack(1, [1, 2, 3])));
  why('DAMAGED', () => readFlight(pack(2, [...Array(5).fill(250), ...Array(230).fill(100), 0]))); why('DAMAGED', () => readFlight(pack(2, [...Array(235).fill(100), 1, 2, 0xff, 0xff])));
});
test('every single wrong letter is caught', () => {
  for (let i = 0; i < example.code.length; i++) { const c = example.code[i] === 'A' ? 'B' : 'A', t = example.code.slice(0, i) + c + example.code.slice(i + 1); assert.throws(() => open(2, t), BadParcel, `letter ${i}`); }
});
test('names are one plain line', () => {
  assert.equal(tidy('  Ri\u202Eya\n\tShah  '), 'Riya Shah'); assert.equal(tidy('क्ष\u200Dमा'), 'क्ष\u200Dमा'); assert.equal(tidy('a'.repeat(40)).length, 24); assert.ok(new TextEncoder().encode(tidy('शर्मा परिवार वाले')).length <= 24);
});

test('a movement becomes a height', () => {
  const r = new Reach([3, 4, 5]), face = v => Array.from({ length: 52 }, (_, i) => i === 3 || i === 4 ? v : 0.05);
  for (let i = 0; i < 20; i++) r.relax(face(0.1)); for (let i = 0; i < 40; i++) r.stretch(face(0.1 + 0.6 * i / 40)); assert.ok(r.finish());
  assert.ok(r.value(face(0.1)) < 0.01); assert.ok(Math.abs(r.value(face(0.35)) - 0.5) < 0.1);
  const still = new Reach([3, 4, 5]); for (let i = 0; i < 20; i++) { still.relax(face(0.1)); still.stretch(face(0.13)); } assert.equal(still.finish(), false);
});

test('gives the same reading time as the app', () => {
  assert.equal(readMs(''), 0);
  assert.equal(readMs('Relax your face. Mouth closed.'), 700 + 5 * 380 + 250);
});
