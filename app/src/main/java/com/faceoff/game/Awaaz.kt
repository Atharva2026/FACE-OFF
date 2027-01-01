package com.faceoff.game

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faceoff.core.Detector
import com.faceoff.core.Sample
import com.faceoff.core.WordScan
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

    private fun now() = SystemClock.elapsedRealtime()

    fun open(taught: Boolean) {
        this.taught = taught; said = null; lit = 0
        // Early-fire is left out: a wrong word costs more than a slow one.
        detector = Detector(game.players[0].settings.copy(leadMs = 0))
        game.sound.voiceOn = true                              // here the voice is the point
        scan.restart(now()); scan.pause(now())
    }

    /** From the camera. */
    fun face(t: Long, v: Float) {
        if (game.screen != Screen.TALK || !taught) return
        if (detector?.push(Sample(t, v)) != null) scope.launch { if (game.screen == Screen.TALK && said == null) scan.pick(t)?.let(::say) }
    }

    fun say(word: Int) {
        said = word; lit = word; saidAt = now(); scan.pause(saidAt)
        game.sound.say(WORDS[word]); game.buzz(60, 200)
    }

    /** Once per display frame. */
    fun tick() {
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
