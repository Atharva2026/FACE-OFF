package com.faceoff.game

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faceoff.core.Detector
import com.faceoff.core.Refit
import com.faceoff.core.Sample
import com.faceoff.core.WordScan
import com.faceoff.core.mouthShut
import com.faceoff.voice.Fx
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/**
 * Speaking with one movement. Words light up in turn, the taught movement picks the lit one and the phone
 * says it. Tapping a word does the same. It uses the setting auto-tune found in the race.
 */
class Awaaz(private val game: Game) {
    private val scope = MainScope()
    private val scan = WordScan(WORDS.size, PACES[1])
    private var saidAt = 0L
    @Volatile private var detector: Detector? = null

    /** False until someone has taught this phone a movement. Words can still be tapped. */
    var taught by mutableStateOf(false); private set
    var lit by mutableIntStateOf(0); private set
    var said by mutableStateOf<Int?>(null); private set
    var pace by mutableIntStateOf(1); private set

    /** One relaxed moment and one try, when a movement from a card doesn't quite fit this phone's camera. */
    enum class Fit(val ms: Long) { REST(2500), MOVE(3500) }
    var fit by mutableStateOf<Fit?>(null); private set
    var fitNote by mutableStateOf<String?>(null); private set
    /** The instruction is still being said, so the clock waits. */
    var listening by mutableStateOf(false); private set
    private val guard = Any()
    private var refit: Refit? = null
    private var fitSpent = 0L; private var fitLast = 0L

    private fun now() = SystemClock.elapsedRealtime()

    fun open(taught: Boolean) {
        this.taught = taught; said = null; lit = 0; fit = null; fitNote = null; synchronized(guard) { refit = null }
        // Early-fire is left out: a wrong word costs more than a slow one.
        detector = Detector(game.players[0].settings.copy(leadMs = 0))
        game.sound.voiceOn = true                              // here the voice is the point
        scan.restart(now()); scan.pause(now())
    }

    /** From the camera. */
    fun face(t: Long, v: Float) {
        if (game.screen != Screen.TALK || !taught || fit != null) return
        if (detector?.push(Sample(t, v)) != null) scope.launch { if (game.screen == Screen.TALK && said == null && fit == null) scan.pick(t)?.let(::say) }
    }

    /** Every face signal, while it is being fitted. */
    fun shapes(x: FloatArray) {
        if (game.screen != Screen.TALK) return
        synchronized(guard) { when (fit) { Fit.REST -> if (mouthShut(x)) refit?.relax(x); Fit.MOVE -> if (!listening) refit?.move(x); null -> Unit } }
    }

    fun fit() {
        val model = game.players[0].model ?: return
        synchronized(guard) { refit = Refit(model) }
        said = null; fitNote = null; fitSpent = 0; fitLast = now(); fit = Fit.REST; scan.pause(now()); game.sound.play(Fx.TIN); game.sound.say("Relax your face. Mouth closed.")
    }

    private fun fitting(f: Fit) {
        val t = now(); val dt = (t - fitLast).coerceIn(0, 100); fitLast = t
        if (!game.faceSeen(0)) return
        listening = game.sound.talking; if (listening) return
        if (fitSpent == 0L && dt > 0 && f == Fit.MOVE) { game.sound.play(Fx.DHA); game.buzz(40, 180) }
        fitSpent += dt; if (fitSpent < f.ms) return
        fitSpent = 0
        if (f == Fit.REST) { fit = Fit.MOVE; listening = true; game.sound.say("When you hear the drum, do your movement and hold it."); return }
        val got = synchronized(guard) { refit?.finish().also { refit = null } }
        fit = null
        game.diary.note("Awaaz", "fitted to this camera: ${got != null}")
        if (got != null) { game.players[0].model = got; game.fitted(got); fitNote = "It fits this phone now"; game.sound.play(Fx.BELL) } else { fitNote = "It didn't see the movement. Nothing changed"; game.sound.play(Fx.TIN) }
        detector = Detector(game.players[0].settings.copy(leadMs = 0)).also { it.disarm() }
        scan.restart(t); lit = 0
    }

    fun say(word: Int) {
        if (fit != null) return
        said = word; lit = word; saidAt = now(); scan.pause(saidAt)
        game.sound.say(WORDS[word]); game.buzz(60, 200)
    }

    /** Once per display frame. */
    fun tick() {
        fit?.let { return fitting(it) }
        val t = now()
        if (said != null) { if (t - saidAt > SPEAK_MS) { said = null; scan.restart(t); lit = 0; game.sound.hush() } else return }
        if (!taught) return
        if (game.faceSeen(0)) scan.resume(t) else scan.pause(t)
        val i = scan.at(t)
        if (i != lit) { lit = i; game.sound.play(Fx.TAP, 0.35f) }
    }

    fun progress(): Float = scan.progress(now())
    fun pace(n: Int) { pace = n.coerceIn(PACES.indices); scan.speed(PACES[pace], now()) }

    companion object {
        val WORDS = listOf("Paani", "Help", "Yes", "No")
        val PACES = listOf(2600L, 1700L, 1100L)
        const val SPEAK_MS = 2000L
    }
}
