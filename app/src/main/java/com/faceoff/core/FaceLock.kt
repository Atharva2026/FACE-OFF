package com.faceoff.core

import kotlin.math.sqrt

/** One person's relaxed face, then the face they pull. Not thread-safe: guard it from outside. */
class FaceTake {
    private val relaxed = ArrayList<FloatArray>()
    private val frames = ArrayList<Pair<Long, FloatArray>>()

    fun relax(x: FloatArray) { relaxed += x }
    fun push(t: Long, x: FloatArray) { frames += t to x }
    val size get() = frames.size

    /** How each signal differs from this person's own relaxed face. Where they look is left out. */
    private fun moved(x: FloatArray, rest: FloatArray) = FloatArray(x.size) { if (it == 0 || it in GAZE) 0f else x[it] - rest[it] }

    private val rest: FloatArray? get() = if (relaxed.size < 8) null else FloatArray(relaxed[0].size) { i -> (relaxed.sumOf { it[i].toDouble() } / relaxed.size).toFloat() }

    /** The face averaged over the [HOLD_MS] up to this frame, so one lucky frame counts for little. */
    private fun holdAt(to: Int, rest: FloatArray): FloatArray? {
        var from = to
        while (from > 0 && frames[to].first - frames[from - 1].first <= HOLD_MS) from--
        if (to - from + 1 < 4 || frames[to].first - frames[from].first < HOLD_MS * 0.7) return null
        val mean = FloatArray(rest.size); for (n in from..to) for (i in mean.indices) mean[i] += frames[n].second[i]
        for (i in mean.indices) mean[i] /= (to - from + 1).toFloat()
        return moved(mean, rest)
    }

    fun holds(): List<FloatArray> { val r = rest ?: return emptyList(); return frames.indices.mapNotNull { holdAt(it, r) } }
    /** When the face first held something [test] accepts. */
    fun firstHold(test: (FloatArray) -> Boolean): Long? { val r = rest ?: return null; return frames.indices.firstOrNull { n -> holdAt(n, r)?.let(test) == true }?.let { frames[it].first } }
    fun latest(): FloatArray? = rest?.let { r -> frames.indices.lastOrNull()?.let { holdAt(it, r) } }

    /** The same person's next try, measured from the same relaxed face. */
    fun again() = FaceTake().also { it.relaxed += relaxed }

    companion object { const val HOLD_MS = 350L }
}

internal fun sizeOf(a: FloatArray): Float = sqrt(a.sumOf { it.toDouble() * it }).toFloat()

/**
 * A secret face as a lock. It compares how two faces move away from their own resting looks, so it
 * doesn't matter that no two people rest the same way. It is a game, not security.
 */
class FaceLock(val shape: FloatArray) {
    private val size = sizeOf(shape)

    /** The signals the secret is made of, strongest first. */
    val parts: List<Int> = shape.indices.filter { shape[it] > size * 0.2f }.sortedByDescending { shape[it] }

    /** 1 is the same face. Half-hearted copies score lower, and so do faces with extra movement in them. */
    fun match(moved: FloatArray): Float {
        val s = sizeOf(moved); if (s < 1e-4f) return 0f
        var dot = 0.0; for (i in shape.indices) dot += shape[i] * moved[i]
        val same = (dot / (s * size)).toFloat().coerceIn(0f, 1f)
        return same * (s / (size * ENOUGH)).coerceAtMost(1f)
    }

    fun match(take: FaceTake): Float = take.holds().maxOfOrNull(::match) ?: 0f
    /** When the secret starts in its own recording, with a moment of stillness left in front of it. */
    fun startOf(take: FaceTake): Long? = take.firstHold { match(it) > 0.5f }?.let { it - FaceTake.HOLD_MS }
    fun opens(take: FaceTake) = match(take) >= OPENS

    data class Hint(val signal: Int, val more: Boolean)

    /** The one change that would have helped most. */
    fun hint(take: FaceTake): Hint? {
        val best = take.holds().maxByOrNull(::match) ?: return null
        val gap = shape.indices.maxByOrNull { kotlin.math.abs(shape[it] - best[it]) } ?: return null
        return Hint(gap, shape[gap] > best[gap])
    }

    companion object {
        /**
         * Set from real tries on a phone. Between two people a good copy scored 65%, a weak one 46% and a wrong face 42%.
         * One person copying themselves scored 68 to 80%. So a copy that gets most of the secret right is let in.
         */
        const val OPENS = 0.60f
        private const val ENOUGH = 0.5f                // half the owner's movement is a full-size copy
        private const val FAINT = 0.25f

        /** null when the face barely moved. */
        fun of(take: FaceTake): FaceLock? = take.holds().maxByOrNull(::sizeOf)?.takeIf { sizeOf(it) >= FAINT }?.let(::FaceLock)
    }
}
