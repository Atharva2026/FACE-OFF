package com.faceoff.core

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * The rules of the kite fight. An electric wire moves to a new height, then the strings cross. The higher kite cuts
 * the other one, but a kite that touches the wire is out. So the best place is just under the wire.
 * It only knows heights and milliseconds, so it can be tested without a phone.
 * [course] fixes the wires. With a [rival], lane 1 is a kite that flew before and is flown again from its record.
 */
class KiteFight(seed: Int, private val goal: Int = 3, private val rounds: Int = 7, private val course: List<Float>? = null, private val rival: Flight? = null) {
    enum class Phase(val ms: Long) { SHOW(3200), PECH(3000), AFTER(2600), DONE(0) }
    sealed interface Event {
        data object Cross : Event
        data class Shock(val lanes: List<Int>) : Event
        data class Cut(val winner: Int) : Event
        data object Level : Event
        data object Next : Event
        data object Over : Event
    }

    private val random = Random(seed.toLong())
    /** Where each kite is, on the same scale as the players' movement. */
    val height = FloatArray(2)
    val score = IntArray(2)
    val shocked = BooleanArray(2)
    var phase = Phase.SHOW; private set
    /** Milliseconds into this phase. */
    var spent = 0L; private set
    var round = 1; private set
    /** How long this phase lasts. The first wait is longer, so people can come down from the warm-up and try their kite. */
    val length: Long get() = if (phase == Phase.SHOW && round == 1) FIRST_MS else phase.ms
    var wire = course?.get(0) ?: nextWire(0.6f); private set
    var wireBefore = wire; private set
    /** Who won the crossing that just ended. null: nobody. */
    var winner: Int? = null; private set
    private val touching = LongArray(2)
    private val late = FloatArray(2)

    enum class Advice { UP, GOOD, DOWN }
    /** What this player should do now. The best place is just under the wire. */
    fun advice(lane: Int): Advice = (wire - height[lane]).let { if (it < 0.04f) Advice.DOWN else if (it > 0.16f) Advice.UP else Advice.GOOD }

    /** Where the wire goes after this one. */
    internal fun nextWire(): Float { wire = nextWire(wire); return wire }
    private fun nextWire(last: Float): Float { var w: Float; do { w = LOW + random.nextFloat() * (HIGH - LOW) } while (abs(w - last) < 0.1f); return w }

    /** Who leads overall. null is a draw. */
    val leader: Int? get() = when { score[0] > score[1] -> 0; score[1] > score[0] -> 1; else -> null }

    fun step(dt: Long, level: FloatArray): Event? {
        if (phase == Phase.DONE) return null
        val pull = 1f - exp(-dt / LAG_MS)
        for (i in 0..1) height[i] += (level[i].coerceIn(0f, 1.3f) - height[i]) * pull
        spent += dt
        if (rival != null) height[1] = rival.during(this)
        when (phase) {
            Phase.SHOW -> if (spent >= length) { enter(Phase.PECH); return Event.Cross }
            Phase.PECH -> {
                if (spent > GRACE_MS) {
                    for (i in 0..1) { touching[i] = if (height[i] >= wire) touching[i] + dt else 0; if (touching[i] >= TOUCH_MS) shocked[i] = true }
                    val out = (0..1).filter { shocked[it] }
                    if (out.isNotEmpty()) { end(if (out.size == 2) null else 1 - out[0]); return Event.Shock(out) }
                }
                if (spent > phase.ms - LAST_MS) for (i in 0..1) late[i] += height[i] * dt
                if (spent >= phase.ms) {
                    val gap = (late[0] - late[1]) / LAST_MS
                    end(if (abs(gap) < CLOSE) null else if (gap > 0) 0 else 1)
                    return winner?.let { Event.Cut(it) } ?: Event.Level
                }
            }
            Phase.AFTER -> if (spent >= phase.ms) {
                if (score.max() >= goal || round >= rounds) { enter(Phase.DONE); return Event.Over }
                round++; wireBefore = wire; wire = course?.get(round - 1) ?: nextWire(wire); shocked.fill(false); touching.fill(0); late.fill(0f); winner = null
                enter(Phase.SHOW); return Event.Next
            }
            Phase.DONE -> Unit
        }
        return null
    }

    private fun end(w: Int?) { winner = w; if (w != null) score[w]++; enter(Phase.AFTER) }
    private fun enter(p: Phase) { phase = p; spent = 0 }

    companion object {
        const val LOW = 0.42f; const val HIGH = 0.8f
        const val LAG_MS = 110f
        const val FIRST_MS = 8000L
        const val TOUCH_MS = 100L
        /** Nobody is burnt in the first moment of a crossing. */
        const val GRACE_MS = 300L
        /** The last part of a crossing decides it, not a single frame. */
        const val LAST_MS = 400L
        /** Closer than this is a draw. */
        const val CLOSE = 0.02f
    }
}

/** The phone's own kite. It aims under the wire, trembles a little, and sometimes gets greedy. */
class KiteBot(seed: Int) {
    private val random = Random(seed.toLong() * 31 + 7)
    private var round = 0; private var aim = 0f; private var t = 0L
    fun level(f: KiteFight, dt: Long): Float {
        t += dt
        if (f.round != round) { round = f.round; aim = if (random.nextFloat() < 0.15f) f.wire + 0.06f else f.wire - 0.07f - random.nextFloat() * 0.24f }
        val p = when (f.phase) { KiteFight.Phase.SHOW -> (f.spent / 2600f).coerceAtMost(1f) * 0.55f; KiteFight.Phase.PECH -> 0.55f + (f.spent / 1800f).coerceAtMost(1f) * 0.45f; else -> 0.5f }
        return (aim * p + 0.012f * sin(t / 1000f * 2 * PI.toFloat() * 0.8f)).coerceAtLeast(0f)
    }
}
