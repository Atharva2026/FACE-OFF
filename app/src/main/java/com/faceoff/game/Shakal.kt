package com.faceoff.game

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faceoff.Flag
import com.faceoff.core.SameFace
import com.faceoff.core.SteadyPick
import com.faceoff.core.mouthShut
import com.faceoff.input.PhotoFace
import com.faceoff.input.PhotoFaces
import com.faceoff.voice.Fx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Wahi Shakal, the same face. Make a face and the photo with that face comes forward. It compares what faces are
 * doing, not whose they are. The photos live in memory and are gone when the app closes or somebody says forget.
 */
class Shakal(private val game: Game, private val context: Context) {
    enum class Stage { PICK, READING, RELAX, LIVE }
    var stage by mutableStateOf(Stage.PICK); private set
    var faces by mutableStateOf<List<PhotoFace>>(emptyList()); private set
    var done by mutableIntStateOf(0); private set
    var total by mutableIntStateOf(0); private set
    /** What came of the last pile of photos, when it wasn't simply fine. */
    var news by mutableStateOf<String?>(null); private set
    var left by mutableIntStateOf(3); private set
    var openMouth by mutableStateOf(false); private set
    /** The photo in front, then the next ones. */
    var order by mutableStateOf<List<Int>>(emptyList()); private set
    /** How alike the photo in front is, 0 to 1. */
    var alike by mutableFloatStateOf(0f); private set

    private val scope = MainScope(); private var job: Job? = null
    private val guard = Any()
    private var looks: List<FloatArray> = emptyList()
    private var sum = FloatArray(52); private var n = 0; private var rest = FloatArray(52)
    private var now = FloatArray(52); private var fresh = false
    private var steady = SteadyPick(); private var scores = FloatArray(0)
    @Volatile private var live = Stage.PICK; @Volatile private var open = false
    private var spent = 0L; @Volatile private var waited = 0L; private var last = 0L

    private fun set(s: Stage) { stage = s; live = s; spent = 0; waited = 0; last = SystemClock.elapsedRealtime() }

    /** Coming in again finds the photos still there, but never a face left over from the person before. */
    fun open() { news = null; if (faces.isEmpty()) set(Stage.PICK) else relax() }
    fun close() { job?.cancel(); job = null; if (stage == Stage.READING) set(Stage.PICK) }
    fun forget() { close(); faces = emptyList(); looks = emptyList(); order = emptyList(); news = null; set(Stage.PICK) }

    fun read(uris: List<Uri>) {
        if (uris.isEmpty() || job?.isActive == true) return
        game.tracker.stop(); news = null; done = 0; total = uris.size; set(Stage.READING)
        job = scope.launch {
            val found = ArrayList<PhotoFace>(); var bad = 0; var ready = true
            withContext(Dispatchers.Default) {
                PhotoFaces(context).use { reader ->
                    ready = reader.ready
                    if (ready) for (u in uris) { ensureActive(); val r = reader.read(u); if (r == null) bad++ else found += r; withContext(Dispatchers.Main) { done++ }; if (found.size + faces.size >= MOST) break }
                }
            }
            game.diary.note("Shakal", "$total photos, ${found.size} faces, $bad unreadable")
            val all = (faces + found).take(MOST)
            if (!ready) { news = "The face model didn't load. Close FaceOff and open it again."; set(Stage.PICK); return@launch }
            if (found.isEmpty()) { news = if (bad == total) "Those photos couldn't be opened" else "No face big enough to read in those"; if (faces.isEmpty()) set(Stage.PICK) else relax(); return@launch }
            val usual = SameFace.usual(all.map { it.shapes }); val made = all.map { SameFace.look(it.shapes, usual) }
            faces = all; synchronized(guard) { looks = made; scores = FloatArray(made.size); steady = SteadyPick() }
            order = all.indices.take(SHOWN)
            news = if (bad > 0) "$bad of them couldn't be opened" else null
            relax()
        }
    }

    fun relax() { synchronized(guard) { sum = FloatArray(52); n = 0; fresh = false }; openMouth = false; left = 3; set(Stage.RELAX); game.sound.play(Fx.TIN); game.sound.voiceOn = game.flags[Flag.VOICE]; game.sound.say("Relax your face. Mouth closed.") }

    /** From the camera. */
    fun face(x: FloatArray) {
        if (game.screen != Screen.SHAKAL) return
        synchronized(guard) {
            when (live) {
                Stage.RELAX -> { open = !mouthShut(x); if (!open || waited >= 6000) { for (i in x.indices) sum[i] += x[i]; n++ } }
                // Half old, half new, so one shaky frame doesn't shuffle the photos.
                Stage.LIVE -> { val l = SameFace.look(x, rest); for (i in l.indices) now[i] = if (fresh) now[i] * 0.5f + l[i] * 0.5f else l[i]; fresh = true }
                else -> Unit
            }
        }
    }

    /** Once per display frame. */
    fun tick() {
        val t = SystemClock.elapsedRealtime(); val dt = (t - last).coerceIn(0, 50); last = t
        if (!game.faceSeen(0)) return
        if (stage == Stage.RELAX) {
            if (game.sound.talking) return
            openMouth = open && waited < 6000
            if (openMouth) { waited += dt; return }
            spent += dt; left = ((RELAX_MS - spent + 999) / 1000).toInt().coerceAtLeast(1)
            if (spent < RELAX_MS) return
            val ok = synchronized(guard) { if (n < 8) false else { rest = FloatArray(52) { sum[it] / n }; fresh = false; true } }
            if (!ok) { spent = 0; return }
            set(Stage.LIVE); game.sound.play(Fx.DHA); game.buzz(40, 180); game.sound.say("Now make any face. The photo most like it comes to the front.")
        } else if (stage == Stage.LIVE) {
            val first = synchronized(guard) { if (!fresh) return; for (i in looks.indices) scores[i] = SameFace.alike(now, looks[i]); steady.push(t, scores) } ?: return
            alike = scores[first]
            if (order.firstOrNull() != first) {
                if (order.isNotEmpty()) game.sound.play(Fx.TAP, 0.45f)
                order = listOf(first) + scores.indices.filter { it != first }.sortedByDescending { scores[it] }.take(SHOWN - 1)
            }
        }
    }

    companion object { const val MOST = 120; const val PICK = 100; const val SHOWN = 4; private const val RELAX_MS = 3000L }
}
