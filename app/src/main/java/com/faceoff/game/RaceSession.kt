package com.faceoff.game

import com.faceoff.core.*

enum class InputKind { FACE, TOUCH, BOT }

class LaneSetup(val input: String, val kind: InputKind, val settings: Settings, val handicapMs: Long = 0)

/** What the painter needs to draw one lane. Immutable, so the draw thread never waits for a lock. */
class LaneView(
    val hurdles: List<Hurdle>,              // the lane's own jump windows
    val jumps: List<Long>,
    val outcomes: List<Boolean?>,           // per hurdle: cleared, crashed, or not there yet
    val level: Float = 0f,                  // the live signal
    val on: Float = 0.6f,
)
class RaceView(val base: List<Hurdle>, val lanes: List<LaneView>)

/**
 * A live race. Samples come in on any thread; tick() runs once per display frame. Every sample goes
 * through the same Detector the replay uses, and the finished log replays to the same jumps.
 */
class RaceSession(val seed: Int, val hurdles: List<Hurdle>, val setups: List<LaneSetup>, val rematch: Boolean) {
    sealed interface Live {
        data class Hop(val lane: Int) : Live
        data class Cleared(val lane: Int, val marginMs: Long) : Live
        data class Crashed(val lane: Int, val moved: Boolean) : Live
        data object Finished : Live
    }

    private inner class Lane(val setup: LaneSetup) {
        val own = hurdles.withHandicap(setup.handicapMs)
        val detector = Detector(setup.settings)
        val signal = ArrayList<Sample>(2048)
        val jumps = ArrayList<Long>()
        val outcomes = arrayOfNulls<Boolean>(hurdles.size)
        val script = if (setup.kind == InputKind.BOT) botSignal(seed + 1, hurdles) else emptyList()
        var scripted = 0
        var down = false
        var touch = 0f
        var level = 0f

        fun add(s: Sample) {
            if (s.t < 0 || s.t > end || (signal.isNotEmpty() && s.t <= signal.last().t)) return
            signal += s
            detector.push(s)?.let { jumps += it; pending += Live.Hop(index) }
        }
        val index get() = lanes.indexOf(this)
        fun view() = LaneView(own, jumps.toList(), outcomes.toList(), level, setup.settings.on)
    }

    val end = Course.endOf(hurdles)
    private val lock = Any()
    private val pending = ArrayList<Live>()
    private val lanes = setups.map { Lane(it) }
    private var startMs = Long.MAX_VALUE / 4
    private var pausedAt = 0L
    private var lastTick = 0L

    @Volatile var view = RaceView(hurdles, lanes.map { it.view() }); private set
    @Volatile var paused = false; private set
    @Volatile var finished = false; private set

    /** Race time for a moment on the elapsedRealtime clock. Negative during the countdown. */
    fun clock(elapsedMs: Long): Long = (if (paused) pausedAt else elapsedMs) - startMs

    /** [waitMs] is for the instructions. The count of three comes after them. */
    fun begin(nowMs: Long, waitMs: Long = 0) = synchronized(lock) { startMs = nowMs + waitMs + COUNTDOWN_MS; lastTick = nowMs }

    fun pause(nowMs: Long) = synchronized(lock) { if (!paused && !finished) { pausedAt = nowMs; paused = true } }

    fun resume(nowMs: Long) = synchronized(lock) {
        if (paused) { startMs += nowMs - pausedAt; paused = false; lastTick = nowMs }
    }

    /** A face sample. captureMs is when the camera saw it, not when it got here. */
    fun face(lane: Int, captureMs: Long, v: Float) = synchronized(lock) {
        val l = lanes.getOrNull(lane) ?: return@synchronized
        if (l.setup.kind != InputKind.FACE) return@synchronized
        l.level = v
        if (!paused && !finished) l.add(Sample(captureMs - startMs, v))
    }

    fun touch(lane: Int, down: Boolean) = synchronized(lock) { lanes.getOrNull(lane)?.down = down }

    fun tick(nowMs: Long): List<Live> = synchronized(lock) {
        if (!paused && !finished) {
            val t = nowMs - startMs
            val dt = (nowMs - lastTick).coerceIn(0, 100); lastTick = nowMs
            for (l in lanes) when (l.setup.kind) {
                InputKind.TOUCH -> {
                    // A finger is on or off; rounding it off gives the tuner a real movement to work with.
                    val k = 1 - Math.exp(-dt / 45.0).toFloat()
                    l.touch += ((if (l.down) 1f else 0f) - l.touch) * k
                    l.level = l.touch
                    l.add(Sample(t, l.touch))
                }
                InputKind.BOT -> while (l.scripted < l.script.size && l.script[l.scripted].t <= t) {
                    val s = l.script[l.scripted++]; l.level = s.v; l.add(s)
                }
                InputKind.FACE -> Unit
            }
            for ((n, l) in lanes.withIndex()) for (i in hurdles.indices) {
                if (l.outcomes[i] != null) continue
                // 50 ms of slack, so a jump still on its way from the camera is not called a crash.
                if (t < contactOf(hurdles[i]) + 50) break
                val hit = l.jumps.firstOrNull { it in l.own[i].appears..l.own[i].deadline }
                l.outcomes[i] = hit != null
                pending += if (hit != null) Live.Cleared(n, l.own[i].deadline - hit)
                else Live.Crashed(n, l.signal.any { it.t in l.own[i].appears..l.own[i].deadline && it.v > 0.25f })
            }
            if (t >= end) { finished = true; pending += Live.Finished }
        }
        view = RaceView(hurdles, lanes.map { it.view() })
        pending.toList().also { pending.clear() }
    }

    fun log(): RaceLog = synchronized(lock) {
        RaceLog(seed, hurdles, lanes.map { LaneLog(it.setup.input, it.setup.settings, it.signal.toList(), it.setup.handicapMs) })
    }

    companion object { const val COUNTDOWN_MS = 5200L }
}

/** The same picture, rebuilt from a saved log: used by the rewind and the highlight reel. */
fun RaceLog.view(lane: Int? = null, settings: Settings? = null): RaceView {
    val picked = if (lane == null) lanes.indices.toList() else listOf(lane)
    return RaceView(hurdles, picked.map { i ->
        val s = settings ?: lanes[i].settings
        val jumps = detect(lanes[i].signal, s)
        val own = hurdlesFor(i)
        LaneView(own, jumps, judge(jumps, own).map { it.fate == Fate.CLEARED }, 0f, s.on)
    })
}

/** The signal at race time t. */
fun List<Sample>.at(t: Long): Float {
    if (isEmpty() || t < first().t) return 0f
    var lo = 0; var hi = lastIndex
    while (lo < hi) { val m = (lo + hi + 1) / 2; if (this[m].t <= t) lo = m else hi = m - 1 }
    return this[lo].v
}
