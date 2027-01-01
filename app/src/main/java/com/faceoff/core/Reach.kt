package com.faceoff.core

import kotlin.math.sqrt

/**
 * Turns one movement into a height you can hold: 0 is this person's resting face, 1 is as far as they went in the
 * warm-up. The race only needs to know "moved or not". Flying a kite needs everything in between.
 * With no [signals] it follows whatever the person moved.
 */
class Reach(private val signals: List<Int> = emptyList()) {
    private var sum: FloatArray? = null; private var n = 0
    private val moves = ArrayList<FloatArray>()
    private var way: FloatArray? = null
    private var length = 0f

    fun relax(x: FloatArray) { val s = sum ?: FloatArray(x.size).also { sum = it }; for (i in x.indices) s[i] += x[i]; n++ }
    fun stretch(x: FloatArray) { moves += x }

    /** Learns from the strongest part of the stretch. False when there was hardly any movement. */
    fun finish(): Boolean {
        val s = sum ?: return false
        if (moves.size < 5) return false
        val use = signals.ifEmpty { s.indices.filter { it != 0 && it !in GAZE } }
        fun away(x: FloatArray) = FloatArray(x.size) { i -> if (i in use) x[i] - s[i] / n else 0f }
        val best = moves.map(::away).sortedByDescending(::sizeOf).take((moves.size * 0.3f).toInt().coerceAtLeast(3))
        val mean = FloatArray(s.size) { i -> best.map { it[i] }.average().toFloat() }
        val top = mean.maxOf { kotlin.math.abs(it) }
        for (i in mean.indices) if (kotlin.math.abs(mean[i]) < top * 0.3f) mean[i] = 0f      // leave out what barely moved
        length = sizeOf(mean)
        if (length < FAINT) return false
        way = mean; moves.clear()
        return true
    }

    fun value(x: FloatArray): Float {
        val w = way ?: return 0f; val s = sum ?: return 0f
        var dot = 0f; for (i in w.indices) dot += w[i] * (x[i] - s[i] / n)
        return (dot / (length * length)).coerceIn(0f, 1.4f)
    }

    companion object { const val FAINT = 0.12f }
}
