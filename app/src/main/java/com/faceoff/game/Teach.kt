package com.faceoff.game

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faceoff.Flag
import com.faceoff.core.Taught
import com.faceoff.core.TeachRecorder
import com.faceoff.core.mouthShut
import com.faceoff.input.Move
import com.faceoff.input.movementName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The lesson: relax, hear what to do, three goes at it with a rest in between, then talk so that talking is ignored. */
class Teach(private val game: Game) {
    enum class Step(val ms: Long, val say: String) {
        WAIT(0, "Get in the frame"),
        RELAX(3000, "Relax"), READY(3500, "Get ready"),
        GO1(2200, "Now!"), REST1(2800, "Relax"),
        GO2(2200, "Again!"), REST2(2800, "Relax"),
        GO3(2200, "Last time!"), REST3(1500, "Relax"),
        TALK(4000, "Now say your name"),
        DONE(0, "Learned");
        val isGo get() = name.startsWith("GO")
        val isRest get() = name.startsWith("REST")
        val attempt get() = if (isGo || isRest) name.last() - '1' else -1
    }

    var step by mutableStateOf(Step.WAIT); private set
    var progress by mutableStateOf(0f); private set
    /** Lanes being taught now. A retry teaches just one. */
    var lanes by mutableStateOf<List<Int>>(emptyList()); private set
    var failed by mutableStateOf<Set<Int>>(emptySet()); private set

    private var recorders = emptyMap<Int, TeachRecorder>()
    private val lock = Any()
    @Volatile private var spent = 0L
    @Volatile private var waited = 0L
    /** The mouth is open during "Relax", so the lesson waits for it, up to [PATIENCE]. */
    var openMouths by mutableStateOf<List<Int>>(emptyList()); private set
    /** Whole seconds left in this step, counting the one under way. */
    var left by mutableStateOf(0); private set
    /** The instruction is still being said, so the clock waits. */
    var listening by mutableStateOf(false); private set
    private val open = BooleanArray(2)
    private var lastTick = 0L
    @Volatile private var live = Step.WAIT

    fun reset() { set(Step.WAIT); lanes = emptyList(); failed = emptySet(); synchronized(lock) { recorders = emptyMap() } }

    private fun set(s: Step) { step = s; live = s; spent = 0; waited = 0; openMouths = emptyList(); open.fill(false); left = ((s.ms + 999) / 1000).toInt(); progress = 0f; lastTick = SystemClock.elapsedRealtime(); listening = false; spoken(s)?.let { game.sound.voiceOn = game.flags[Flag.VOICE]; game.sound.say(it) } }

    fun begin(who: List<Int>) {
        if (!game.flags[Flag.LEARN]) { who.forEach { game.players[it].reset() }; lanes = who; set(Step.DONE); return }
        who.forEach { game.players[it].taught = null; game.players[it].model = null }
        synchronized(lock) { recorders = who.associateWith { TeachRecorder() } }
        lanes = who; failed = failed - who.toSet()
        set(Step.RELAX)
    }

    /** What the phone says at the start of a step, naming each side. */
    fun spoken(s: Step): String? = when (s) {
        Step.RELAX -> "Relax your face. Mouth closed."
        Step.TALK -> "Well done. Now relax, and say your name out loud."
        Step.READY -> lanes.joinToString(" ") { l -> (if (game.people.size == 1) "" else if (l == 0) "Left player: " else "Right player: ") + game.players[l].asked.say + "." } + " Do it each time you hear the drum. Three times."
        else -> null
    }

    /** From the camera. */
    fun frame(lane: Int, t: Long, x: FloatArray) {
        val s = live
        if (s == Step.WAIT || s == Step.DONE || s == Step.READY) return
        synchronized(lock) {
            val r = recorders[lane] ?: return
            when (s) {
                Step.RELAX -> { open[lane] = !mouthShut(x); if (!open[lane] || waited >= PATIENCE) r.relax(x) }
                Step.TALK -> r.talk(t, x)
                // The start of the rest still belongs to the movement. The remainder is just a resting face.
                else -> if (s.isGo || spent < 700) r.move(s.attempt, t, x)
            }
        }
    }

    /** Once per display frame. The lesson waits while a player is out of frame. Returns the new step, if it changed. */
    fun tick(): Step? {
        if (step == Step.WAIT || step == Step.DONE) return null
        val now = SystemClock.elapsedRealtime()
        val dt = (now - lastTick).coerceIn(0, 100); lastTick = now
        if (lanes.any { !game.faceSeen(it) }) return null
        listening = game.sound.talking; if (listening) return null
        openMouths = if (step == Step.RELAX && waited < PATIENCE) lanes.filter { open[it] } else emptyList()
        if (openMouths.isNotEmpty()) { waited += dt; return null }
        spent += dt
        left = ((step.ms - spent + 999) / 1000).toInt().coerceAtLeast(0)
        progress = (spent.toFloat() / step.ms).coerceIn(0f, 1f)
        if (spent < step.ms) return null
        val next = Step.entries[step.ordinal + 1]
        set(next)
        if (next == Step.DONE) learn()
        return next
    }

    private fun learn() {
        val got = synchronized(lock) { recorders.also { recorders = emptyMap() } }
        for ((lane, r) in got) {
            val p = game.players[lane]
            val t = runCatching { r.train(p.asked.signals) }.getOrNull()
            if (t == null) { android.util.Log.i("Teach", "lane $lane: did not do ${p.asked}, size ${r.withoutGaze?.size}"); failed = failed + lane; continue }
            fun Taught.line() = "separation %.1f, size %.2f, caught $caught/$attempts, talk $falseTriggers, top ${topSignals.map { it.index }}, moved ${moved.indices.sortedByDescending { kotlin.math.abs(moved[it]) }.take(5).map { "$it:%.2f*%.1f".format(moved[it], learner.w[it]) }}".format(learner.separation, size)
            android.util.Log.i("Teach", "lane $lane: face ${r.withoutGaze?.line()}; used ${if (t.gaze) "gaze " + t.line() else "face"}")
            p.taught = t
            p.movement = p.asked.short.ifEmpty { movementName(t.topSignals.map { it.index }) }
            p.model = t.learner
            CoroutineScope(Dispatchers.IO).launch { runCatching { game.gestures.save(lane, p.movement, t.learner) } }
        }
    }

    private companion object { const val PATIENCE = 6000L }

    /** Skip the lesson and use the movements taught last time. */
    fun reuse(who: List<Int>): Boolean {
        val saved = who.map { game.gestures.load(it) ?: return false }
        who.forEachIndexed { n, lane -> game.players[lane].run { taught = null; movement = saved[n].first; model = saved[n].second } }
        lanes = who; failed = emptySet(); set(Step.DONE)
        return true
    }
}
