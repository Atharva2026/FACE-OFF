package com.faceoff.core

import kotlin.math.abs
import kotlin.math.hypot

/** What a hand can do without touching the phone. Each one is sent to the other app as an [Act]. */
enum class HandMove(val say: String, val short: String, val act: Act) {
    SWIPE_LEFT("Swipe left", "Left", Act.LEFT),
    SWIPE_RIGHT("Swipe right", "Right", Act.RIGHT),
    SWIPE_UP("Swipe up", "Up", Act.UP),
    SWIPE_DOWN("Swipe down", "Down", Act.DOWN),
    PINCH("Pinch", "Pinch", Act.TAP),
}

/**
 * Turns one hand's movement into one swipe, or a pinch into a tap. Distances are counted in palm lengths, so how far
 * the phone is doesn't matter. A swipe is measured from where the hand rested, fires once, and only arms again after
 * the hand slows or comes back. Pictures arrive on one thread and the screen asks on another, so everything takes turns.
 */
class HandMoves {
    /** How many palm lengths a swipe takes. Larger is less sensitive. */
    @Volatile var reach = 1f

    private var lastT = NEVER
    private var sx = 0f; private var sy = 0f; private var smooth = false
    private var px = 0f; private var py = 0f; private var prev = false
    private var originX = 0f; private var originY = 0f; private var originAt = 0L; private var haveOrigin = false
    private var armed = true; private var lastMoveAt = NEVER; private var originWait = 0L
    private var slowFrames = 0
    private var pinchDown = false; private var pinchVotes = 0; private var lastPinchAt = NEVER

    /** [aspect] is the picture's width over its height. Returns the gesture that just happened, if any. */
    @Synchronized fun push(t: Long, aspect: Float, hands: List<Hand>): HandMove? {
        if (lastT != NEVER && t - lastT > LOST_MS) clear(t)
        lastT = t
        val h = hands.filter { it.size >= MIN_SIZE }.maxByOrNull { it.size }
        if (h == null) { clear(t); return null }
        val size = h.size.coerceAtLeast(MIN_SIZE)

        // OneEuro would smooth the pause after a swipe too slowly; a light exponential smooth is enough for jitter.
        if (!smooth) { sx = h.x; sy = h.y; smooth = true } else { sx += (h.x - sx) * 0.6f; sy += (h.y - sy) * 0.6f }

        val perFrame = if (prev) hypot(sx - px, sy - py) / size else Float.MAX_VALUE
        px = sx; py = sy; prev = true
        if (perFrame < SLOW_PER_FRAME) slowFrames++ else slowFrames = 0

        // ---- pinch: thumb and index together ----
        val closing = h.pinch < PINCH_ON
        val opening = h.pinch > PINCH_OFF
        val wantPinch = when { closing -> true; opening -> false; else -> pinchDown }
        if (wantPinch != pinchDown) {
            pinchVotes++
            if (pinchVotes >= 2) {
                pinchDown = wantPinch; pinchVotes = 0
                if (pinchDown) {
                    clearSwipe()
                    if (t - lastPinchAt >= PINCH_GAP && h.spread > Sticks.SHUT) {
                        lastPinchAt = t
                        return HandMove.PINCH
                    }
                } else {
                    // The hand is back open. Start a fresh swipe from where it is now.
                    clearSwipe(); originWait = t + SETTLE_MS
                }
            }
        } else pinchVotes = 0
        if (pinchDown) { clearSwipe(); return null }

        // ---- swipe ----
        if (!haveOrigin) {
            if (t < originWait) return null
            originX = sx; originY = sy; originAt = t; haveOrigin = true; armed = true
            return null
        }
        val dx = (sx - originX) / size; val dy = (sy - originY) / size
        val dist = hypot(dx, dy)
        val limit = SWIPE_PALMS * reach
        val since = t - originAt
        if (armed) {
            if (dist >= limit && since >= MIN_SWIPE_MS && t - lastMoveAt >= LOCK_MS) {
                val move = if (abs(dx) >= abs(dy)) {
                    if (dx < 0f) HandMove.SWIPE_LEFT else HandMove.SWIPE_RIGHT
                } else {
                    if (dy < 0f) HandMove.SWIPE_UP else HandMove.SWIPE_DOWN
                }
                lastMoveAt = t; armed = false; slowFrames = 0
                return move
            }
            // Small, slow drifts (a tired arm, a shaking hand) move the starting point along. A hand that drifts for a
            // long time without a quick swipe just has a new rest, so it never adds up into a swipe by accident.
            if (slowFrames >= 6 || since > REST_MS) {
                originX = sx; originY = sy; originAt = t
            } else if (dist < limit * 0.35f) {
                originX += (sx - originX) * 0.12f; originY += (sy - originY) * 0.12f
            }
        } else if (t - lastMoveAt >= LOCK_MS && (slowFrames >= 2 || dist < limit * 0.5f)) {
            originX = sx; originY = sy; originAt = t; armed = true
        }
        return null
    }

    /** True while the fingers are pinched together, for the practice screen. */
    @Synchronized fun pinching(): Boolean = pinchDown

    @Synchronized fun reset() { lastT = NEVER; pinchDown = false; pinchVotes = 0; lastPinchAt = NEVER; originWait = 0L; clearTrack() }

    private fun clear(t: Long) { pinchDown = false; pinchVotes = 0; originWait = t + SETTLE_MS; clearTrack() }
    private fun clearTrack() { smooth = false; prev = false; slowFrames = 0; clearSwipe() }
    private fun clearSwipe() { haveOrigin = false; armed = true; originAt = 0L; lastMoveAt = NEVER }

    companion object {
        /** A fist is about 0.10 of the picture and a hand near the phone 0.35; anything smaller is noise. */
        const val MIN_SIZE = 0.04f
        const val SWIPE_PALMS = 0.75f
        const val PINCH_ON = 0.38f
        const val PINCH_OFF = 0.60f
        const val LOCK_MS = 220L
        const val PINCH_GAP = 280L
        const val LOST_MS = 320L
        private const val MIN_SWIPE_MS = 40L
        private const val SETTLE_MS = 120L
        private const val REST_MS = 700L
        private const val SLOW_PER_FRAME = 0.07f
        private const val NEVER = -100_000L

        fun reachOf(f: Firm) = when (f) { Firm.EASY -> 0.75f; Firm.NORMAL -> 1f; Firm.FIRM -> 1.3f }
    }
}
