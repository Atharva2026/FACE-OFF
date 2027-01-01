package com.faceoff.core

import kotlin.math.PI
import kotlin.math.cos

/** A practice partner. It makes a movement signal and goes through the same detector as everyone else. */
fun botSignal(seed: Int, hurdles: List<Hurdle>, stepMs: Long = 16): List<Sample> {
    var x = (seed * 7919L + 17) and 0x7fffffff
    fun next(bound: Int): Int { x = (x * 1103515245L + 12345) and 0x7fffffff; return ((x ushr 8) % bound).toInt() }
    data class Raise(val start: Long, val rise: Long, val top: Float)
    val raises = hurdles.map { h ->
        // Usually on time, sometimes slow, now and then asleep.
        when (next(10)) {
            in 0..6 -> Raise(h.appears - 120 + next(160), 220L + next(80), 0.95f)
            in 7..8 -> Raise(h.deadline - 190 + next(60), 420L + next(120), 0.9f)
            else -> Raise(h.appears, 300, 0.3f)
        }
    }
    return (0..Course.endOf(hurdles) step stepMs).map { t ->
        val v = raises.maxOfOrNull { r ->
            val p = (t - r.start).toFloat()
            when {
                p < 0 -> 0f
                p < r.rise -> r.top * ease(p / r.rise)
                p < r.rise + 180 -> r.top
                p < r.rise + 480 -> r.top * (1 - ease((p - r.rise - 180) / 300))
                else -> 0f
            }
        } ?: 0f
        Sample(t, v)
    }
}

private fun ease(p: Float): Float = ((1 - cos(PI * p)) / 2).toFloat()
