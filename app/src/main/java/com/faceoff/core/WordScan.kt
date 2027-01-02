package com.faceoff.core

/**
 * Lights one word after another and works out which one a movement was meant for. Plain logic with the
 * time passed in, so it can be tested without a phone.
 */
class WordScan(private val count: Int, stepMs: Long) {
    var stepMs = stepMs; private set
    private var startedAt = 0L
    private var heldAt: Long? = null                 // the clock stands still from here
    private var chosen = false

    private fun clock(t: Long) = (heldAt ?: t) - startedAt
    private fun index(ms: Long) = (Math.floorDiv(ms, stepMs) % count).toInt()

    fun restart(t: Long) { startedAt = t; heldAt = null; chosen = false }
    fun pause(t: Long) { if (heldAt == null) heldAt = t }
    fun resume(t: Long) { if (chosen) return; heldAt?.let { startedAt += t - it }; heldAt = null }

    /** The lit word. After a pick it stays on that word until [restart]. */
    fun at(t: Long): Int = index(clock(t).coerceAtLeast(0))

    /** How far through its turn the lit word is, 0 to 1. */
    fun progress(t: Long): Float = Math.floorMod(clock(t).coerceAtLeast(0), stepMs) / stepMs.toFloat()

    /** How often every word has had its turn. */
    fun rounds(t: Long): Int = (clock(t).coerceAtLeast(0) / stepMs / count).toInt()

    /** The word this movement means, or null when it can't mean one. */
    fun pick(t: Long): Int? {
        if (heldAt != null) return null
        val meant = clock(t) - REACTION_MS
        if (meant < 0) return null
        chosen = true; heldAt = startedAt + meant
        return index(meant)
    }

    fun speed(ms: Long, t: Long) {
        val lit = clock(t) / stepMs; val into = clock(t) % stepMs
        stepMs = ms; startedAt = (heldAt ?: t) - lit * ms - into.coerceAtMost(ms - 1)
    }

    companion object {
        /** About the fastest a person can answer a light. */
        const val REACTION_MS = 250L
    }
}
