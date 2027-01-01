package com.faceoff.game

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faceoff.Flag
import com.faceoff.core.Taught
import com.faceoff.core.TeachRecorder
import com.faceoff.input.movementName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The ten-second lesson: relax, talk, then three goes at the movement. */
class Teach(private val game: Game) {
    enum class Step(val ms: Long, val say: String, val hint: String) {
        WAIT(0, "Get in the frame", "Sit side by side, faces to the phone"),
        RELAX(2000, "Relax", "Let your face rest"),
        TALK(2200, "Say your name and laugh", "So FaceOff learns what to ignore"),
        READY(1100, "Pick any movement", "Smile, cheek puff, one eyebrow"),
        GO1(1000, "Do it!", "First of three"), REST1(700, "And relax", ""),
        GO2(1000, "Again!", "Second of three"), REST2(700, "And relax", ""),
        GO3(1000, "Once more!", "Last one"), REST3(700, "And relax", ""),
        DONE(0, "Learned", "");
        val isGo get() = name.startsWith("GO")
        val attempt get() = if (isGo || name.startsWith("REST")) name.last() - '1' else -1
    }

    var step by mutableStateOf(Step.WAIT); private set
    var progress by mutableStateOf(0f); private set
    /** Lanes being taught now. A retry teaches just one. */
    var lanes by mutableStateOf<List<Int>>(emptyList()); private set
    var failed by mutableStateOf<Set<Int>>(emptySet()); private set

    private var recorders = emptyMap<Int, TeachRecorder>()
    private val lock = Any()
    private var spent = 0L
    private var lastTick = 0L
    @Volatile private var live = Step.WAIT

    fun reset() { set(Step.WAIT); lanes = emptyList(); failed = emptySet(); synchronized(lock) { recorders = emptyMap() } }

    private fun set(s: Step) { step = s; live = s; spent = 0; progress = 0f; lastTick = SystemClock.elapsedRealtime() }

    fun begin(who: List<Int>) {
        if (!game.flags[Flag.LEARN]) { who.forEach { game.players[it].reset() }; lanes = who; set(Step.DONE); return }
        who.forEach { game.players[it].taught = null; game.players[it].model = null }
        synchronized(lock) { recorders = who.associateWith { TeachRecorder() } }
        lanes = who; failed = failed - who.toSet()
        set(Step.RELAX)
    }

    /** From the camera. */
    fun frame(lane: Int, t: Long, x: FloatArray) {
        val s = live
        if (s == Step.WAIT || s == Step.DONE || s == Step.READY) return
        synchronized(lock) {
            val r = recorders[lane] ?: return
            when (s) {
                Step.RELAX -> r.relax(x)
                Step.TALK -> r.talk(t, x)
                else -> r.move(s.attempt, t, x)
            }
        }
    }

    /** Once per display frame. The lesson waits while a player is out of frame. Returns the new step, if it changed. */
    fun tick(): Step? {
        if (step == Step.WAIT || step == Step.DONE) return null
        val now = SystemClock.elapsedRealtime()
        val dt = (now - lastTick).coerceIn(0, 100); lastTick = now
        if (lanes.any { !game.faceSeen(it) }) return null
        spent += dt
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
            val t = runCatching { r.train() }.getOrNull()
            if (t == null) { failed = failed + lane; continue }
            fun Taught.line() = "separation %.1f, size %.2f, caught $caught/$attempts, talk $falseTriggers, top ${topSignals.map { it.index }}".format(learner.separation, size)
            android.util.Log.i("Teach", "lane $lane: face ${r.withoutGaze?.line()}; used ${if (t.gaze) "gaze " + t.line() else "face"}")
            p.taught = t
            p.movement = movementName(t.topSignals.map { it.index })
            p.model = t.learner
            CoroutineScope(Dispatchers.IO).launch { runCatching { game.gestures.save(lane, p.movement, t.learner) } }
        }
    }

    /** Skip the lesson and use the movements taught last time. */
    fun reuse(who: List<Int>): Boolean {
        val saved = who.map { game.gestures.load(it) ?: return false }
        who.forEachIndexed { n, lane -> game.players[lane].run { taught = null; movement = saved[n].first; model = saved[n].second } }
        lanes = who; failed = emptySet(); set(Step.DONE)
        return true
    }
}
