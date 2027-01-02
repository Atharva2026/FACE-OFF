package com.faceoff.game

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faceoff.core.Detector
import com.faceoff.core.Phrases
import com.faceoff.core.Refit
import com.faceoff.core.Sample
import com.faceoff.core.Speller
import com.faceoff.core.WordScan
import com.faceoff.core.mouthShut
import com.faceoff.voice.Fx
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/**
 * Speaking with one movement. Words light up in turn, the taught movement picks the lit one and the phone
 * says it. Tapping a word does the same. It uses the setting auto-tune found in the race. The words are the player's
 * own, and the plate after the last one opens a board of letters, which one movement works as well.
 */
class Awaaz(private val game: Game, context: Context) {
    enum class Page { WORDS, LETTERS, EDIT }
    private val prefs = context.getSharedPreferences("awaaz", Context.MODE_PRIVATE)
    var page by mutableStateOf(Page.WORDS); private set
    var words by mutableStateOf(Phrases.load(prefs.getString("words", null))); private set

    private val scope = MainScope()
    private var scan = WordScan(words.size + 1, PACES[1])
    private val speller = Speller { words }
    /** What the letters board shows. */
    var typed by mutableStateOf(""); private set
    var rows by mutableStateOf(speller.rows); private set
    var row by mutableStateOf<Int?>(null); private set
    /** One line about what just happened on the letters or the editing page. */
    var note by mutableStateOf<String?>(null); private set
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
        page = Page.WORDS; speller.clear(); show(); note = null
        this.taught = taught; said = null; fit = null; fitNote = null; synchronized(guard) { refit = null }
        // Early-fire is left out: a wrong word costs more than a slow one.
        detector = Detector(game.players[0].settings.copy(leadMs = 0))
        game.sound.voiceOn = true                              // here the voice is the point
        light(); scan.pause(now())
    }

    /** New lights for whatever takes turns now. The first one waits a moment, so a changed board can be read. */
    private fun light() {
        scan = WordScan(if (page == Page.LETTERS) speller.count else words.size + 1, PACES[pace]).also { it.restart(now() + if (page == Page.LETTERS) LOOK_MS else 0) }; lit = 0
    }
    private fun show() { typed = speller.text; rows = speller.rows; row = speller.row }

    fun letters() { if (fit != null) return; said = null; speller.clear(); show(); note = null; page = Page.LETTERS; light(); game.sound.play(Fx.BELL, 0.6f) }
    fun edit() { if (fit != null) return; said = null; note = null; page = Page.EDIT; game.sound.hush() }
    fun board() { said = null; note = null; page = Page.WORDS; light() }

    private fun keep(l: List<String>) { words = l; prefs.edit().putString("words", Phrases.save(l)).apply() }
    /** True when it is on the board now. */
    fun add(text: String): Boolean {
        val next = Phrases.add(words, text)
        if (next === words) { note = if (words.size >= Phrases.MOST) "Eight phrases is the most. Remove one first" else if (Phrases.tidy(text).isEmpty()) "Write something first" else "That phrase is already there"; game.sound.play(Fx.TIN, 0.6f); return false }
        keep(next); hear(next.last()); return true
    }
    fun change(i: Int, text: String): Boolean {
        val next = Phrases.change(words, i, text)
        if (next === words) { note = if (Phrases.tidy(text).isEmpty()) "Write something first" else "That phrase is already there"; game.sound.play(Fx.TIN, 0.6f); return false }
        keep(next); hear(next[i]); return true
    }
    fun remove(i: Int) { val next = Phrases.remove(words, i); if (next === words) note = "One phrase has to stay" else { keep(next); note = null } }
    /** So whoever wrote it knows how the phone will say it. */
    private fun hear(text: String) { note = if (game.sound.canSay(text)) "Saved. That is how it sounds" else NO_VOICE; game.sound.say(text, hold = false) }

    /** From the camera. */
    fun face(t: Long, v: Float) {
        if (game.screen != Screen.TALK || !taught || fit != null) return
        if (detector?.push(Sample(t, v)) != null) scope.launch { if (game.screen == Screen.TALK && said == null && fit == null && page != Page.EDIT) scan.pick(t)?.let(::pick) }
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
        light()
    }

    private fun pick(i: Int) {
        if (page == Page.WORDS) { if (i < words.size) say(i) else letters(); return }
        val k = speller.row?.let { rows[it].getOrNull(i) }
        if (k == null) { speller.pick(i); show(); game.sound.play(Fx.DHA, 0.5f); light() } else press(k)
    }

    fun say(word: Int) {
        if (fit != null) return
        lit = word; speak(word, words[word])
    }
    private fun speak(at: Int, text: String) { said = at; saidAt = now(); scan.pause(saidAt); note = if (game.sound.canSay(text)) null else NO_VOICE; game.sound.say(text); game.buzz(60, 200) }

    /** One key of the letters board, picked by a movement or a finger. */
    fun press(k: Speller.Key) {
        if (said != null || page != Page.LETTERS) return
        val out = speller.tap(k); show(); note = null; game.buzz(30, 120)
        when (out) {
            Speller.Out.LEAVE -> return board()
            Speller.Out.KEEP -> if (Speller.sentence(typed).length > Phrases.LONGEST) { note = "Too long for a plate. ${Phrases.LONGEST} letters is the most"; game.sound.play(Fx.TIN, 0.6f) }
                else if (add(Speller.sentence(typed))) note = "It is on your board now"
            Speller.Out.SAY -> { light(); return speak(WHOLE, Speller.sentence(typed)) }
            // Each letter is read out, for anybody who can't watch the screen.
            null -> when (k) { is Speller.Key.Letter -> game.sound.say(if (k.c == '?') "question mark" else k.c.uppercase(), hold = false); is Speller.Key.Word -> game.sound.say(k.word, hold = false); else -> game.sound.play(Fx.TAP, 0.8f) }
        }
        light()
    }

    /** Once per display frame. */
    fun tick() {
        fit?.let { return fitting(it) }
        val t = now()
        // A long phrase is heard to its end before the lights go on.
        if (said != null) { if (t - saidAt > SPEAK_MS && !game.sound.talking) { said = null; light(); game.sound.hush() } else return }
        if (!taught || page == Page.EDIT) return
        if (game.faceSeen(0)) scan.resume(t) else scan.pause(t)
        // The wrong row, or nobody wants anything in it: after two turns round, back to the rows.
        if (page == Page.LETTERS && speller.row != null && scan.rounds(t) >= 2) { speller.up(); show(); light(); return }
        val i = scan.at(t)
        if (i != lit) { lit = i; game.sound.play(Fx.TAP, 0.35f) }
    }

    fun progress(): Float = scan.progress(now())
    fun pace(n: Int) { pace = n.coerceIn(PACES.indices); scan.speed(PACES[pace], now()) }

    companion object {
        /** [said] while the spelled sentence is being spoken. */
        const val WHOLE = -1
        private const val LOOK_MS = 700L
        private const val NO_VOICE = "This phone has no Hindi voice, so it may stay silent"
        val PACES = listOf(2600L, 1700L, 1100L)
        const val SPEAK_MS = 2000L
    }
}
