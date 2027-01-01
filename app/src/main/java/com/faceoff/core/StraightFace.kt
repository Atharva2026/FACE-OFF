package com.faceoff.core

private const val SMILE_LEFT = 44
private const val SMILE_RIGHT = 45

/** How much this face smiles, 0..1, before we know how it looks at rest. */
fun smileOf(x: FloatArray): Float = (x[SMILE_LEFT] + x[SMILE_RIGHT]) / 2

/**
 * The referee for the don't-laugh game. It learns one person's own straight face, then says when they smile.
 * Some people look a little smiley at rest, so only the change counts.
 */
class StraightFace {
    private var sum = 0f; private var n = 0
    private var since = -1L
    private var smooth = 0f
    val rest: Float get() = if (n == 0) 0f else sum / n

    fun relax(x: FloatArray) { sum += smileOf(x); n++ }

    /** 1 is a smile. */
    fun level(x: FloatArray): Float = ((smileOf(x) - rest) / ROOM).coerceIn(0f, 1.5f)

    /** The level for the bar on screen, steadied. */
    val shown: Float get() = smooth

    /** Before the game: how close this face already is to a smile. */
    fun watch(x: FloatArray) { smooth += (smileOf(x) / ALREADY - smooth) * 0.45f }

    /** True once the smile has lasted. A twitch or one bad frame is not a laugh. */
    fun push(t: Long, x: FloatArray): Boolean {
        val l = level(x); smooth += (l - smooth) * 0.45f
        if (l < 1f) { since = -1; return false }
        if (since < 0) since = t
        return t - since >= HOLD_MS
    }

    companion object {
        /** A smile this much above the resting face counts. */
        const val ROOM = 0.35f
        const val HOLD_MS = 200L
        /** Above this, somebody is already smiling before the game starts. */
        const val ALREADY = 0.35f
    }
}
