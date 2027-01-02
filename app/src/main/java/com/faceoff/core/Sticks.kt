package com.faceoff.core

import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * One hand in one picture. [x] and [y] are the middle of the palm and [size] is the length of the palm, all in picture
 * heights and mirrored, so the player's left is on the left. [spread] is how far the fingertips are from the wrist,
 * counted in palms: under 1 for a fist, near 2 for a flat hand. [pinch] is the distance between the thumb tip and the
 * index tip in palms, so it is small when they pinch together. [points] are the 21 mirrored joints as x,y pairs in the
 * picture, when a screen wants to draw them.
 */
class Hand(val x: Float, val y: Float, val size: Float, val spread: Float, val pinch: Float = 1f, val points: FloatArray? = null)

private const val WRIST = 0
private val KNUCKLES = intArrayOf(5, 9, 13, 17)
private val TIPS = intArrayOf(8, 12, 16, 20)

/** [points] are 21 mirrored x,y pairs from the picture. [world] are the same joints as x,y,z in metres, which still work when the hand points at the camera. */
fun handOf(points: FloatArray, world: FloatArray, aspect: Float): Hand? {
    if (points.size < 42 || world.size < 63) return null
    fun far(a: Int, b: Int) = hypot((points[a * 2] - points[b * 2]) * aspect, points[a * 2 + 1] - points[b * 2 + 1])
    fun deep(a: Int, b: Int): Float { var s = 0f; for (k in 0..2) { val d = world[a * 3 + k] - world[b * 3 + k]; s += d * d }; return sqrt(s) }
    // A hand that leans towards the camera looks short but not narrow.
    val size = maxOf(far(WRIST, 9), far(5, 17) * 1.4f)
    if (size < 0.01f) return null
    var x = points[0]; var y = points[1]
    for (k in KNUCKLES) { x += points[k * 2]; y += points[k * 2 + 1] }
    var spread = 0f
    for (i in 0..3) { val palm = deep(KNUCKLES[i], WRIST); if (palm < 1e-4f) return null; spread += deep(TIPS[i], WRIST) / palm / 4 }
    // The thumb tip (4) and index tip (8) are in the world points, which keep their lengths when a hand points at the phone.
    val palm = deep(WRIST, 9)
    val pinch = if (palm > 1e-4f && (deep(4, 8) > 1e-4f || world[4 * 3] != 0f || world[4 * 3 + 1] != 0f || world[8 * 3] != 0f || world[8 * 3 + 1] != 0f)) deep(4, 8) / palm else 1f
    return Hand(x / 5 * aspect, y / 5, size, spread, pinch, points.copyOf())
}

enum class Side { LEFT, RIGHT }

/**
 * Two joysticks in the air. Close a fist to grab one, move it to push it, open the hand to let go. The middle is wherever
 * the fist closed. Pictures arrive on one thread and the finger asks on another, so everything takes turns.
 */
class Sticks {
    private class Lane {
        var at: Hand? = null; var seenAt = NEVER
        var held = false; var mustOpen = false; private var votes = 0
        private var midX = 0f; private var midY = 0f; private var unit = 1f; private var grabbedAt = 0L
        private var fx = OneEuro(); private var fy = OneEuro()
        var x = 0f; var y = 0f

        fun see(t: Long, h: Hand, reach: Float) {
            at = h; seenAt = t
            // Two pictures in a row have to agree, so one bad one changes nothing.
            val wantsChange = if (held || mustOpen) h.spread > OPEN else h.spread < SHUT
            votes = if (wantsChange) votes + 1 else 0
            if (votes >= 2) { votes = 0; if (mustOpen) mustOpen = false else if (held) drop() else grab(t, h) }
            if (held) push(t, h, reach)
        }
        private fun grab(t: Long, h: Hand) { held = true; grabbedAt = t; unit = h.size; fx = OneEuro(); fy = OneEuro(); midX = h.x / unit; midY = h.y / unit }
        private fun push(t: Long, h: Hand, reach: Float) {
            val px = fx.filter(t, (h.x / unit).toDouble()).toFloat(); val py = fy.filter(t, (h.y / unit).toDouble()).toFloat()
            // The palm still shifts while the fingers close.
            if (t - grabbedAt < SETTLE_MS) { midX = px; midY = py }
            val dx = (px - midX) / reach; val dy = (py - midY) / reach; val far = hypot(dx, dy)
            if (far <= DEAD) { x = 0f; y = 0f; return }
            // Past the edge the middle comes along, so turning back works at once.
            if (far > 1f) { midX = px - dx / far * reach; midY = py - dy / far * reach }
            val out = (far.coerceAtMost(1f) - DEAD) / (1f - DEAD)
            x = dx / far * out; y = dy / far * out
        }
        fun drop() { held = false; x = 0f; y = 0f }
        fun gone() { drop(); at = null; seenAt = NEVER; mustOpen = false; votes = 0 }
    }

    private val lanes = listOf(Lane(), Lane())
    private var lastAt = NEVER
    /** How many palms a full push takes. */
    @Volatile var reach = reachOf(Firm.NORMAL)

    @Synchronized fun push(t: Long, aspect: Float, hands: List<Hand>) {
        lastAt = t
        for (l in lanes) if (t - l.seenAt > LOST_MS) l.gone()
        val seen = ArrayList<Hand>()
        for (h in hands.sortedByDescending { it.size }) if (seen.none { hypot(it.x - h.x, it.y - h.y) < it.size * 0.5f } && seen.size < 2) seen += h
        seen.sortBy { it.x }
        val (l, r) = lanes
        when (seen.size) {
            1 -> {
                val h = seen[0]
                val own = lanes.filter { it.held && far(it, h) < h.size * 2.5f }.minByOrNull { far(it, h) } ?: if (h.x < aspect / 2) l else r
                own.see(t, h, reach)
            }
            2 -> {
                val (a, b) = seen
                // Whoever holds a stick keeps it, even with crossed arms.
                val swapped = (l.held || r.held) && cost(l, b) + cost(r, a) < cost(l, a) + cost(r, b)
                l.see(t, if (swapped) b else a, reach); r.see(t, if (swapped) a else b, reach)
            }
        }
    }
    private fun far(l: Lane, h: Hand) = l.at?.let { hypot(it.x - h.x, it.y - h.y) } ?: Float.MAX_VALUE
    private fun cost(l: Lane, h: Hand) = if (l.held) far(l, h) else 0f

    /** How far a stick is pushed, from -1 to 1 each way and never outside the circle. Null when nobody holds it, or the pictures stopped. */
    @Synchronized fun hold(side: Side, now: Long): Pair<Float, Float>? = lanes[side.ordinal].let { if (it.held && now - lastAt <= STALE_MS) it.x to it.y else null }
    @Synchronized fun sees(side: Side, now: Long) = lanes[side.ordinal].at != null && now - lastAt <= STALE_MS

    /** Somebody touched the screen. Both hands have to open before they can grab again. */
    @Synchronized fun letGo() { for (l in lanes) if (l.held) { l.drop(); l.mustOpen = true } }
    @Synchronized fun reset() { lanes.forEach { it.gone() }; lastAt = NEVER }

    companion object {
        const val SHUT = 1.2f; const val OPEN = 1.45f
        const val LOST_MS = 200L; const val STALE_MS = 400L
        private const val SETTLE_MS = 100L; private const val DEAD = 0.12f; private const val NEVER = -100_000L
        fun reachOf(f: Firm) = when (f) { Firm.EASY -> 0.5f; Firm.NORMAL -> 0.7f; Firm.FIRM -> 1f }
    }
}
