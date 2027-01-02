package com.faceoff.game

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faceoff.Flag
import com.faceoff.core.BadParcel
import com.faceoff.core.Flight
import com.faceoff.core.FlightRecorder
import com.faceoff.core.KiteFight
import com.faceoff.core.KiteFight.Event
import com.faceoff.core.KiteFight.Phase
import com.faceoff.core.MoveCard
import com.faceoff.core.OneEuro
import com.faceoff.core.Parcel
import com.faceoff.core.Reach
import com.faceoff.core.Reading
import com.faceoff.core.mouthShut
import com.faceoff.voice.Fx

/**
 * Kati Patang, a cut kite that somebody else picks up. Fly five crossings alone, send the flight as a link or a code,
 * and a friend fights exactly that kite, in this app or in a browser.
 */
class Kati(private val game: Game, context: Context) {
    enum class Stage(val ms: Long) { DESK(0), RELAX(3000), STRETCH(4000), BRIEF(0), FLY(0), SEND(0), OVER(0) }
    private val prefs = context.getSharedPreferences("kati", Context.MODE_PRIVATE)

    var stage by mutableStateOf(Stage.DESK); private set
    var scanning by mutableStateOf(false); private set
    var trouble by mutableStateOf<String?>(null); private set
    /** The friend's kite. null: nobody to fight, so flying records a kite to send. */
    var rival by mutableStateOf<Flight?>(null); private set
    /** Recording now, rather than fighting. */
    var alone by mutableStateOf(true); private set
    var fight by mutableStateOf<KiteFight?>(null); private set
    /** The kite that is ready to go. */
    var packed by mutableStateOf<Flight?>(null); private set
    var me by mutableStateOf(prefs.getString("name", "").orEmpty()); private set
    /** Each crossing flown alone: true when the wire was missed. */
    val marks = mutableStateListOf<Boolean>()
    var byTouch by mutableStateOf(false); private set
    var faint by mutableStateOf(false); private set
    var away by mutableStateOf(false); private set
    var openMouth by mutableStateOf(false); private set
    var progress by mutableFloatStateOf(0f); private set
    var left by mutableIntStateOf(0); private set
    var news by mutableStateOf(""); private set
    var overAt by mutableStateOf(0L); private set
    /** The instruction is still being said, so the clock waits. */
    var listening by mutableStateOf(false); private set
    val level = FloatArray(2)

    private val guard = Any()
    private var reach = Reach(); private var smooth = OneEuro(); private var ready = false
    private var recorder: FlightRecorder? = null
    @Volatile private var live = Stage.DESK; @Volatile private var open = false
    private var spent = 0L; @Volatile private var waited = 0L; private var last = 0L; private var beat = 0; private var hold = 0L
    /** Which rules this person has already read: flying alone, fighting. */
    private val told = HashSet<Boolean>()

    /** Who flew the friend's kite last. */
    val friend: String get() = rival?.names?.lastOrNull() ?: "Your friend"

    private fun set(s: Stage) { stage = s; live = s; spent = 0; waited = 0; progress = 0f; listening = false; open = false; openMouth = false; left = ((s.ms + 999) / 1000).toInt(); last = SystemClock.elapsedRealtime() }

    fun clear() { rival = null; packed = null; recorder = null; ready = false; told.clear(); scanning = false; trouble = null; desk() }
    /** Back to the table, with the friend's kite still on it. */
    fun desk() { fight = null; faint = false; away = false; news = ""; level.fill(0f); set(Stage.DESK) }
    fun scan(on: Boolean) { scanning = on; trouble = null }

    /** A friend's kite arrived. */
    fun meet(f: Flight) { clear(); rival = f; game.sound.play(Fx.BELL); game.diary.note(TAG, "met a kite with ${f.names.size} names") }

    fun read(text: String?): Boolean {
        if (text == null) { trouble = "No code in that picture"; return false }
        return try { meet(Flight.read(text)); true } catch (e: BadParcel) {
            trouble = if (e.why == BadParcel.Why.OTHER_KIND) "That is an Ishara Card. Scan it from Ishara Card" else Card.words(e); false
        }
    }

    /** [record]: fly alone to send it. Otherwise fight the friend's kite. */
    fun begin(touch: Boolean, record: Boolean) {
        game.seat(if (touch) Mode.TOUCH else Mode.SOLO); byTouch = touch; alone = record || rival == null
        fight = null; faint = false; level.fill(0f)
        if (touch) { ready = false; return brief() }
        if (ready) return brief()                                            // same person, same warm-up
        synchronized(guard) { reach = Reach(game.players[0].asked.signals); smooth = OneEuro() }
        set(Stage.RELAX); game.sound.play(Fx.TIN); say("Relax your face. Mouth closed.")
    }

    /** Somebody else's face, or another movement. */
    fun newFace() { ready = false; told.clear(); desk() }

    /** The rules, for as long as anybody wants to read them. Once for each kind of flight. */
    private fun brief() {
        if (!told.add(alone)) return fly()
        set(Stage.BRIEF); game.sound.play(Fx.TIN)
        say((if (byTouch) "Slide your finger up to fly high, down to fly low." else "Move a little to fly low, a lot to fly high.") + " Stay just under the wire. Tap the button when you are ready.")
    }
    fun ready() { if (stage == Stage.BRIEF) fly() }

    private fun fly() {
        level.fill(0f); news = ""; beat = 0; hold = 0; marks.clear(); packed = null
        if (alone) { val r = FlightRecorder((SystemClock.elapsedRealtime() % 1_000_000).toInt()); recorder = r; fight = r.fight }
        else { recorder = null; fight = rival!!.fight() }
        set(Stage.FLY); game.sound.play(Fx.DHA); say("Practise first.")
    }

    private fun say(text: String) { game.sound.voiceOn = game.flags[Flag.VOICE]; game.sound.say(text) }

    /** From the camera. */
    fun face(t: Long, x: FloatArray) {
        if (game.screen != Screen.KATI) return
        synchronized(guard) {
            when (live) {
                Stage.RELAX -> { open = !mouthShut(x); if (!open || waited >= PATIENCE) reach.relax(x) }
                Stage.STRETCH -> if (spent > 500) reach.stretch(x)
                Stage.FLY -> if (!byTouch) level[0] = smooth.filter(t, reach.value(x).toDouble()).toFloat()
                else -> Unit
            }
        }
    }
    fun touch(v: Float) { if (byTouch) level[0] = v }

    /** Once per display frame. */
    fun tick() {
        val s = stage; if (s == Stage.DESK || s == Stage.BRIEF || s == Stage.SEND || s == Stage.OVER) return
        val t = SystemClock.elapsedRealtime(); val dt = (t - last).coerceIn(0, 50); last = t
        away = !byTouch && !game.faceSeen(0); if (away) return
        if (s == Stage.FLY) return fly(dt)
        listening = game.sound.talking; if (listening) return
        openMouth = s == Stage.RELAX && waited < PATIENCE && open
        if (openMouth) { waited += dt; return }
        if (spent == 0L && dt > 0 && s == Stage.STRETCH) { game.sound.play(Fx.DHA); game.buzz(40, 180) }
        spent += dt; progress = (spent.toFloat() / s.ms).coerceIn(0f, 1f); left = ((s.ms - spent + 999) / 1000).toInt().coerceAtLeast(1)
        if (spent < s.ms) return
        if (s == Stage.RELAX) { set(Stage.STRETCH); return say("${game.players[0].asked.say}. When you hear the drum, go as far as you can and hold it.") }
        ready = synchronized(guard) { reach.finish() }
        if (ready) brief() else { desk(); faint = true; game.sound.play(Fx.TIN) }
    }

    private fun fly(dt: Long) {
        val f = fight ?: return
        // What happened stays up until it has been read.
        if (hold > 0 && f.phase == Phase.AFTER && f.spent >= f.length - 100) { hold -= dt; return }
        val e = recorder?.step(dt, level[0]) ?: if (recorder == null) f.step(dt, level) else null
        if (f.phase == Phase.PECH) { val b = (f.spent / 1000).toInt(); if (b != beat) { beat = b; game.sound.play(Fx.TIN, 0.6f) } } else beat = 0
        when (e) {
            null -> Unit
            Event.Cross -> { game.sound.play(Fx.DHA); game.buzz(30, 140) }
            is Event.Shock -> { marks += false; game.sound.play(Fx.ZAP); game.buzz(160, 255)
                news = if (alone) "You touched the wire" else if (e.lanes.size == 2) "Both kites hit the wire" else if (e.lanes[0] == 0) "You touched the wire" else "$friend touched the wire"; read(); say("$news!") }
            is Event.Cut -> { marks += true; game.sound.play(if (alone) Fx.BELL else Fx.SNAP); if (!alone) game.buzz(90, 255)
                news = if (alone) "Safe, just under the wire" else if (e.winner == 0) "You were higher" else "$friend was higher"; read(); if (!alone) say("Bo kaata!") }
            Event.Level -> { marks += true; game.sound.play(Fx.BELL, 0.6f); news = if (alone) "Safe, but very low. Easy to beat" else "Same height. Nobody is cut"; read() }
            Event.Next -> { news = ""; game.sound.play(Fx.TIN, 0.5f) }
            Event.Over -> {
                overAt = SystemClock.elapsedRealtime(); game.sound.play(Fx.HORN)
                if (alone) { pack(); set(Stage.SEND); say("Your kite is ready to send.") } else { set(Stage.OVER); say(verdict()) }
                game.diary.note(TAG, if (alone) "packed, ${recorder?.safe} of ${Flight.ROUNDS} safe, ${packed?.link()?.length} characters" else "fought ${f.score.toList()}")
            }
        }
    }

    private fun read() { hold = (Reading.ms("Bo kaata! $news") - Phase.AFTER.ms).coerceAtLeast(0) }
    private fun pack() { packed = recorder?.finish(rival?.names.orEmpty() + me) }
    fun me(name: String) { me = Parcel.tidy(name, Flight.NAME); prefs.edit().putString("name", me).apply(); pack() }
    val safe: Int get() = recorder?.safe ?: 0

    fun verdict(): String { val f = fight ?: return ""; return when (f.leader) { null -> "A draw, ${f.score[0]} all"; 0 -> "You cut $friend, ${f.score[0]} to ${f.score[1]}"; else -> "$friend cut you, ${f.score[1]} to ${f.score[0]}" } }

    /** The presenter's corner. */
    fun skip(): Boolean = when (stage) { Stage.DESK, Stage.RELAX, Stage.STRETCH -> { begin(true, rival == null); true }; Stage.BRIEF -> { ready(); true }; else -> false }

    private companion object { const val PATIENCE = 6000L; const val TAG = "Kati" }
}
