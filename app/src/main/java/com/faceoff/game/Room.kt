package com.faceoff.game

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faceoff.core.Detector
import com.faceoff.core.Ir
import com.faceoff.core.IrCode
import com.faceoff.core.Press
import com.faceoff.core.REMOTES
import com.faceoff.core.Remote
import com.faceoff.core.Sample
import com.faceoff.core.WordScan
import com.faceoff.extras.BtKeys
import com.faceoff.extras.IrSender
import com.faceoff.voice.Fx
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/**
 * Bina Taar, without a wire. The taught movement presses a remote's buttons by infrared, or a laptop's keys by
 * Bluetooth. Infrared has no answer, so the app says what it sent and never that it worked.
 */
class Room(private val game: Game, context: Context) {
    enum class Thing(val say: String) { FAN("Fan"), TV("TV"), LAPTOP("Laptop") }
    enum class Plate(val thing: Thing, val say: String, val press: Press? = null, val key: BtKeys.Key? = null) {
        FAN(Thing.FAN, "Fan", Press.POWER), FAN_SLOW(Thing.FAN, "Fan slow", Press.SLOW), FAN_FAST(Thing.FAN, "Fan fast", Press.FAST),
        TV(Thing.TV, "TV", Press.POWER), LOUDER(Thing.TV, "Louder", Press.LOUDER), SOFTER(Thing.TV, "Softer", Press.SOFTER), MUTE(Thing.TV, "Mute", Press.MUTE),
        NEXT(Thing.LAPTOP, "Next", key = BtKeys.Key.NEXT), BACK(Thing.LAPTOP, "Back", key = BtKeys.Key.BACK), PLAY(Thing.LAPTOP, "Play", key = BtKeys.Key.PLAY), ENTER(Thing.LAPTOP, "Enter", key = BtKeys.Key.ENTER),
    }

    private val scope = MainScope()
    private val prefs = context.getSharedPreferences("room", Context.MODE_PRIVATE)
    val ir = IrSender(context)
    val keys = BtKeys(context)

    var board by mutableStateOf(false); private set
    var taught by mutableStateOf(false); private set
    /** The brand that worked for each thing, or a code somebody typed. */
    var found by mutableStateOf(listOf(Thing.FAN, Thing.TV).associateWith { prefs.getString(it.name, null) }.filterValues { it != null }.mapValues { it.value!! }); private set
    /** Plates the person wants on the board. Fewer plates means a shorter wait for each. */
    var chosen by mutableStateOf(prefs.getStringSet("plates", null)?.mapNotNull { n -> Plate.entries.firstOrNull { it.name == n } }?.toSet() ?: setOf(Plate.FAN, Plate.TV, Plate.LOUDER, Plate.SOFTER, Plate.NEXT, Plate.BACK)); private set
    var shown by mutableStateOf<List<Plate>>(emptyList()); private set
    var lit by mutableIntStateOf(0); private set
    var said by mutableStateOf<Int?>(null); private set
    /** What to tell them about the last press. */
    var news by mutableStateOf("Sent"); private set
    var pace by mutableIntStateOf(1); private set

    private var scan = WordScan(1, Awaaz.PACES[1]); private var saidAt = 0L; private var flip = false
    @Volatile private var detector: Detector? = null
    private fun now() = SystemClock.elapsedRealtime()

    fun open(taught: Boolean) { this.taught = taught; board = false; testing = null; said = null; if (BtKeys.allowed(game.app)) keys.start() }
    fun close() { board = false; testing = null; keys.stop() }

    // ---- setting up ----

    /** Which thing is being tried, and how far down the list of remotes. */
    var testing by mutableStateOf<Thing?>(null); private set
    var at by mutableIntStateOf(0); private set
    /** The button has been sent at least once, so the question makes sense. */
    var asked by mutableStateOf(false); private set
    fun candidates(t: Thing): List<Remote> = REMOTES.filter { it.fan == (t == Thing.FAN) }
    fun test(t: Thing) { testing = t; at = 0; asked = false }
    fun tryNow() { val r = candidates(testing ?: return).getOrNull(at) ?: return; asked = true; send(r.code(Press.POWER, turn()) ?: return) { news = REFUSED } }
    fun worked() { val t = testing ?: return; remember(t, candidates(t)[at].brand); testing = null }
    fun next() { asked = false; at++ }
    fun stopTest() { testing = null }
    /** A code from a list on the internet, typed in. Only the power button. */
    fun typed(t: Thing, text: String): Boolean { val c = Ir.typed(text) ?: return false; remember(t, TYPED + c.toString(16)); testing = null; return true }
    fun forget(t: Thing) { found = found - t; prefs.edit().remove(t.name).apply() }
    private fun remember(t: Thing, what: String) { found = found + (t to what); prefs.edit().putString(t.name, what).apply(); game.sound.play(Fx.BELL) }
    fun brand(t: Thing): String? = found[t]?.let { if (it.startsWith(TYPED)) "Your own code" else it }

    private fun turn(): Boolean { flip = !flip; return flip }
    private fun code(t: Thing, p: Press): IrCode? { val f = found[t] ?: return null; return if (f.startsWith(TYPED)) (if (p == Press.POWER) Ir.nec(f.removePrefix(TYPED).toLong(16)) else null) else REMOTES.firstOrNull { it.brand == f }?.code(p, turn()) }

    /** Plates that could work right now, whether or not they are wanted. */
    fun able(): List<Plate> = Plate.entries.filter { if (it.key != null) keys.state == BtKeys.State.CONNECTED else ir.there && code(it.thing, it.press!!) != null }
    fun choose(p: Plate) { chosen = if (p in chosen) chosen - p else chosen + p; prefs.edit().putStringSet("plates", chosen.map { it.name }.toSet()).apply() }
    fun ready(): List<Plate> = able().filter { it in chosen }.take(MOST)

    // ---- the board ----

    fun begin() {
        shown = ready(); if (shown.isEmpty()) return
        detector = Detector(game.players[0].settings.copy(leadMs = 0)).also { it.disarm() }
        scan = WordScan(shown.size, Awaaz.PACES[pace]).also { it.restart(now()); it.pause(now()) }
        lit = 0; said = null; board = true; game.sound.voiceOn = true
    }
    fun setUp() { board = false; game.tracker.stop() }

    /** From the camera. */
    fun face(t: Long, v: Float) {
        if (game.screen != Screen.ROOM || !board || !taught) return
        if (detector?.push(Sample(t, v)) != null) scope.launch { if (game.screen == Screen.ROOM && board && said == null) scan.pick(t)?.let(::press) }
    }

    fun press(i: Int) {
        val p = shown.getOrNull(i) ?: return
        if (said != null) return                                                 // one press at a time
        said = i; lit = i; saidAt = now(); scan.pause(saidAt); news = "Sent"
        if (p.key != null) { if (!keys.press(p.key)) news = "Not connected" }
        else { val c = code(p.thing, p.press!!); if (c == null) news = REFUSED else send(c) { news = REFUSED } }
        game.diary.note("Room", "${p.name}: $news"); game.buzz(60, 200); game.sound.play(Fx.BELL, 0.5f)
        if (news == "Sent") game.sound.say(p.say)
    }

    private fun send(c: IrCode, failed: () -> Unit) = ir.send(c) { scope.launch { failed() } }

    /** Once per display frame while the board is up. */
    fun tick() {
        if (!board) return
        val t = now()
        if (said != null) { if (t - saidAt > SHOW_MS) { said = null; scan.restart(t); lit = 0 } else return }
        if (!taught) return
        if (game.faceSeen(0)) scan.resume(t) else scan.pause(t)
        val i = scan.at(t); if (i != lit) { lit = i; game.sound.play(Fx.TAP, 0.35f) }
    }
    fun progress(): Float = scan.progress(now())
    fun pace(n: Int) { pace = n.coerceIn(Awaaz.PACES.indices); scan.speed(Awaaz.PACES[pace], now()) }

    companion object { const val MOST = 6; private const val SHOW_MS = 1800L; private const val TYPED = "#"; private const val REFUSED = "Not sent" }
}
