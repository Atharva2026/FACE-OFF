package com.faceoff.core

// FaceOff lab: on-device learning and signal tools. Pure Kotlin, no Android imports.
import kotlin.math.*

/** Learns ANY movement from a few examples. x = 52 blendshapes. Output: 0 at rest, 1 at the full movement. */
class GestureLearner(val w: DoubleArray, val m0: Double, val m1: Double, val separation: Double) {
    fun value(x: FloatArray): Float = ((dot(x) - m0) / (m1 - m0)).coerceIn(0.0, 1.5).toFloat()
    private fun dot(x: FloatArray): Double { var s = 0.0; for (i in w.indices) s += w[i] * x[i]; return s }

    companion object {
        /** rest: relaxed AND talking/laughing frames. move: frames near the top of the chosen movement. */
        fun train(rest: List<FloatArray>, move: List<FloatArray>, ridge: Double = 2e-3): GestureLearner {
            val d = rest[0].size
            fun mean(a: List<FloatArray>) = DoubleArray(d) { i -> a.sumOf { it[i].toDouble() } / a.size }
            val a = mean(rest); val b = mean(move)
            val c = Array(d) { i -> DoubleArray(d) { j -> if (i == j) ridge else 0.0 } }
            for ((set, m) in listOf(rest to a, move to b)) for (x in set) for (i in 0 until d) for (j in 0 until d)
                c[i][j] += (x[i] - m[i]) * (x[j] - m[j]) / (rest.size + move.size)
            val w = solve(c, DoubleArray(d) { b[it] - a[it] })
            fun p(x: FloatArray) = w.indices.sumOf { w[it] * x[it] }
            val pr = rest.map(::p); val pm = move.map(::p); val r = pr.average(); val m = pm.average()
            val sd = sqrt((pr.sumOf { (it - r).pow(2) } + pm.sumOf { (it - m).pow(2) }) / (pr.size + pm.size))
            return GestureLearner(w, r, m, (m - r) / sd.coerceAtLeast(1e-9))   // separation < 4: ask for another movement
        }
        private fun solve(m: Array<DoubleArray>, y: DoubleArray): DoubleArray {     // Gaussian elimination
            val n = y.size
            for (k in 0 until n) {
                val p = (k until n).maxByOrNull { abs(m[it][k]) }!!
                m[k] = m[p].also { m[p] = m[k] }; y[k] = y[p].also { y[p] = y[k] }
                for (i in k + 1 until n) { val f = m[i][k] / m[k][k]; for (j in k until n) m[i][j] -= f * m[k][j]; y[i] -= f * y[k] }
            }
            for (k in n - 1 downTo 0) { for (j in k + 1 until n) y[k] -= m[k][j] * y[j]; y[k] /= m[k][k] }
            return y
        }
    }
}

/** One Euro filter: smooth when still, quick when moving. Needed because MediaPipe stops smoothing with 2 faces. */
class OneEuro(private val minCut: Double = 1.5, private val beta: Double = 4.0) {
    private var x = Double.NaN; private var dx = 0.0; private var t = 0L
    private fun alpha(cut: Double, dt: Double) = 1 / (1 + 1 / (2 * PI * cut * dt))
    fun filter(tMs: Long, v: Double): Double {
        if (x.isNaN()) { x = v; t = tMs; return v }
        val dt = ((tMs - t) / 1000.0).coerceAtLeast(1e-3); t = tMs
        dx += alpha(1.0, dt) * ((v - x) / dt - dx)
        x += alpha(minCut + beta * abs(dx), dt) * (v - x)
        return x
    }
}

/** Room roar: fires when the hall stays well above its own background for holdMs. Levels in dB. */
class RoarGate(ambient: List<Double>, private val holdMs: Long = 150) {
    val mean = ambient.average()
    val limit = mean + max(8.0, 4 * sqrt(ambient.sumOf { (it - mean).pow(2) } / ambient.size))
    private var since = -1L; private var done = false
    fun push(tMs: Long, db: Double): Boolean {
        if (db < limit) { since = -1; return false }
        if (since < 0) since = tMs
        if (done || tMs - since < holdMs) return false
        done = true; return true
    }
}
