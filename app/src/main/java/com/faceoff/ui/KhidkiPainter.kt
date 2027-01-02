package com.faceoff.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import com.faceoff.core.Act
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A painted window in a wall. [open] runs from 0, shut, to 1. Shut means the camera is off. [flash], 1 fading to 0, lights
 * the frame when [act] is sent. [inside] paints whoever is looking out.
 */
fun DrawScope.khidki(into: Rect, open: Float, act: Act = Act.NONE, flash: Float = 0f, inside: DrawScope.(Rect) -> Unit) {
    val u = minOf(into.width / 92f, into.height / 100f); val ink = Stroke(2.2f * u, join = StrokeJoin.Round)
    val w = 92f * u; val h = 100f * u; val x = into.center.x - w / 2; val y = into.center.y - h / 2
    val frame = Rect(x + 14f * u, y + 3f * u, x + w - 14f * u, y + h - 11f * u)
    val hole = Rect(frame.left + 7f * u, frame.top + 7f * u, frame.right - 7f * u, frame.bottom - 6f * u)
    val lit = flash.coerceIn(0f, 1f)
    if (lit > 0f) drawRect(Paints.Marigold.copy(alpha = lit), Offset(frame.left - 5f * u, frame.top - 3f * u), Size(frame.width + 10f * u, frame.height + 6f * u))
    drawRect(lerp(Paints.Cobalt, Paints.Marigold, lit), frame.topLeft, frame.size); drawRect(Paints.Ink, frame.topLeft, frame.size, style = ink)
    for (cx in listOf(frame.left + 3.6f * u, frame.right - 3.6f * u)) for (i in 0..3) drawCircle(Paints.Milk, 1.3f * u, Offset(cx, frame.top + (14f + i * 18f) * u))
    drawRect(Paints.Night, hole.topLeft, hole.size)
    if (open > 0.02f) clipRect(hole.left, hole.top, hole.right, hole.bottom) { inside(hole) }
    drawRect(Paints.Ink, hole.topLeft, hole.size, style = ink)
    for (side in listOf(-1f, 1f)) shutter(if (side < 0) hole.left else hole.right, hole, -side, open, u, ink)
    val sill = Rect(x + 8f * u, y + h - 12f * u, x + w - 8f * u, y + h - 2f * u)
    drawRect(Paints.Marigold, sill.topLeft, sill.size); drawRect(Paints.Ink, sill.topLeft, sill.size, style = ink)
    for (k in listOf(0.14f, 0.5f, 0.86f)) lotus(Offset(sill.left + sill.width * k, sill.center.y), 4.2f * u, if (k == 0.5f) Paints.Peacock else Paints.Rani, Paints.Milk)
    if (lit > 0f) arrow(act, hole.center, 17f * u, Paints.Marigold, u * 3f)
}

/** One wooden leaf on its hinge. It swings out past the frame, and its far edge grows as it comes towards you. */
private fun DrawScope.shutter(hinge: Float, hole: Rect, inward: Float, open: Float, u: Float, ink: Stroke) {
    val turn = open.coerceIn(0f, 1f) * 115f / 180f * PI.toFloat(); val wide = hole.width / 2
    val edge = hinge + inward * wide * cos(turn); val grow = sin(turn) * 3.5f * u
    fun at(k: Float, v: Float): Offset { val g = grow * k; return Offset(hinge + (edge - hinge) * k, hole.top - g + (hole.height + g * 2) * v) }
    fun quad(k0: Float, v0: Float, k1: Float, v1: Float) = Path().apply { at(k0, v0).let { moveTo(it.x, it.y) }; for ((k, v) in listOf(k1 to v0, k1 to v1, k0 to v1)) at(k, v).let { lineTo(it.x, it.y) }; close() }
    val leaf = quad(0f, 0f, 1f, 1f); val shade = lerp(Paints.Vermilion, Paints.Ink, 0.22f * sin(turn))
    drawPath(leaf, shade)
    for (i in 0..4) drawPath(quad(0.2f, 0.09f + i * 0.175f, 0.8f, 0.19f + i * 0.175f), lerp(shade, Paints.Ink, 0.38f))
    drawPath(leaf, Paints.Ink, style = ink)
}

/** An arrow for a swipe, a double arrowhead for a scroll, rings for a tap, a dotted disc for a button, and the signs people know for Back, Home and recent apps. */
fun DrawScope.arrow(act: Act, at: Offset, r: Float, color: Color, outline: Float) {
    if (act == Act.NONE) return
    if (act == Act.TAP || act == Act.DOUBLE) {
        for (k in if (act == Act.DOUBLE) listOf(1f, 0.5f) else listOf(0.62f)) { drawCircle(Paints.Ink, r * k, at, style = Stroke(r * 0.2f + outline * 2)); drawCircle(color, r * k, at, style = Stroke(r * 0.2f)) }
        return
    }
    if (act.button > 0) {
        drawCircle(Paints.Ink, r + outline, at); drawCircle(color, r, at)
        for (i in 0 until act.button) { val x = (i - (act.button - 1) / 2f) * r * 0.55f; drawCircle(Paints.Milk, r * 0.2f, at + Offset(x, 0f)) }
        return
    }
    if (act.phone) {
        fun shape(vararg p: Pair<Float, Float>) = Path().apply { p.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(at.x + x * r, at.y + y * r) else lineTo(at.x + x * r, at.y + y * r) }; close() }
        val d = if (act == Act.SCROLL_UP) -1f else 1f
        val parts = when (act) {
            Act.BACK -> listOf(shape(-0.9f to 0f, 0.65f to -0.9f, 0.65f to 0.9f))
            Act.HOME -> listOf(shape(0f to -0.95f, 1f to -0.05f, 0.68f to -0.05f, 0.68f to 0.85f, -0.68f to 0.85f, -0.68f to -0.05f, -1f to -0.05f))
            Act.RECENTS -> listOf(shape(-0.3f to -0.9f, 0.9f to -0.9f, 0.9f to 0.3f, -0.3f to 0.3f), shape(-0.9f to -0.3f, 0.3f to -0.3f, 0.3f to 0.9f, -0.9f to 0.9f))
            else -> listOf(-0.9f, 0f).map { y -> shape(-0.9f to y * d, 0.9f to y * d, 0f to (y + 0.9f) * d) }
        }
        for (p in parts) { drawPath(p, Paints.Ink, style = Stroke(outline * 2, join = StrokeJoin.Round)); drawPath(p, color) }
        return
    }
    val turn = when (act) { Act.LEFT -> 180f; Act.UP -> -90f; Act.DOWN -> 90f; else -> 0f }
    translate(at.x, at.y) { rotate(turn, Offset.Zero) {
        val p = Path().apply { moveTo(r, 0f); lineTo(0f, -r * 0.85f); lineTo(0f, -r * 0.34f); lineTo(-r, -r * 0.34f); lineTo(-r, r * 0.34f); lineTo(0f, r * 0.34f); lineTo(0f, r * 0.85f); close() }
        drawPath(p, Paints.Ink, style = Stroke(outline * 2, join = StrokeJoin.Round, cap = StrokeCap.Round)); drawPath(p, color)
    } }
}
