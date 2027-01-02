package com.faceoff.game

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faceoff.Flag
import com.faceoff.core.FaceLock
import com.faceoff.core.FaceTake
import com.faceoff.core.mouthShut
import com.faceoff.input.SIGNAL_NAMES
import com.faceoff.input.SeatFace
import com.faceoff.voice.Fx

/**
 * The face lock game. One person invents a face, pulls it twice, and it becomes a lock. The other person sees only
 * the painted mask doing it and has three tries to copy it. Everything is forgotten when the screen closes.
 */
class Taala(private val game: Game) {
    enum class Stage(val ms: Long, val say: String, val hint: String) {
        START(0, "Invent a secret face", "One person here. Your friend looks away"),
        RELAX(3000, "Relax your face", "Mouth closed. Secret face in %d"),
        SECRET(4000, "Pull your secret face!", "Hold it until the bar is full"),
        REST(3000, "Relax your face", "Same secret face again in %d"),
        AGAIN(4000, "Same face again!", "Hold it until the bar is full"),
        UNSURE(0, "It didn't lock", ""),
        LOCKED(0, "Locked!", "Hand the phone to your friend"),
        GUEST(4000, "Friend, relax your face", "Mouth closed. The pink mask comes in %d"),
        TRY(8000, "Copy the pink mask!", "Hold it until the lock fills"),
        MISSED(0, "Not that one", ""),
        OPEN(0, "Khul gaya!", "The lock is open"),
        SHUT(0, "Still locked", "The secret stays safe");
        /** A face is asked for. It starts on the drum, once the words are over. */
        val pull get() = this == SECRET || this == AGAIN || this == TRY
    }

    /** What the phone says at the start of a stage. */
    fun spoken(s: Stage): String? = when (s) {
        Stage.RELAX -> "Relax your face. Mouth closed."
        Stage.SECRET -> "When you hear the drum, pull your secret face and hold it."
        Stage.REST -> "Good. Relax your face again."
        Stage.AGAIN -> "When you hear the drum, pull the same face again and hold it."
        Stage.LOCKED -> "Locked! Give the phone to your friend."
        Stage.GUEST -> "Friend, relax your face first. Mouth closed."
        Stage.TRY -> "Look at the pink mask. When you hear the drum, copy it and hold it."
        else -> null
    }

    var stage by mutableStateOf(Stage.START); private set
    var progress by mutableFloatStateOf(0f); private set
    /** Whole seconds left in this stage. */
    var left by mutableIntStateOf(0); private set
    /** The lock waits for a closed mouth before it learns a resting face. */
    var openMouth by mutableStateOf(false); private set
    /** The instruction is still being said, so the clock waits. */
    var listening by mutableStateOf(false); private set
    var note by mutableStateOf(""); private set
    /** Tries the guest has used. */
    var used by mutableIntStateOf(0); private set
    /** The best match in this try, straight from the lock. */
    var best by mutableFloatStateOf(0f); private set
    var openedAt by mutableStateOf(0L); private set
    @Volatile var live = 0f; private set

    private class Shot(val t: Long, val face: SeatFace)
    private val guard = Any()
    private var take = FaceTake()
    private var lock: FaceLock? = null
    private var shots = ArrayList<Shot>()
    @Volatile private var now = Stage.START
    private var hitAt = 0L
    private var spent = 0L
    @Volatile private var waited = 0L
    @Volatile private var open = false
    private var last = 0L

    private fun set(s: Stage) { stage = s; now = s; spent = 0; waited = 0; open = false; openMouth = false; left = ((s.ms + 999) / 1000).toInt(); hitAt = 0; progress = 0f; listening = false; last = SystemClock.elapsedRealtime(); spoken(s)?.let { game.sound.voiceOn = game.flags[Flag.VOICE]; game.sound.say(it) } }

    fun clear() {
        synchronized(guard) { take = FaceTake(); lock = null; shots = ArrayList() }
        used = 0; best = 0f; live = 0f; note = ""; set(Stage.START)
    }

    fun make() { clear(); set(Stage.RELAX) }
    /** A different friend, the same secret. */
    fun nextGuest() { synchronized(guard) { take = FaceTake() }; used = 0; best = 0f; live = 0f; set(Stage.GUEST) }
    fun retry() { synchronized(guard) { take = take.again() }; best = 0f; live = 0f; set(Stage.TRY) }

    /** From the camera. */
    fun face(t: Long, f: SeatFace) {
        if (game.screen != Screen.LOCK) return
        synchronized(guard) {
            when (now) {
                Stage.RELAX, Stage.GUEST -> { open = !mouthShut(f.shapes); if (!open || waited >= PATIENCE) take.relax(f.shapes) }
                Stage.SECRET -> { take.push(t, f.shapes); shots += Shot(t, f) }
                Stage.AGAIN -> take.push(t, f.shapes)
                Stage.TRY -> { take.push(t, f.shapes); live = take.latest()?.let { lock?.match(it) } ?: 0f }
                else -> Unit
            }
        }
    }

    /** Once per display frame. The clock waits while nobody is in front of the camera. */
    fun tick() {
        val s = stage; if (s.ms == 0L) return
        val t = SystemClock.elapsedRealtime(); val dt = (t - last).coerceIn(0, 100); last = t
        if (!game.faceSeen(0)) return
        listening = game.sound.talking; if (listening) return
        openMouth = open && (s == Stage.RELAX || s == Stage.GUEST) && waited < PATIENCE
        if (openMouth) { waited += dt; return }
        if (spent == 0L && dt > 0 && s.pull) { game.sound.play(Fx.DHA); game.buzz(40, 180) }
        spent += dt; left = ((s.ms - spent + 999) / 1000).toInt().coerceAtLeast(1); progress = (spent.toFloat() / s.ms).coerceIn(0f, 1f)
        if (s == Stage.TRY) { best = maxOf(best, live); 
            // It is open from here. A moment longer shows how good the copy really gets.
            if (best >= FaceLock.OPENS) { if (hitAt == 0L) hitAt = t; if (t - hitAt > 600) return open() else return }
        }
        if (spent < s.ms) return
        when (s) {
            Stage.RELAX -> go(Stage.SECRET)
            Stage.SECRET -> {
                val got = synchronized(guard) { FaceLock.of(take).also { l -> lock = l; l?.startOf(take)?.let { from -> shots.removeAll { it.t < from } }; take = take.again() } }
                game.diary.note(TAG, "secret ${got?.parts?.take(4)?.map { SIGNAL_NAMES[it] }}")
                if (got == null) unsure("That was too small to see. Use more of your face.") else go(Stage.REST)
            }
            Stage.REST -> go(Stage.AGAIN)
            Stage.AGAIN -> {
                val m = synchronized(guard) { lock!!.match(take) }
                game.diary.note(TAG, "own repeat %.2f".format(m))
                if (m >= FaceLock.OPENS) { set(Stage.LOCKED); game.sound.play(Fx.CRASH, 0.5f); game.buzz(90, 255) }
                else unsure("Your two faces matched ${percent(m)}%, and the lock needs ${percent(FaceLock.OPENS)}%. Try a face you can repeat.")
            }
            Stage.GUEST -> go(Stage.TRY)
            Stage.TRY -> miss()
            else -> Unit
        }
    }

    private fun go(s: Stage) { set(s); if (!s.pull) game.sound.play(Fx.TIN) }
    private fun unsure(why: String) { note = why; set(Stage.UNSURE); game.sound.play(Fx.TIN) }

    private fun open() {
        game.diary.note(TAG, "opened on try ${used + 1}, match %.2f".format(best))
        used++; openedAt = SystemClock.elapsedRealtime(); set(Stage.OPEN); game.sound.play(Fx.HORN); game.buzz(200, 255)
    }

    private fun miss() {
        val h = synchronized(guard) { lock!!.hint(take) }
        game.diary.note(TAG, "try ${used + 1} missed, match %.2f, hint ${h?.let { SIGNAL_NAMES[it.signal] + if (it.more) " more" else " less" }}".format(best))
        used++
        note = h?.let { "${if (it.more) "More" else "Less"} of this: ${SIGNAL_NAMES[it.signal].lowercase()}" } ?: ""
        set(if (used >= TRIES) Stage.SHUT else Stage.MISSED); game.sound.play(Fx.CRASH, 0.4f); game.buzz(120, 200)
    }

    /** The secret as the mask pulls it, over and over. */
    fun replay(t: Long): SeatFace? = synchronized(guard) {
        if (shots.isEmpty()) return null
        val from = shots.first().t; val at = from + Math.floorMod(t, (shots.last().t - from + 300).coerceAtLeast(1))
        shots.lastOrNull { it.t <= at }?.face
    }

    /** What the secret is made of, once it can be told. */
    fun parts(): List<String> = synchronized(guard) { lock?.parts?.take(3)?.map { SIGNAL_NAMES[it] } }.orEmpty()

    /** The presenter's corner: move on without a face. False when there is nothing left to skip. */
    fun skip(): Boolean = when (stage) { Stage.LOCKED -> { nextGuest(); true }; Stage.TRY, Stage.MISSED -> { openedAt = SystemClock.elapsedRealtime(); set(Stage.SHUT); true }; else -> false }

    companion object { const val TRIES = 3; private const val PATIENCE = 6000L; private const val TAG = "Taala"; fun percent(m: Float) = (m * 100).toInt() }
}
