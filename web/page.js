import { BadParcel, FlightRecorder, ROUNDS, readFlight, readMs, tidy } from './kite.js';
import { Eyes, MOVES, Reach, Smooth, mouthShut, trouble } from './face.js';
import { Painter } from './draw.js';

const $ = id => document.getElementById(id);
const painter = new Painter($('sky')), eyes = new Eyes();
const WARM = { relax: 4500, stretch: 5500 }, PATIENCE = 6000;

/** stage: desk, loading, relax, stretch, fly, send, over */
const s = { stage: 'desk', rival: null, alone: true, fight: null, rec: null, packed: null, marks: [], news: '', hold: 0, finger: false, move: 'brows', level: 0, points: null, aspect: 1, spent: 0, waited: 0, open: false, faint: false, oops: '', me: '', warm: false };
try { s.me = tidy(localStorage.getItem('name') ?? ''); } catch { /* no storage here: the name is just typed again */ }
let reach, smooth;

// ---- arriving ----

function arrive() {
  eyes.stop(); Object.assign(s, { stage: 'desk', rival: null, fight: null, packed: null, oops: '', faint: false, warm: false, points: null });
  const code = location.hash.slice(1);
  if (code) try { s.rival = readFlight(code); } catch (e) {
    if (!(e instanceof BadParcel)) throw e;
    s.oops = { NEWER: 'This kite was made with a newer FaceOff. Reload the page and try again.', CARD: 'That link holds an Ishara Card, not a kite. Open it in the FaceOff app.', DAMAGED: 'Part of the link is missing. Ask for it again, or copy the whole message.' }[e.why] ?? 'That link doesn’t hold a kite.';
  }
  s.alone = !s.rival; show();
}
const friend = () => s.rival?.names.at(-1) ?? 'Your friend';

// ---- flying ----

async function begin(alone, finger) {
  sound.wake(); Object.assign(s, { alone, finger, oops: '', faint: false, fight: null, level: 0 });
  if (finger) { eyes.stop(); s.points = null; s.warm = false; return fly(); }
  if (s.warm && eyes.stream) return fly();
  s.stage = 'loading'; show();
  try { if (!await eyes.start(onFace)) return; } catch (e) { console.warn(e); if (s.stage !== 'loading') return; eyes.stop(); s.stage = 'desk'; s.oops = trouble(e); return show(); }
  warmUp();
}
function warmUp() { reach = new Reach(MOVES[s.move].signals); smooth = new Smooth(); stage('relax'); }
function stage(name) { s.stage = name; s.spent = 0; s.waited = 0; s.open = false; sound.tap(); show(); }

function fly() {
  s.marks = []; s.news = ''; s.hold = 0; s.packed = null; s.level = 0;
  if (s.alone) { s.rec = new FlightRecorder(); s.fight = s.rec.fight; } else { s.rec = null; s.fight = s.rival.fight(); }
  stage('fly');
}

function onFace(x, t) {
  s.points = eyes.points; s.aspect = eyes.aspect;
  if (s.stage === 'relax') { s.open = !mouthShut(x); if (!s.open || s.waited >= PATIENCE) reach.relax(x); }
  else if (s.stage === 'stretch') { if (s.spent > 1000) reach.stretch(x); }
  else if (s.stage === 'fly' && !s.finger) s.level = smooth.filter(t, reach.value(x));
}

function tick(dt) {
  if (!(s.stage in WARM) && s.stage !== 'fly') return;
  s.away = !s.finger && !eyes.seen; if (s.away) return;
  if (s.stage === 'fly') return flying(dt);
  if (s.stage === 'relax' && s.open && s.waited < PATIENCE) { s.waited += dt; return; }
  s.spent += dt; if (s.spent < WARM[s.stage]) return;
  if (s.stage === 'relax') return stage('stretch');
  s.warm = reach.finish(); if (s.warm) fly(); else { s.stage = 'desk'; s.faint = true; show(); }
}

function flying(dt) {
  // What happened stays up until it has been read.
  if (s.hold > 0 && s.fight.phase === 'AFTER' && s.fight.spent >= s.fight.length - 100) { s.hold -= dt; return; }
  const e = s.rec ? s.rec.step(dt, s.level) : s.fight.step(dt, s.level); if (!e) return;
  const name = friend();
  if (e.is === 'cross') sound.tap();
  if (e.is === 'shock') { s.marks.push(false); sound.zap(); navigator.vibrate?.(160); s.news = !s.alone && e.lanes.length === 2 ? 'Both kites hit the wire' : e.lanes[0] === 0 ? 'You touched the wire' : `${name} touched the wire`; }
  if (e.is === 'cut') { s.marks.push(true); s.alone ? sound.bell() : sound.snap(); s.news = s.alone ? 'Safe, just under the wire' : e.winner === 0 ? 'You were higher' : `${name} was higher`; }
  if (e.is === 'level') { s.marks.push(true); sound.bell(); s.news = s.alone ? 'Safe, but very low. Easy to beat' : 'Same height. Nobody is cut'; }
  if (e.is === 'shock' || e.is === 'cut' || e.is === 'level') s.hold = Math.max(0, readMs(`Bo kaata! ${s.news}`) - s.fight.length);
  if (e.is === 'over') { sound.horn(); if (s.alone) { eyes.stop(); s.points = null; s.warm = false; tie(); s.stage = 'send'; } else s.stage = 'over'; show(); }
}
function tie() { s.packed = s.rec.finish([...(s.rival?.names ?? []), s.me]); }
const link = () => `${location.origin}${location.pathname}#${s.packed.code()}`;

// ---- words and buttons ----

function words() {
  const f = s.fight, count = f ? Math.ceil((f.length - f.spent) / 1000) : 0, left = Math.max(1, Math.ceil((WARM[s.stage] - s.spent) / 1000));
  if (s.away && (s.stage in WARM || s.stage === 'fly')) return ['Come back!', 'The wire waits for you'];
  switch (s.stage) {
    case 'desk': return s.rival ? [s.rival.names.length ? `${friend()}’s kite is up` : 'A kite is up', ''] : ['Kati Patang', ''];
    case 'loading': return ['One moment', 'Opening the camera and the face reader'];
    case 'relax': return ['Relax your face', s.open && s.waited < PATIENCE ? 'Close your mouth first' : `Mouth closed, face still. ${left}`];
    case 'stretch': return [`${MOVES[s.move].say}!`, `As far as you can, and hold it. ${left}`];
    case 'fly': if (f.phase === 'PECH') return [`Hold it! ${count}`, '']; if (f.phase === 'AFTER') return [f.shocked[0] ? 'Burnt!' : s.alone ? 'Safe!' : f.winner === null ? 'Nobody is cut' : 'Bo kaata!', s.news];
      return ['Get under the wire', f.round === 1 ? `Practise now. It counts in ${count}` : `Crossing ${f.round} of ${ROUNDS}. It counts in ${count}`];
    case 'send': return ['Your kite is packed', s.rec.safe === ROUNDS ? 'You missed the wire all five times' : `You missed the wire ${s.rec.safe} of ${ROUNDS} times`];
    case 'over': { const [a, b] = f.score; return [f.leader === null ? 'Barabar!' : 'Bo kaata!', f.leader === null ? `A draw, ${a} all` : f.leader === 0 ? `You cut ${friend()}, ${a} to ${b}` : `${friend()} cut you, ${b} to ${a}`]; }
  }
}
const say = (id, text) => { const e = $(id); if (e.textContent !== text) e.textContent = text; e.hidden = !text; };

function caption() {
  const [title, line] = words(); say('title', title); say('line', line);
  const flying = s.stage === 'fly' && s.fight.phase !== 'AFTER' && !s.away, a = flying && s.fight.advice();
  say('advice', !flying ? '' : a === 'GOOD' ? 'Good. Hold it there' : a === 'UP' ? `Higher! ${s.finger ? 'Slide up' : MOVES[s.move].say}` : s.finger ? 'Too high! Slide down' : 'Too high! Do it less');
}

/** Only when the stage changes, so buttons never move under a finger. */
function show() {
  document.body.dataset.stage = s.stage; caption();
  const at = id => s.stage === id, others = s.rival?.names.slice(0, -1) ?? [];
  $('desk').hidden = !at('desk'); $('send').hidden = !at('send'); $('over').hidden = !at('over'); $('stop').hidden = !(at('fly') || at('loading') || s.stage in WARM);
  if (at('desk')) {
    say('oops', s.oops || (s.faint ? 'We hardly saw that move. Go bigger, or try the other one.' : ''));
    say('about', s.rival ? 'Be higher than this kite at each crossing, but never touch the wire. Move a little to fly low, a lot to fly high.' : 'Fly five crossings just under the wire, without touching it. Move a little to fly low, a lot to fly high. Then send your flight, and a friend fights it.');
    say('before', others.length ? `Flown before by ${others.join(', ')}` : '');
    $('face').textContent = s.rival ? 'Fight with my face' : 'Fly with my face';
    $('app').hidden = !(s.rival && /Android/i.test(navigator.userAgent)); if (s.rival) $('app').href = `faceoff:${location.hash.slice(1)}`;
  }
  if (at('send')) { $('name').value = s.me; $('copied').hidden = true; $('share').textContent = navigator.share ? 'Send the link' : 'Copy the link'; }
}

$('face').onclick = () => begin(!s.rival, false);
$('finger').onclick = () => begin(!s.rival, true);
for (const b of document.querySelectorAll('[name=move]')) b.onchange = () => { s.move = b.value; s.warm = false; };
$('again').onclick = () => begin(false, s.finger);
$('mine').onclick = () => begin(true, s.finger);
$('refly').onclick = () => begin(true, s.finger);
$('stop').onclick = () => { eyes.stop(); Object.assign(s, { stage: 'desk', fight: null, points: null, warm: false }); show(); };
$('name').oninput = e => { s.me = tidy(e.target.value); try { localStorage.setItem('name', s.me); } catch { /* typed again next time */ } tie(); $('copied').hidden = true; };
$('send').onsubmit = async e => {
  e.preventDefault(); const text = s.me ? `${s.me} sent you a kite. Cut it with your face:` : 'Cut my kite, with your face:', url = link();
  if (navigator.share) try { return await navigator.share({ text, url }); } catch (x) { if (x.name === 'AbortError') return; }
  try { await navigator.clipboard.writeText(`${text} ${url}`); say('copied', 'Copied. Paste it to a friend.'); } catch { const o = $('copied'); say('copied', url); getSelection().selectAllChildren(o); }
};
const drag = e => { if (!s.finger || s.stage !== 'fly') return; const r = $('sky').getBoundingClientRect(); s.level = e.buttons || e.type === 'pointerdown' ? Math.min(1.2, Math.max(0, (0.7 - (e.clientY - r.top) / r.height) / 0.46)) : 0; };
for (const t of ['pointerdown', 'pointermove', 'pointerup', 'pointercancel']) $('sky').addEventListener(t, drag);
$('sky').addEventListener('pointerdown', e => $('sky').setPointerCapture(e.pointerId));
addEventListener('hashchange', arrive);
addEventListener('pagehide', () => eyes.stop());
addEventListener('pageshow', e => { if (e.persisted) arrive(); });            // Back brings the old page with its camera off

// ---- four small noises ----

const sound = {
  wake() { try { this.c ??= new (window.AudioContext ?? window.webkitAudioContext)(); this.c.resume(); } catch { this.c = null; } },
  note(from, to, long, type = 'sine', loud = 0.25) { const c = this.c; if (!c) return; const o = c.createOscillator(), g = c.createGain(), t = c.currentTime; o.type = type; o.frequency.setValueAtTime(from, t); o.frequency.exponentialRampToValueAtTime(to, t + long); g.gain.setValueAtTime(loud, t); g.gain.exponentialRampToValueAtTime(0.001, t + long); o.connect(g).connect(c.destination); o.start(); o.stop(t + long); },
  tap() { this.note(140, 62, 0.28); }, bell() { this.note(1320, 1310, 0.5, 'sine', 0.14); }, snap() { this.note(900, 120, 0.16, 'triangle', 0.3); }, zap() { this.note(90, 2200, 0.3, 'sawtooth', 0.12); }, horn() { this.note(392, 388, 0.5, 'square', 0.08); setTimeout(() => this.note(523, 520, 0.7, 'square', 0.08), 180); },
};

let last = performance.now();
function frame(now) { const dt = Math.min(50, Math.max(0, now - last)); last = now; tick(dt); caption(); painter.paint(s, now); requestAnimationFrame(frame); }
arrive(); requestAnimationFrame(frame);
