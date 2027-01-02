package com.faceoff.core

import com.faceoff.core.KiteFight.Event
import com.faceoff.core.KiteFight.Phase
import kotlin.math.floor

/**
 * One kite's whole flight: how high it was all through each of five crossings. It travels as a link, and a friend
 * fights exactly this. Heights and wires sit on the same grid of 200 steps, so "under the wire" stays under it.
 */
class Flight private constructor(private val wire: IntArray, private val high: Array<IntArray>, val names: List<String>) {
    val wires: List<Float> = wire.map { it / GRID }

    /** How high it was [ms] into crossing [round], counted from 1. */
    fun at(round: Int, ms: Long): Float {
        val h = high[(round - 1).coerceIn(0, ROUNDS - 1)]
        val x = ms.coerceIn(0, LENGTH) * (SAMPLES - 1) / LENGTH.toFloat(); val i = x.toInt().coerceAtMost(SAMPLES - 2)
        return (h[i] + (h[i + 1] - h[i]) * (x - i)) / GRID
    }

    /** Where it is at any moment of a fight. Between crossings it sails over to where the next one starts. */
    fun during(f: KiteFight): Float = when (f.phase) {
        Phase.PECH -> at(f.round, f.spent)
        Phase.SHOW -> { val from = if (f.round == 1) 0f else at(f.round - 1, LENGTH); val k = (f.spent / f.length.toFloat()).coerceIn(0f, 1f); from + (at(f.round, 0) - from) * (k * k * (3 - 2 * k)) }
        else -> f.height[1]
    }

    /** A fight against this kite. It flies in lane 1. */
    fun fight() = KiteFight(0, 3, ROUNDS, wires, this)

    fun code(): String = Parcel.pack(Parcel.Kind.KITE, Packer().apply { wire.forEach(::u8); high.forEach { it.forEach(::u8) }; u8(names.size); names.forEach { text(it, NAME) } }.bytes())
    fun link(): String = "$PAGE#${code()}"

    companion object {
        const val ROUNDS = 5; const val NAME = 24; const val FLYERS = 5
        const val GRID = 200f
        /** Fifteen heights a second, both ends counted. */
        const val SAMPLES = 46
        private val LENGTH = Phase.PECH.ms
        /** The page that flies these in a browser. Everything after the # stays in the browser. */
        const val PAGE = "https://atharva2026.github.io/FACE-OFF/"

        /** Five wires for one seed, on the grid. */
        fun course(seed: Int): List<Float> { val f = KiteFight(seed, 99, ROUNDS); return List(ROUNDS) { (if (it == 0) f.wire else f.nextWire()).let { w -> Math.round(w * GRID) / GRID } } }

        /** Throws [BadParcel]. */
        fun read(text: String): Flight {
            val u = Unpacker(Parcel.open(Parcel.Kind.KITE, text))
            val wire = IntArray(ROUNDS) { u.u8() }; u.need(wire.all { it in (KiteFight.LOW * GRID).toInt() - 1..(KiteFight.HIGH * GRID).toInt() + 1 })
            val high = Array(ROUNDS) { IntArray(SAMPLES) { u.u8() } }
            val n = u.u8(); u.need(n <= FLYERS)
            val names = List(n) { u.text(NAME) }; u.done()
            return Flight(wire, high, names.filter { it.isNotEmpty() })
        }

        internal fun of(wires: List<Float>, high: Array<IntArray>, names: List<String>) =
            Flight(IntArray(ROUNDS) { Math.round(wires[it] * GRID) }, high, names.map { Parcel.tidy(it, NAME) }.filter { it.isNotEmpty() }.takeLast(FLYERS))
    }
}

/** One person flies five crossings with nobody else in the sky, and it is written down. */
class FlightRecorder(seed: Int) {
    private val wires = Flight.course(seed)
    val fight = KiteFight(0, 99, Flight.ROUNDS, wires)
    private class Crossing { val t = ArrayList<Long>(); val h = ArrayList<Float>(); var burntAt = -1L }
    private val crossings = List(Flight.ROUNDS) { Crossing() }

    fun step(dt: Long, level: Float): Event? {
        val crossing = fight.phase == Phase.PECH; val c = crossings[fight.round - 1]; val at = fight.spent + dt
        if (crossing && c.t.isEmpty()) { c.t += 0L; c.h += fight.height[0] }
        val e = fight.step(dt, floatArrayOf(level, 0f))
        if (crossing) { c.t += at; c.h += fight.height[0]; if (e is Event.Shock) c.burntAt = at }
        return e
    }

    /** Crossings flown without touching the wire. */
    val safe: Int get() = crossings.count { it.t.isNotEmpty() && it.burntAt < 0 }

    /** null until all five crossings are done. [names] is everybody who has flown this kite, oldest first. */
    fun finish(names: List<String>): Flight? {
        if (fight.phase != Phase.DONE) return null
        return Flight.of(wires, Array(Flight.ROUNDS) { r -> pack(crossings[r], Math.round(wires[r] * Flight.GRID)) }, names)
    }

    private fun pack(c: Crossing, wire: Int) = IntArray(Flight.SAMPLES) { k ->
        val t = k * Phase.PECH.ms.toFloat() / (Flight.SAMPLES - 1)
        val i = c.t.indexOfLast { it <= t }.coerceAtLeast(0); val j = (i + 1).coerceAtMost(c.t.lastIndex)
        val h = if (i == j) c.h[i] else c.h[i] + (c.h[j] - c.h[i]) * ((t - c.t[i]) / (c.t[j] - c.t[i])).coerceIn(0f, 1f)
        val q = floor(h * Flight.GRID + 0.001f).toInt().coerceIn(0, 255)
        when {
            c.burntAt < 0 -> q.coerceAtMost(wire - 1)           // a touch too short to burn mustn't turn into one on the way
            t >= minOf(c.burntAt - KiteFight.TOUCH_MS, Phase.PECH.ms - 300) -> q.coerceAtLeast(wire + 2)
            else -> q
        }
    }
}
