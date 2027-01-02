package com.faceoff.game

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faceoff.Flag
import com.faceoff.core.Hunt
import com.faceoff.core.Pulled
import com.faceoff.core.Repertoire
import com.faceoff.core.SecretFace
import com.faceoff.core.mouthShut
import com.faceoff.voice.Fx
import java.util.Random
import kotlin.math.exp

/**
 * Kaunsa Muh? Which face? One face is the control and nobody is told which. Pull faces until yours lifts you to the
 * pot, then hold it to break the pot. It only picks faces everyone playing has already pulled in the warm-up.
 */
class Kaunsa(private val game: Game) {
    enum class Stage(val ms: Long) { START(0), RELAX(3000), PULL(9000), HUNT(0), FOUND(5200), OVER(0) }

    var stage by mutableStateOf(Stage.START); private set
    var left by mutableIntStateOf(0); private set
    var progress by mutableFloatStateOf(0f); private set
    var openMouths by mutableStateOf<List<Int>>(emptyList()); private set
    var away by mutableStateOf(false); private set
    var round by mutableIntStateOf(1); private set
    var secret by mutableStateOf<SecretFace?>(null); private set
    var hinted by mutableStateOf(false); private set
    /** Who broke the pot in this round. null: nobody did. */
    var finder by mutableStateOf<Int?>(null); private set
    val score = mutableStateListOf(0, 0)
    /** How long each round took the finder, in tenths of a second. */
    val times = mutableStateListOf<Int>()
    var stageAt by mutableStateOf(0L); private set
    /** How near each player is, smoothed for the screen. */
    val near = FloatArray(2)
    /** How much of the hold is done, 0 to 1. */
    fun held(lane: Int): Float = (hunt?.held?.getOrNull(lane) ?: 0L) / Hunt.HOLD_MS.toFloat()

    private val guard = Any()
    private var who = List(2) { Repertoire() }
    private val raw = FloatArray(2)
    private val open = BooleanArray(2)
    private val used = HashSet<Pulled>()
    private var random = Random()
    private var hunt: Hunt? = null
    @Volatile private var live = Stage.START
    private var spent = 0L; @Volatile private var waited = 0L; private var last = 0L; private var step = 0

    val lanes get() = game.people

    private fun set(s: Stage) { stage = s; live = s; spent = 0; waited = 0; progress = 0f; open.fill(false); openMouths = emptyList(); left = ((s.ms + 999) / 1000).toInt(); last = SystemClock.elapsedRealtime(); stageAt = last }

    fun clear() { hunt = null; secret = null; round = 1; score[0] = 0; score[1] = 0; times.clear(); used.clear(); near.fill(0f); raw.fill(0f); away = false; hinted = false; finder = null; set(Stage.START) }

    fun begin(m: Mode) {
        game.seat(m); clear(); random = Random()
        synchronized(guard) { who = List(2) { Repertoire() } }
        set(Stage.RELAX); game.sound.play(Fx.TIN); say("Relax your face. Mouth closed.")
    }

    /** The same people, whose faces it already knows. */
    fun again() { clear(); look() }

    private fun look() {
        secret = synchronized(guard) { SecretFace.pick(random, lanes.map { who[it] }, round, used) }.also { used += it.parts }
        hunt = Hunt(lanes.size); near.fill(0f); hinted = false; finder = null; step = 0
        game.diary.note(TAG, "round $round secret ${secret?.parts}")
        set(Stage.HUNT); game.sound.play(Fx.DHA)
        say(if (secret!!.parts.size == 2) "This time it is two faces at once." else if (round == 1) "One face lifts you to the pot. Find it, and hold it." else "A new secret face. Find it.")
    }

    private fun say(text: String) { game.sound.voiceOn = game.flags[Flag.VOICE]; game.sound.say(text) }

    /** From the camera. */
    fun face(lane: Int, x: FloatArray) {
        if (game.screen != Screen.KAUNSA) return
        synchronized(guard) {
            when (live) {
                Stage.RELAX -> { open[lane] = !mouthShut(x); if (!open[lane] || waited >= PATIENCE) who[lane].relax(x) }
                Stage.PULL -> who[lane].pull(x)
                Stage.HUNT -> raw[lane] = secret?.close(who[lane], x) ?: 0f
                else -> Unit
            }
        }
    }

    /** Once per display frame. */
    fun tick() {
        val s = stage; if (s == Stage.START || s == Stage.OVER) return
        val t = SystemClock.elapsedRealtime(); val dt = (t - last).coerceIn(0, 50); last = t
        if (s != Stage.FOUND) { away = lanes.any { !game.faceSeen(it) }; if (away) return }
        if (s == Stage.HUNT) return look(dt)
        openMouths = if (s == Stage.RELAX && waited < PATIENCE) lanes.filter { open[it] } else emptyList()
        if (openMouths.isNotEmpty()) { waited += dt; return }
        spent += dt; progress = (spent.toFloat() / s.ms).coerceIn(0f, 1f); left = ((s.ms - spent + 999) / 1000).toInt().coerceAtLeast(1)
        if (spent < s.ms) return
        when (s) {
            Stage.RELAX -> { set(Stage.PULL); game.sound.play(Fx.DHA); game.buzz(40, 180); say("Now pull every face you know. Big ones.") }
            Stage.PULL -> {
                val can = synchronized(guard) { lanes.map { l -> Pulled.entries.filter { who[l].can(it) } } }
                game.diary.note(TAG, "can pull $can"); look()
            }
            Stage.FOUND -> if (round >= ROUNDS || score.max() > ROUNDS / 2 && lanes.size > 1) finish() else { round++; look() }
            else -> Unit
        }
    }

    private fun look(dt: Long) {
        val h = hunt ?: return
        val k = 1f - exp(-dt / 90f)
        for (l in lanes) near[l] += (raw[l] - near[l]) * k
        // The tapping climbs with whoever is nearest. It is the only clue there is.
        val now = (lanes.maxOf { near[it] } * 8).toInt()
        if (now > step) game.sound.play(Fx.TAP, 0.5f, 0.75f + now * 0.11f)
        step = now
        when (val e = h.step(dt, near)) {
            null -> Unit
            Hunt.Event.Hint -> { hinted = true; game.sound.play(Fx.BELL, 0.5f); say(hint()) }
            is Hunt.Event.Found -> { finder = lanes[e.lane]; score[lanes[e.lane]]++; times += (h.spent / 100).toInt(); done(Fx.CRASH, "Found it! ${secret!!.say}.") }
            Hunt.Event.Nobody -> { finder = null; done(Fx.BELL, "Nobody found it. It was: ${secret!!.say}.") }
        }
    }

    private fun done(fx: Fx, words: String) {
        game.diary.note(TAG, "round $round: finder $finder after ${hunt?.spent} ms, hint $hinted")
        set(Stage.FOUND); game.sound.play(fx); if (finder != null) game.buzz(140, 255); say(words)
    }

    private fun finish() { set(Stage.OVER); game.sound.play(Fx.HORN); say(verdict()) }

    /** Only where on the face to look. */
    fun hint(): String { val p = secret?.parts ?: return ""; return if (p.size == 2) "One is above your nose, the other below" else if (p[0] == Pulled.NOSE) "Right in the middle of your face" else if (p[0].upper) "It is above your nose" else "It is below your nose" }

    fun verdict(): String = when {
        lanes.size == 1 -> if (times.isEmpty()) "No pots broken" else "${times.size} of $ROUNDS pots. Fastest: ${seconds(times.min())}"
        score[0] == score[1] -> "A draw, ${score[0]} all"
        else -> { val w = if (score[0] > score[1]) 0 else 1; "${Hasna.side(w)} player wins, ${score[w]} to ${score[1 - w]}" }
    }

    fun seconds(tenths: Int) = "${tenths / 10}.${tenths % 10} seconds"

    /** The presenter's corner. */
    fun skip(): Boolean = when (stage) { Stage.HUNT -> { finder = null; done(Fx.BELL, "It was: ${secret!!.say}."); true }; Stage.FOUND -> { finish(); true }; else -> false }

    companion object { const val ROUNDS = 3; private const val PATIENCE = 6000L; private const val TAG = "Kaunsa" }
}
