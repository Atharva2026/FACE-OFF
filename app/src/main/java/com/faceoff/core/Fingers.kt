package com.faceoff.core

import kotlin.math.hypot
import kotlin.math.roundToInt

/** A finger that should be down at [x],[y]. It first lands at [fromX],[fromY], the middle of a joystick. */
class Want(val key: String, val fromX: Float, val fromY: Float, val x: Float, val y: Float)

/** A short part of one finger's touch. When there is [more], the finger stays down after it. */
class Piece(val key: String, val x0: Int, val y0: Int, val x1: Int, val y1: Int, val startMs: Long, val ms: Long, val fresh: Boolean, val more: Boolean)

/**
 * Cuts long touches into short pieces that Android joins up again. Android is strict, and drops everything when a rule is
 * broken: each finger that is down must go on from the very start of the next piece and from exactly the same spot, and a
 * new finger may only come down after that start. Whole pixels keep the spots exact.
 */
class Fingers {
    private val down = LinkedHashMap<String, Pair<Int, Int>>()
    val idle get() = down.isEmpty()

    fun next(wants: List<Want>): List<Piece> {
        val asked = wants.associateBy { it.key }; val out = ArrayList<Piece>(); val late = if (down.isEmpty()) 0L else LATE_MS
        val before = down.toMap()
        for ((key, at) in before) {
            val w = asked[key]; val to = if (w == null) at else px(w.x) to px(w.y)
            out += Piece(key, at.first, at.second, to.first, to.second, 0, PIECE_MS, fresh = false, more = w != null)
            if (w == null) down.remove(key) else down[key] = to
        }
        for (w in asked.values) if (w.key !in before) {
            out += Piece(w.key, px(w.fromX), px(w.fromY), px(w.x), px(w.y), late, PIECE_MS - late, fresh = true, more = true)
            down[w.key] = px(w.x) to px(w.y)
        }
        return out
    }
    /** Android lifted every finger by itself. */
    fun dropped() = down.clear()
    private fun px(v: Float) = v.roundToInt().coerceAtLeast(0)

    companion object { const val PIECE_MS = 24L; private const val LATE_MS = 4L }
}

/** Where to move [box], so that none of the [spots] is under it. Null when it can stay, or there is no room anywhere. */
fun clearOf(box: Area, spots: List<Pair<Float, Float>>, w: Float, h: Float, gap: Float): Pair<Float, Float>? {
    val bw = box.right - box.left; val bh = box.bottom - box.top
    fun free(x: Float, y: Float) = spots.none { (sx, sy) -> sx in x - gap..x + bw + gap && sy in y - gap..y + bh + gap }
    if (free(box.left, box.top)) return null
    val tries = (0..12).flatMap { i -> (0..8).map { j -> (w - bw).coerceAtLeast(0f) * i / 12 to (h - bh).coerceAtLeast(0f) * j / 8 } }
    return tries.filter { (x, y) -> free(x, y) }.minByOrNull { (x, y) -> hypot(x - box.left, y - box.top) }
}
