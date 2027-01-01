package com.faceoff.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import com.faceoff.input.SeatFace
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * The player as a painted mask that moves with them. It replaces a camera preview, so nobody's
 * picture is ever on screen.
 */
class MaskPainter {
    private val p = Path()
    private var ox = 0f; private var oy = 0f; private var k = 1f
    private lateinit var f: SeatFace

    private fun pt(i: Int) = Offset(ox + f.points[i * 2] * f.aspect * k, oy + f.points[i * 2 + 1] * k)

    private fun shape(ids: IntArray): Path {
        p.rewind()
        for ((n, i) in ids.withIndex()) { val q = pt(i); if (n == 0) p.moveTo(q.x, q.y) else p.lineTo(q.x, q.y) }
        p.close(); return p
    }

    /** glow: the live signal. The crown of petals opens with it. */
    fun DrawScope.mask(face: SeatFace, into: Rect, color: Color, glow: Float) {
        if (face.points.size < 478 * 2) return
        f = face
        var x0 = 9f; var x1 = -9f; var y0 = 9f; var y1 = -9f
        for (i in OVAL) { val x = face.points[i * 2] * face.aspect; val y = face.points[i * 2 + 1]; x0 = minOf(x0, x); x1 = maxOf(x1, x); y0 = minOf(y0, y); y1 = maxOf(y1, y) }
        val h = (y1 - y0).coerceAtLeast(0.02f); val w = (x1 - x0).coerceAtLeast(0.02f)
        k = minOf(into.height * 0.74f / h, into.width * 0.62f / w)
        ox = into.center.x - (x0 + x1) / 2 * k; oy = into.center.y + into.height * 0.07f - (y0 + y1) / 2 * k
        val u = h * k / 100f                                     // 1% of the mask's height
        val ink = Stroke(u * 2.2f, join = StrokeJoin.Round, cap = StrokeCap.Round)
        val g = glow.coerceIn(0f, 1.2f)

        // Crown of petals along the top of the head
        val mid = Offset((pt(234).x + pt(454).x) / 2, (pt(234).y + pt(454).y) / 2)
        for ((n, i) in CROWN.withIndex()) {
            val q = pt(i); val a = atan2(q.y - mid.y, q.x - mid.x) * 57.2958f + 90f
            translate(q.x, q.y) {
                rotate(a, Offset.Zero) {
                    scaleBy(u * (0.72f + 0.36f * g)) {
                        drawPath(PETAL, if (n % 2 == 0) Paints.Marigold else Paints.Vermilion); drawPath(PETAL, Paints.Ink, style = Stroke(2.4f))
                        drawCircle(Paints.Milk, 2.4f, Offset(0f, -12f))
                    }
                }
            }
        }
        shape(OVAL); drawPath(p, color); drawPath(p, Paints.Ink, style = Stroke(u * 3.2f, join = StrokeJoin.Round))
        // Dots across the forehead
        for (i in FOREHEAD) { val q = pt(i); drawCircle(Paints.Milk, u * 1.7f, q) }
        drawCircle(Paints.Marigold, u * 3f, pt(9)); drawCircle(Paints.Ink, u * 3f, pt(9), style = Stroke(u))
        for (i in intArrayOf(50, 280)) lotus(pt(i), u * 8.5f, lerp(color, Color.White, 0.55f), Paints.Marigold, petals = 6)
        // Nose
        p.rewind(); pt(168).let { p.moveTo(it.x, it.y) }; for (i in intArrayOf(197, 195, 5)) pt(i).let { p.lineTo(it.x, it.y) }
        drawPath(p, lerp(color, Paints.Ink, 0.45f), style = Stroke(u * 1.8f, cap = StrokeCap.Round))
        p.rewind(); for ((n, i) in intArrayOf(98, 97, 2, 326, 327).withIndex()) pt(i).let { if (n == 0) p.moveTo(it.x, it.y) else p.lineTo(it.x, it.y) }
        drawPath(p, Paints.Ink, style = ink)
        // Eyes
        for ((lid, iris, edge) in EYES) {
            shape(lid); drawPath(p, Paints.Milk)
            val c = pt(iris); val open = hypot(pt(lid[4]).x - pt(lid[12]).x, pt(lid[4]).y - pt(lid[12]).y)
            val r = hypot(pt(edge).x - c.x, pt(edge).y - c.y).coerceAtMost(open * 0.62f)
            drawCircle(Paints.Cobalt, r, c); drawCircle(Paints.Ink, r * 0.55f, c)
            shape(lid); drawPath(p, Paints.Ink, style = Stroke(u * 2.6f, join = StrokeJoin.Round))
        }
        for (b in BROWS) { shape(b); drawPath(p, Paints.Ink); drawPath(p, Paints.Ink, style = Stroke(u * 2.4f, join = StrokeJoin.Round)) }
        // Mouth
        shape(LIPS); drawPath(p, Paints.Vermilion); drawPath(p, Paints.Ink, style = ink)
        shape(MOUTH); drawPath(p, Paints.Ink)
    }

    /** Drawn when the seat is empty. */
    fun DrawScope.emptyMask(into: Rect, color: Color) {
        val u = into.height * 0.74f / 100f; val c = Offset(into.center.x, into.center.y + into.height * 0.07f)
        drawOval(color.copy(alpha = 0.35f), Offset(c.x - 36 * u, c.y - 50 * u), androidx.compose.ui.geometry.Size(72 * u, 100 * u))
        drawOval(Paints.Ink, Offset(c.x - 36 * u, c.y - 50 * u), androidx.compose.ui.geometry.Size(72 * u, 100 * u),
            style = Stroke(u * 3, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(u * 7, u * 6))))
    }

    /** How big the face is in the picture, 0..1 of the frame height. Used for "come closer". */
    fun sizeOf(face: SeatFace): Float = if (face.points.size < 478 * 2) 0f else face.points[152 * 2 + 1] - face.points[10 * 2 + 1]

    private companion object {
        val PETAL = path { moveTo(0f, 2f); cubicTo(-9f, -4f, -8f, -18f, 0f, -25f); cubicTo(8f, -18f, 9f, -4f, 0f, 2f); close() }
        val OVAL = intArrayOf(10, 338, 297, 332, 284, 251, 389, 356, 454, 323, 361, 288, 397, 365, 379, 378, 400, 377, 152, 148, 176, 149, 150, 136, 172, 58, 132, 93, 234, 127, 162, 21, 54, 103, 67, 109)
        val CROWN = intArrayOf(162, 21, 54, 103, 67, 109, 10, 338, 297, 332, 284, 251, 389)
        val FOREHEAD = intArrayOf(104, 69, 108, 337, 299, 333)
        val LEFT = intArrayOf(263, 249, 390, 373, 374, 380, 381, 382, 362, 398, 384, 385, 386, 387, 388, 466)
        val RIGHT = intArrayOf(33, 7, 163, 144, 145, 153, 154, 155, 133, 173, 157, 158, 159, 160, 161, 246)
        val EYES = listOf(Triple(LEFT, 473, 474), Triple(RIGHT, 468, 469))
        val BROWS = listOf(intArrayOf(336, 296, 334, 293, 300, 276, 283, 282, 295, 285), intArrayOf(107, 66, 105, 63, 70, 46, 53, 52, 65, 55))
        val LIPS = intArrayOf(61, 146, 91, 181, 84, 17, 314, 405, 321, 375, 291, 409, 270, 269, 267, 0, 37, 39, 40, 185)
        val MOUTH = intArrayOf(78, 95, 88, 178, 87, 14, 317, 402, 318, 324, 308, 415, 310, 311, 312, 13, 82, 81, 80, 191)
    }
}
