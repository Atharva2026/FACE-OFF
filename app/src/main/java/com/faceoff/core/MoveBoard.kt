package com.faceoff.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot

/**
 * Where a head is. [tilt] is in degrees, positive when the top of the head moves to the player's left. [x] is the nose
 * and [eyes] the distance between the outer corners of the eyes, both in picture heights.
 */
class Pose(val tilt: Float, val x: Float, val eyes: Float)

private const val NOSE = 1
private const val RIGHT_EYE = 33
private const val LEFT_EYE = 263

/** [points] are mirrored x,y pairs, so the player's left is on the left. [aspect] is the picture's width over its height. */
fun poseOf(points: FloatArray, aspect: Float): Pose? {
    if (points.size < 478 * 2) return null
    val dx = (points[RIGHT_EYE * 2] - points[LEFT_EYE * 2]) * aspect
    val dy = points[LEFT_EYE * 2 + 1] - points[RIGHT_EYE * 2 + 1]
    val eyes = hypot(dx, dy)
    val tilt = atan2(dy, dx) * 57.2958f
    if (eyes < 0.01f || abs(tilt) > 50f) return null                // nobody plays like this: the picture itself is turned
    return Pose(tilt, points[NOSE * 2] * aspect, eyes)
}

/** Everything a player can do to play another game. */
enum class BodyMove(val say: String, val short: String) {
    TILT_LEFT("Tilt your head left", "Head left"), TILT_RIGHT("Tilt your head right", "Head right"),
    LEAN_LEFT("Lean left", "Lean left"), LEAN_RIGHT("Lean right", "Lean right"),
    BROWS("Raise your eyebrows", "Brows up"), MOUTH("Open your mouth wide", "Mouth open"),
    POUT("Push your lips out", "Pout"), SMILE("Smile", "Smile"),
    TAUGHT("Do your own movement", "My move"), SHOUT("Shout", "Shout"),
}

/** True when raising the eyebrows alone is enough to set off this taught movement. */
fun GestureLearner.sameAsBrows(): Boolean { val rest = FloatArray(52) { 0.05f }; val up = rest.copyOf().also { for (i in 3..5) it[i] += 0.45f }; return value(up) - value(rest) > 0.4f }

/** How much of a full movement it takes. */
enum class Firm(val label: String, val on: Float) { EASY("Easy", 0.45f), NORMAL("Normal", 0.6f), FIRM("Firm", 0.8f) }

/**
 * Says which move just happened, at most one per picture. It learns how this player sits for [REST_MS] first, and
 * measures everything from there, unless it takes over from a board that already knows. Not thread-safe: feed it from one thread.
 */
class MoveBoard(val moves: Set<BodyMove>, private val firm: Firm, private val taught: Settings, from: MoveBoard? = null) {
    /** One thing that is measured, with its value at rest and how far a full movement goes. */
    private class Gauge(var room: Float) {
        var rest = 0f; private var n = 0
        private var anchor = Float.NaN; private var since = 0L
        fun learn(v: Float) { n++; rest += (v - rest) / n }
        fun level(v: Float) = (v - rest) / room
        /** People slide down in their chairs, and phones get knocked. Small, slow changes and steady ones become the new rest. */
        fun drift(t: Long, v: Float, dt: Long) {
            if (anchor.isNaN() || abs(v - anchor) > room * 0.2f) { anchor = v; since = t }
            if (abs(level(v)) < 0.3f) rest += (v - rest) * (1f - exp(-dt / DRIFT_MS)) else if (t - since >= STEADY_MS) rest = v
        }
    }
    private class Lane(s: Settings) { val smooth = OneEuro(); val detector = Detector(s); val on = s.on; @Volatile var level = 0f }

    private val tilt = Gauge(18f)
    /** A full lean is as far as this player's own eyes are apart. */
    private val lean = Gauge(1f); private val eyes = Gauge(1f)
    private val brows = Gauge(0.45f); private val mouth = Gauge(0.7f); private val pout = Gauge(0.45f); private val smile = Gauge(0.45f)
    private val lanes = moves.filter { it != BodyMove.SHOUT }.associateWith { Lane(if (it == BodyMove.TAUGHT) taught else Settings(firm.on, leadMs = 40)) }

    private var back = SteadyReturn(BACK_MS); private var away = true
    private var lastT = -1L; private var lastMove = Long.MIN_VALUE / 2
    private var rested = 0L; private var samples = 0
    /** False until it knows how this player sits. */
    @Volatile var ready = false; private set
    init {
        if (from != null && from.ready) {
            for ((mine, known) in gauges().zip(from.gauges())) { mine.rest = known.rest; mine.room = known.room }
            ready = true
        }
    }
    private fun gauges() = listOf(tilt, lean, eyes, brows, mouth, pout, smile)
    val restLeftMs: Long get() = (REST_MS - rested).coerceAtLeast(0)

    /** 0 at rest, 1 a full movement. */
    fun level(m: BodyMove): Float = lanes[m]?.level ?: 0f

    /** [seen] is null when nobody is in view. [taughtLevel] is the movement learned in the race, already measured. */
    fun push(t: Long, seen: Pose?, shapes: FloatArray, taughtLevel: Float): BodyMove? {
        val dt = if (lastT < 0) 0 else (t - lastT).coerceIn(0, 200)
        if (seen == null) { lastT = t; away = true; back.push(t, false); lanes.values.forEach { it.level = 0f }; return null }
        lastT = t
        val now = listOf(tilt to seen.tilt, lean to seen.x, brows to maxOf(shapes[3], shapes[4], shapes[5]), mouth to shapes[25], pout to maxOf(shapes[32], shapes[38]), smile to smileOf(shapes))
        if (!ready) {
            now.forEach { (g, v) -> g.learn(v) }; eyes.learn(seen.eyes); lean.room = eyes.rest; rested += dt; samples++
            if (rested >= REST_MS && samples >= 8) ready = true
            back.push(t, true); return null
        }
        val settled = back.push(t, true)
        if (settled) now.forEach { (g, v) -> g.drift(t, v, dt) }

        var best: BodyMove? = null; var most = 0f
        for ((m, lane) in lanes) {
            val raw = when (m) {
                BodyMove.TILT_LEFT -> tilt.level(seen.tilt); BodyMove.TILT_RIGHT -> -tilt.level(seen.tilt)
                // The picture is mirrored, so leaning left moves the nose left.
                BodyMove.LEAN_LEFT -> -lean.level(seen.x); BodyMove.LEAN_RIGHT -> lean.level(seen.x)
                BodyMove.BROWS -> brows.level(now[2].second); BodyMove.MOUTH -> mouth.level(now[3].second)
                BodyMove.POUT -> pout.level(now[4].second); BodyMove.SMILE -> smile.level(now[5].second)
                BodyMove.TAUGHT -> taughtLevel; BodyMove.SHOUT -> 0f
            }
            val v = (if (m == BodyMove.TAUGHT) raw else lane.smooth.filter(t, raw.toDouble()).toFloat()).coerceIn(0f, 1.5f)
            lane.level = v
            if (away) lane.detector.disarm()                        // still coming back: what they do now doesn't count
            if (lane.detector.push(Sample(t, v)) != null && v / lane.on > most) { most = v / lane.on; best = m }
        }
        if (away) { if (settled) away = false; return null }
        // One move often drags another along, so for a moment after each one the others are ignored.
        if (best == null || t - lastMove < GAP_MS) return null
        lastMove = t
        return best
    }

    companion object { const val REST_MS = 3000L; const val GAP_MS = 200L; const val BACK_MS = 400L; private const val DRIFT_MS = 6000f; private const val STEADY_MS = 3000L }
}
