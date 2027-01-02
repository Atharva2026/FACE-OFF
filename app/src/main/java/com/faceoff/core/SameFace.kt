package com.faceoff.core

/** Compares the face somebody is pulling now with faces in photos. It compares expressions, never who the person is. */
object SameFace {
    /** What a face is doing, apart from how it rests. Where the eyes look is left out. */
    fun look(x: FloatArray, rest: FloatArray) = FloatArray(x.size) { if (it == 0 || it in GAZE) 0f else x[it] - rest[it] }

    /**
     * A photo has no resting face next to it, so the calmest quarter of all the photos stands in for one.
     * It is kept small: in an album full of smiles, a smile must still count as a smile.
     */
    fun usual(all: List<FloatArray>): FloatArray {
        if (all.isEmpty()) return FloatArray(52)
        return FloatArray(all[0].size) { i -> all.map { it[i] }.sorted()[all.size / 4].coerceAtMost(0.15f) }
    }

    /** 1 is the same expression. Two calm faces are alike too. */
    fun alike(a: FloatArray, b: FloatArray): Float {
        val gap = FloatArray(a.size) { a[it] - b[it] }
        return (1f - sizeOf(gap) / (sizeOf(a) + sizeOf(b) + 0.3f)).coerceIn(0f, 1f)
    }
}

/** Keeps showing one photo until another has been clearly better for a moment. */
class SteadyPick {
    private var now = -1; private var count = 0; private var since = -1L
    fun push(t: Long, scores: FloatArray): Int? {
        if (scores.isEmpty()) { now = -1; count = 0; return null }
        val best = scores.indices.maxBy { scores[it] }
        if (now < 0 || count != scores.size) { now = best; count = scores.size; since = -1; return now }
        if (best == now || scores[best] < scores[now] + 0.04f) since = -1
        else if (since < 0) since = t
        else if (t - since >= 250) { now = best; since = -1 }
        return now
    }
}
