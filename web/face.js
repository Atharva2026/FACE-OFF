// Turns a movement into a height, in the browser. The camera picture is read here and dropped.

const VERSION = '1.5.0', FROM = `https://cdn.jsdelivr.net/npm/@mediapipe/tasks-vision@${VERSION}`;
const GAZE = new Set([11, 12, 13, 14, 15, 16, 17, 18]), JAW_OPEN = 25, FAINT = 0.12;
const size = v => Math.hypot(...v);

export const MOVES = { brows: { say: 'Raise your eyebrows', signals: [3, 4, 5] }, mouth: { say: 'Open your mouth wide', signals: [25] } };
export const mouthShut = x => x[JAW_OPEN] < 0.35;

/** 0 is this person's resting face, 1 is as far as they went in the warm-up. Mirrors Reach.kt. */
export class Reach {
  constructor(signals) { this.signals = signals; this.sum = null; this.n = 0; this.moves = []; this.way = null; }
  relax(x) { this.sum ??= x.map(() => 0); x.forEach((v, i) => { this.sum[i] += v; }); this.n++; }
  stretch(x) { this.moves.push(x); }
  finish() {
    if (!this.sum || this.moves.length < 5) return false;
    const use = new Set(this.signals);
    const away = this.moves.map(x => x.map((v, i) => use.has(i) && !GAZE.has(i) ? v - this.sum[i] / this.n : 0)).sort((a, b) => size(b) - size(a));
    const best = away.slice(0, Math.max(3, Math.trunc(away.length * 0.3)));
    const mean = this.sum.map((_, i) => best.reduce((s, x) => s + x[i], 0) / best.length), top = Math.max(...mean.map(Math.abs));
    for (let i = 0; i < mean.length; i++) if (Math.abs(mean[i]) < top * 0.3) mean[i] = 0;
    this.length = size(mean); if (this.length < FAINT) return false;
    this.way = mean; this.moves = []; return true;
  }
  value(x) { if (!this.way) return 0; let dot = 0; for (let i = 0; i < x.length; i++) dot += this.way[i] * (x[i] - this.sum[i] / this.n); return Math.min(1.4, Math.max(0, dot / this.length ** 2)); }
}

/** Takes the shake out without adding much delay. Mirrors OneEuro. */
export class Smooth {
  filter(t, v) {
    if (this.x === undefined) { this.x = v; this.dx = 0; this.t = t; return v; }
    const dt = Math.max(1e-3, (t - this.t) / 1000); this.t = t;
    const a = cut => 1 / (1 + 1 / (2 * Math.PI * cut * dt));
    this.dx += a(1) * ((v - this.x) / dt - this.dx); this.x += a(1.5 + 4 * Math.abs(this.dx)) * (v - this.x);
    return this.x;
  }
}

/** Why the camera can't be used, in words somebody can act on. */
export function trouble(e) {
  if (e?.name === 'NotAllowedError' || e?.name === 'SecurityError') return 'The camera is blocked for this page. Allow it in the browser, or use your finger.';
  if (e?.name === 'NotFoundError' || e?.name === 'OverconstrainedError') return 'There is no front camera here. Use your finger.';
  if (e?.name === 'NotReadableError' || e?.name === 'AbortError') return 'Another app is using the camera. Close it and try again.';
  if (e?.message === 'no camera here') return 'This app won’t lend its camera. Open the link in Chrome or Safari, or use your finger.';
  return 'The face reader didn’t load. Check the connection, or use your finger.';
}

export class Eyes {
  constructor() { this.video = Object.assign(document.createElement('video'), { muted: true, playsInline: true }); this.seenAt = -1e9; this.turn = 0; }
  get seen() { return performance.now() - this.seenAt < 500; }

  /** Camera first, while the tap still counts as permission to ask. */
  async start(onFace) {
    this.stop(); const mine = this.turn;
    if (!navigator.mediaDevices?.getUserMedia) throw new Error('no camera here');
    const stream = await navigator.mediaDevices.getUserMedia({ audio: false, video: { facingMode: 'user', width: { ideal: 640 }, height: { ideal: 480 } } });
    if (mine !== this.turn) { stream.getTracks().forEach(t => t.stop()); return false; }
    this.stream = stream; this.video.srcObject = stream; await this.video.play();
    this.model ??= await load();
    if (mine !== this.turn) return false;
    let last = -1;
    const look = () => {
      if (mine !== this.turn) return;
      if (this.video.currentTime !== last && this.video.videoWidth) {
        last = this.video.currentTime; const now = performance.now();
        let r; try { r = this.model.detectForVideo(this.video, now); } catch (e) { console.warn(e); }
        const points = r?.faceLandmarks?.[0], shapes = r?.faceBlendshapes?.[0]?.categories;
        if (points && shapes) { this.seenAt = now; this.points = points; this.aspect = this.video.videoWidth / this.video.videoHeight; onFace(shapes.map(c => c.score), now); }
      }
      requestAnimationFrame(look);
    };
    look(); return true;
  }
  stop() { this.turn++; this.stream?.getTracks().forEach(t => t.stop()); this.stream = null; this.video.srcObject = null; this.seenAt = -1e9; }
}

async function load() {
  const { FaceLandmarker, FilesetResolver } = await import(`${FROM}/vision_bundle.mjs`);
  const files = await FilesetResolver.forVisionTasks(`${FROM}/wasm`);
  const make = delegate => FaceLandmarker.createFromOptions(files, { baseOptions: { modelAssetPath: new URL('face_landmarker.task', import.meta.url).href, delegate }, runningMode: 'VIDEO', numFaces: 1, outputFaceBlendshapes: true });
  try { return await make('GPU'); } catch (e) { console.warn(e); return make('CPU'); }
}
