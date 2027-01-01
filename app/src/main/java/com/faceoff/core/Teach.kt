package com.faceoff.core

import kotlin.math.abs

/** A taught movement: the model plus what we measured while teaching it. */
class Taught(
    val learner: GestureLearner,
    val topSignals: List<TopSignal>,
    val caught: Int,
    val attempts: Int,
    val falseTriggers: Int,
    /** How far the strongest signal really moved, 0 to 1. A tiny wobble can look clear-cut to the learner. */
    val size: Float,
    /** Nothing but the eyes' direction moved, so that is what it learned. Reading the screen can set it off. */
    val gaze: Boolean,
    /** How far each signal moved between rest and the movement. */
    val moved: FloatArray,
) {
    // Written this way round so a NaN separation counts as weak.
    val weak: Boolean get() = !(learner.separation >= MIN_SEPARATION) || caught < attempts - 1 || size < MIN_SIZE
    companion object { const val MIN_SEPARATION = 4.0; const val MIN_SIZE = 0.06f }
}

data class TopSignal(val index: Int, val share: Float)

/** Frames collected while one player teaches a movement. Not thread-safe: feed it from one thread. */
class TeachRecorder {
    private val relaxed = ArrayList<FloatArray>()
    private val talking = ArrayList<Pair<Long, FloatArray>>()
    private val moves = ArrayList<MutableList<Pair<Long, FloatArray>>>()

    /** What the face alone taught, kept so the log can say why it was passed over. */
    var withoutGaze: Taught? = null; private set

    val frames: Int get() = relaxed.size + talking.size + moves.sumOf { it.size }

    fun relax(x: FloatArray) { relaxed += x }
    fun talk(t: Long, x: FloatArray) { talking += t to x }
    fun move(attempt: Int, t: Long, x: FloatArray) {
        while (moves.size <= attempt) moves += ArrayList<Pair<Long, FloatArray>>()
        moves[attempt] += t to x
    }

    /**
     * null when there are too few frames to learn from. Players glance around while they learn, so where they look is
     * left out first. It is used only when nothing else moved, for a player whose eyes are the movement.
     */
    fun train(asked: List<Int> = emptyList()): Taught? {
        // A named movement is learned from its own signals alone, so a raised eyebrow can't get mixed into an open mouth.
        // null when the player did something else: they are told so instead of being taught the wrong movement.
        if (asked.isNotEmpty()) return train(useGaze = true, only = asked).also { withoutGaze = it }?.takeIf { it.size >= 0.15f }
        val plain = train(useGaze = false); withoutGaze = plain
        if (plain != null && !plain.weak) return plain
        return train(useGaze = true)?.takeIf { !it.weak && it.gaze } ?: plain
    }

    private fun train(useGaze: Boolean, only: List<Int>? = null): Taught? {
        fun keep(x: FloatArray) = if (only != null) FloatArray(x.size) { if (it in only) x[it] else 0f } else if (useGaze) x else FloatArray(x.size) { if (it in GAZE) 0f else x[it] }
        val relaxed = relaxed.map(::keep); val talking = talking.map { it.first to keep(it.second) }
        val moves = moves.map { a -> a.map { it.first to keep(it.second) } }
        val tries = moves.filter { it.size >= 4 }
        if (relaxed.size < 8 || tries.isEmpty()) return null
        val d = relaxed[0].size
        val base = DoubleArray(d) { i -> relaxed.sumOf { it[i].toDouble() } / relaxed.size }
        fun strength(x: FloatArray): Double { var s = 0.0; for (i in 0 until d) s += (x[i] - base[i]) * (x[i] - base[i]); return s }

        // The strongest part of each attempt, about half a second, so one big try can't drown out the others.
        val positives = tries.flatMap { a -> a.map { it.second }.sortedByDescending(::strength).take((a.size * 0.22).toInt().coerceAtLeast(2)) }
        val rest = relaxed + talking.map { it.second }
        val learner = GestureLearner.train(rest, positives)
        if (!learner.separation.isFinite() || !(learner.m1 - learner.m0 > 0)) return null

        val up = DoubleArray(d) { i -> positives.sumOf { it[i].toDouble() } / positives.size - rest.sumOf { it[i].toDouble() } / rest.size }
        val pull = DoubleArray(d) { i -> abs(learner.w[i] * up[i]) }
        val total = pull.sum().coerceAtLeast(1e-9)
        val top = pull.indices.sortedByDescending { pull[it] }.take(only?.size?.coerceAtMost(3) ?: 3).map { TopSignal(it, (pull[it] / total).toFloat()) }

        // Check the model against its own recording with the default setting.
        fun jumps(frames: List<Pair<Long, FloatArray>>) =
            detect(frames.map { Sample(it.first, learner.value(it.second)) }, DefaultSettings).size
        val caught = tries.count { a -> a.any { learner.value(it.second) >= DefaultSettings.on } }
        return Taught(learner, top, caught, tries.size, jumps(talking), up.maxOf { abs(it) }.toFloat(), top[0].index in GAZE, FloatArray(d) { up[it].toFloat() })
    }
}

/** Which way each eye points: down, in, out and up. */
val GAZE = 11..18

/** A mouth that hangs open during "Relax" would be learned as the resting face, and then opening it teaches nothing. */
fun mouthShut(x: FloatArray): Boolean = x[JAW_OPEN] < 0.35f
private const val JAW_OPEN = 25

/** A player who dropped out is back only once they have been seen for [holdMs] without a gap, not after one lucky frame. */
class SteadyReturn(private val holdMs: Long = 800) {
    private var since = -1L
    fun push(t: Long, seen: Boolean): Boolean {
        if (!seen) { since = -1; return false }
        if (since < 0) since = t
        return t - since >= holdMs
    }
}

/** Keeps each face in its own seat. Faces can swap places in the tracker's list; seats can't. */
class Seats(private val count: Int) {
    private val last = FloatArray(count, ::home)
    private val held = BooleanArray(count)
    private fun home(seat: Int) = if (count == 1) 0.5f else 0.25f + 0.5f * seat

    /** xs: face positions, 0 = left edge as the players see it. Returns the face index for each seat, or -1. */
    fun assign(xs: List<Float>): IntArray {
        val out = IntArray(count) { -1 }
        if (count > 1 && xs.size >= count && held.none { it }) {
            // Nobody is seated yet: they sit in the order they appear, wherever they are in the picture.
            xs.indices.sortedBy { xs[it] }.take(count).forEachIndexed { s, f -> out[s] = f }
        } else {
            val pairs = xs.indices.flatMap { f -> (0 until count).map { s -> Triple(abs(xs[f] - last[s]), f, s) } }.sortedBy { it.first }
            val taken = HashSet<Int>()
            for ((_, f, s) in pairs) if (out[s] == -1 && f !in taken) { out[s] = f; taken += f }
            // A face far from a seat may be the other player or a passer-by. It gets the seat only if the
            // other player is in theirs and this face is on the right side of them.
            fun far(s: Int) = count > 1 && abs(xs[out[s]] - last[s]) > 0.3f
            val sure = BooleanArray(count) { out[it] >= 0 && !far(it) }
            for (s in 0 until count) if (out[s] >= 0 && !sure[s]) {
                val inOrder = (0 until count).all { o -> o == s || sure[o] && (xs[out[s]] > xs[out[o]]) == (s > o) }
                if (!inOrder) out[s] = -1
            }
        }
        for (s in 0 until count) {
            val f = out[s]
            held[s] = f >= 0
            if (f >= 0) last[s] = xs[f] else last[s] += (home(s) - last[s]) * 0.05f   // an empty seat drifts back home
        }
        return out
    }
}
