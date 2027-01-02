package com.faceoff.game

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faceoff.Flag
import com.faceoff.core.KiteBot
import com.faceoff.core.KiteFight
import com.faceoff.core.KiteFight.Event
import com.faceoff.core.OneEuro
import com.faceoff.core.Reach
import com.faceoff.core.Reading
import com.faceoff.core.mouthShut
import com.faceoff.voice.Fx

/** Patang: a kite fight. How far you move is how high your kite flies, so you have to hold it just right. */
class Patang(private val game: Game) {
    enum class Stage(val ms: Long) { START(0), RELAX(3000), STRETCH(4000), BRIEF(0), FIGHT(0), OVER(0) }

    var stage by mutableStateOf(Stage.START); private set
    var progress by mutableFloatStateOf(0f); private set
    var left by mutableIntStateOf(0); private set
    var openMouths by mutableStateOf<List<Int>>(emptyList()); private set
    /** Players whose warm-up showed hardly any movement. */
    var faint by mutableStateOf<Set<Int>>(emptySet()); private set
    var away by mutableStateOf(false); private set
    var fight by mutableStateOf<KiteFight?>(null); private set
    /** What the last crossing came to, in words. */
    var news by mutableStateOf(""); private set
    var overAt by mutableStateOf(0L); private set
    /** The instruction is still being said, so the clock waits. */
    var listening by mutableStateOf(false); private set
    val level = FloatArray(2)

    private val guard = Any()
    private var reach = List(2) { Reach() }
    private var smooth = List(2) { OneEuro() }
    private val open = BooleanArray(2)
    private var bot: KiteBot? = null
    @Volatile private var live = Stage.START
    private var spent = 0L; @Volatile private var waited = 0L; private var last = 0L; private var beat = 0; private var hold = 0L

    /** Lanes flown by a face. */
    private val faces get() = game.people.filter { game.players[it].kind == InputKind.FACE }

    private fun set(s: Stage) { stage = s; live = s; spent = 0; waited = 0; progress = 0f; listening = false; open.fill(false); openMouths = emptyList(); left = ((s.ms + 999) / 1000).toInt(); last = SystemClock.elapsedRealtime() }

    fun clear() { fight = null; faint = emptySet(); news = ""; away = false; level.fill(0f); set(Stage.START) }

    fun begin(m: Mode) {
        game.seat(m); clear()
        if (faces.isEmpty()) return brief()
        synchronized(guard) { reach = List(2) { Reach(game.players[it].asked.signals) }; smooth = List(2) { OneEuro() } }
        set(Stage.RELAX); game.sound.play(Fx.TIN); say("Relax your face. Mouth closed.")
    }

    /** The rules, for as long as anybody wants to read them. */
    private fun brief() {
        set(Stage.BRIEF); game.sound.play(Fx.TIN)
        say((if (faces.isEmpty()) "Slide your finger up to fly high, down to fly low." else "Move a little to fly low, a lot to fly high.") + " Stay just under the wire. Tap the button when you are ready.")
    }
    fun ready() { if (stage == Stage.BRIEF) fly() }

    /** The same players and the same warm-up. */
    fun again() = fly()

    private fun fly() {
        val seed = (SystemClock.elapsedRealtime() % 1_000_000).toInt()
        level.fill(0f); news = ""; beat = 0; hold = 0
        fight = KiteFight(seed); bot = if (game.mode == Mode.SOLO) KiteBot(seed) else null
        set(Stage.FIGHT); game.sound.play(Fx.DHA); say("Practise first.")
    }

    private fun say(text: String) { game.sound.voiceOn = game.flags[Flag.VOICE]; game.sound.say(text) }

    /** From the camera. */
    fun face(lane: Int, t: Long, x: FloatArray) {
        if (game.screen != Screen.PATANG) return
        synchronized(guard) {
            when (live) {
                Stage.RELAX -> { open[lane] = !mouthShut(x); if (!open[lane] || waited >= PATIENCE) reach[lane].relax(x) }
                Stage.STRETCH -> if (spent > 500) reach[lane].stretch(x)
                Stage.FIGHT -> level[lane] = smooth[lane].filter(t, reach[lane].value(x).toDouble()).toFloat()
                else -> Unit
            }
        }
    }

    /** A finger on that half of the screen, 0 at the bottom. */
    fun touch(lane: Int, v: Float) { if (game.players[lane].kind == InputKind.TOUCH) level[lane] = v }

    /** Once per display frame. */
    fun tick() {
        val s = stage; if (s == Stage.START || s == Stage.BRIEF || s == Stage.OVER) return
        val t = SystemClock.elapsedRealtime(); val dt = (t - last).coerceIn(0, 50); last = t
        away = faces.any { !game.faceSeen(it) }
        if (away) return
        if (s == Stage.FIGHT) return fly(dt)
        listening = game.sound.talking; if (listening) return
        openMouths = if (s == Stage.RELAX && waited < PATIENCE) faces.filter { open[it] } else emptyList()
        if (openMouths.isNotEmpty()) { waited += dt; return }
        if (spent == 0L && dt > 0 && s == Stage.STRETCH) { game.sound.play(Fx.DHA); game.buzz(40, 180) }
        spent += dt; progress = (spent.toFloat() / s.ms).coerceIn(0f, 1f); left = ((s.ms - spent + 999) / 1000).toInt().coerceAtLeast(1)
        if (spent < s.ms) return
        if (s == Stage.RELAX) {
            set(Stage.STRETCH)
            return say(faces.joinToString(" ") { l -> (if (faces.size == 1) "" else "${Hasna.side(l)} player: ") + game.players[l].asked.say + "." } + " When you hear the drum, go as far as you can and hold it.")
        }
        val bad = synchronized(guard) { faces.filter { !reach[it].finish() }.toSet() }
        game.diary.note(TAG, "warm-up ${faces.map { game.players[it].asked }}, faint $bad")
        if (bad.isEmpty()) brief() else { clear(); faint = bad; game.sound.play(Fx.TIN) }
    }

    private fun fly(dt: Long) {
        val f = fight ?: return
        // What happened stays up until it has been read.
        if (hold > 0 && f.phase == KiteFight.Phase.AFTER && f.spent >= f.length - 100) { hold -= dt; return }
        bot?.let { level[1] = it.level(f, dt) }
        val e = f.step(dt, level)
        if (f.phase == KiteFight.Phase.PECH) { val b = (f.spent / 1000).toInt(); if (b != beat) { beat = b; game.sound.play(Fx.TIN, 0.6f) } } else beat = 0
        if (e == null) return
        if (e is Event.Shock || e is Event.Cut || e == Event.Level) game.diary.note(TAG, "round ${f.round}: $e, wire %.2f, heights %.2f %.2f, score ${f.score.toList()}, camera %.0f fps".format(f.wire, f.height[0], f.height[1], game.tracker.stats.cameraFps))
        when (e) {
            Event.Cross -> { game.sound.play(Fx.DHA); game.buzz(30, 140) }
            is Event.Shock -> { news = if (e.lanes.size == 2) "Both kites hit the wire" else "${name(e.lanes[0])} touched the wire"; read(); game.sound.play(Fx.ZAP); game.buzz(160, 255); say(if (e.lanes.size == 2) "Both hit the wire!" else "$news!") }
            is Event.Cut -> { news = "${name(e.winner)} was higher. One point"; read(); game.sound.play(Fx.SNAP); game.buzz(90, 255); say("Bo kaata!") }
            Event.Level -> { news = "Same height. Nobody is cut"; read(); game.sound.play(Fx.BELL, 0.6f) }
            Event.Next -> { news = ""; game.sound.play(Fx.TIN, 0.5f) }
            Event.Over -> { overAt = SystemClock.elapsedRealtime(); set(Stage.OVER); game.sound.play(Fx.HORN); say(verdict()) }
        }
    }

    private fun read() { hold = (Reading.ms("Bo kaata! $news") - KiteFight.Phase.AFTER.ms).coerceAtLeast(0) }

    fun name(lane: Int) = if (game.players[lane].kind == InputKind.BOT) "The phone" else if (game.mode == Mode.SOLO) "Your kite" else "${Hasna.side(lane)} kite"

    fun verdict(): String { val f = fight ?: return ""; val w = f.leader ?: return "A draw, ${f.score[0]} all"; return "${name(w)} wins, ${f.score[w]} to ${f.score[1 - w]}" }

    /** The presenter's corner. */
    fun skip(): Boolean = when (stage) { Stage.RELAX, Stage.STRETCH, Stage.START -> { begin(Mode.TOUCH); true }; Stage.BRIEF -> { ready(); true }; else -> false }

    private companion object { const val PATIENCE = 6000L; const val TAG = "Patang" }
}
