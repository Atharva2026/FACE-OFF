package com.faceoff.ui

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import com.faceoff.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Enamel paint, straight from the tin. The ink outline is what holds it all together. */
object Paints {
    val Ink = Color(0xFF26104A)
    val Milk = Color(0xFFFFF4D6)
    val Marigold = Color(0xFFFFB20F)
    val Rani = Color(0xFFE5156B)        // rani pink, player 1
    val Peacock = Color(0xFF00A3A1)     // player 2
    val Vermilion = Color(0xFFE32D1C)
    val Cobalt = Color(0xFF2340B5)
    val Parrot = Color(0xFF4DB33D)
    val Night = Color(0xFF3B1C78)

    fun lane(i: Int) = if (i == 0) Rani else Peacock
    fun laneDark(i: Int) = lerp(lane(i), Ink, 0.45f)
}

enum class Align { LEFT, CENTER, RIGHT }

/** Fonts and brushes. One per thread: the highlight reel paints on its own. */
class Art(context: Context) {
    val display: Typeface = ResourcesCompat.getFont(context, R.font.shrikhand) ?: Typeface.DEFAULT_BOLD
    val body: Typeface = (ResourcesCompat.getFont(context, R.font.baloo2) ?: Typeface.DEFAULT).let {
        if (android.os.Build.VERSION.SDK_INT >= 28) Typeface.create(it, 700, false) else it
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }

    private fun set(p: Paint, size: Float, face: Typeface, align: Align) {
        p.typeface = face; p.textSize = size
        p.textAlign = when (align) { Align.LEFT -> Paint.Align.LEFT; Align.CENTER -> Paint.Align.CENTER; Align.RIGHT -> Paint.Align.RIGHT }
    }

    fun width(text: String, size: Float, face: Typeface = display): Float { set(fill, size, face, Align.LEFT); return fill.measureText(text) }

    /**
     * Signwriter's lettering: a solid block shadow, an ink outline, a flat fill and a lighter top half,
     * the way truck painters do it. y is the baseline.
     */
    fun DrawScope.sign(
        text: String, x: Float, y: Float, size: Float, color: Color,
        shadow: Color = Paints.Ink, align: Align = Align.CENTER, depth: Float = size * 0.09f, shine: Boolean = true,
    ) {
        val c = drawContext.canvas.nativeCanvas
        set(fill, size, display, align); set(line, size, display, align)
        line.strokeWidth = size * 0.13f
        line.color = Paints.Ink.toArgb()
        val steps = (depth / (size * 0.022f).coerceAtLeast(1f)).toInt().coerceIn(1, 6)
        for (i in steps downTo 1) c.drawText(text, x + depth * i / steps, y + depth * i / steps, line)
        if (shadow != Paints.Ink) {
            fill.color = shadow.toArgb()
            for (i in steps downTo 1) c.drawText(text, x + depth * i / steps, y + depth * i / steps, fill)
        }
        c.drawText(text, x, y, line)
        fill.color = color.toArgb()
        c.drawText(text, x, y, fill)
        if (shine) {
            c.save()
            c.clipRect(-1e5f, y - size * 1.2f, 1e5f, y - size * 0.36f)
            fill.color = lerp(color, Color.White, 0.42f).toArgb()
            c.drawText(text, x, y, fill)
            c.restore()
        }
    }

    /** Plain readable text. y is the baseline. */
    fun DrawScope.note(text: String, x: Float, y: Float, size: Float, color: Color, align: Align = Align.LEFT, outline: Color? = null) {
        val c = drawContext.canvas.nativeCanvas
        if (outline != null) { set(line, size, body, align); line.strokeWidth = size * 0.24f; line.color = outline.toArgb(); c.drawText(text, x, y, line) }
        set(fill, size, body, align); fill.color = color.toArgb()
        c.drawText(text, x, y, fill)
    }
}

/** A path built once in its own small units, then scaled when drawn. */
fun path(build: Path.() -> Unit) = Path().apply(build)

private val petal = path { moveTo(0f, 0f); cubicTo(-7f, -6f, -6f, -17f, 0f, -22f); cubicTo(6f, -17f, 7f, -6f, 0f, 0f); close() }

/** The painted lotus. radius is roughly the petal length. */
fun DrawScope.lotus(center: Offset, radius: Float, outer: Color = Paints.Rani, inner: Color = Paints.Marigold, petals: Int = 8, turn: Float = 0f) {
    val k = radius / 22f
    translate(center.x, center.y) {
        scaleBy(k) {
            for (i in 0 until petals) rotate(turn + 360f * i / petals, Offset.Zero) { drawPath(petal, outer); drawPath(petal, Paints.Ink, style = Stroke(1.6f)) }
            for (i in 0 until petals) rotate(turn + 360f * (i + 0.5f) / petals, Offset.Zero) { scaleBy(0.62f) { drawPath(petal, inner); drawPath(petal, Paints.Ink, style = Stroke(1.8f)) } }
            drawCircle(Paints.Milk, 4.4f, Offset.Zero); drawCircle(Paints.Ink, 4.4f, Offset.Zero, style = Stroke(1.5f))
        }
    }
}

inline fun DrawScope.scaleBy(k: Float, block: DrawScope.() -> Unit) {
    drawContext.canvas.save()
    drawContext.canvas.scale(k, k)
    try { block() } finally { drawContext.canvas.restore() }
}

/** Sun rays from a point. One wedge path, turned. */
fun DrawScope.sunburst(center: Offset, a: Color, b: Color, turn: Float, rays: Int = 18) {
    drawRect(a)
    val r = size.width + size.height
    val half = (PI / rays / 2).toFloat()
    val wedge = path { moveTo(0f, 0f); lineTo(r * cos(-half), r * sin(-half)); lineTo(r * cos(half), r * sin(half)); close() }
    clipRect { translate(center.x, center.y) { for (i in 0 until rays) rotate(turn + 360f * i / rays, Offset.Zero) { drawPath(wedge, b) } } }
}

/** The band every truck wears: triangles biting into each other with a bead between. Runs along x, `h` tall. */
fun DrawScope.truckBand(y: Float, h: Float, base: Color = Paints.Vermilion, tooth: Color = Paints.Marigold, bead: Color = Paints.Milk, flip: Boolean = false, from: Float = 0f, to: Float = size.width) {
    drawRect(base, Offset(from, y), Size(to - from, h))
    val n = ((to - from) / (h * 0.95f)).toInt().coerceAtLeast(1)
    val w = (to - from) / n
    val (foot, tip) = if (flip) y to y + h * 0.78f else y + h to y + h * 0.22f
    val teeth = Path()
    for (i in 0 until n) { val x = from + i * w; teeth.moveTo(x, foot); teeth.lineTo(x + w / 2, tip); teeth.lineTo(x + w, foot); teeth.close() }
    drawPath(teeth, tooth)
    for (i in 0 until n) {
        drawCircle(bead, h * 0.13f, Offset(from + (i + 0.5f) * w, if (flip) y + h * 0.26f else y + h * 0.74f))
        drawCircle(bead, h * 0.09f, Offset(from + i * w, if (flip) y + h * 0.72f else y + h * 0.28f))
    }
    val s = (h * 0.1f).coerceAtLeast(2f)
    drawRect(Paints.Ink, Offset(from, y - s / 2), Size(to - from, s)); drawRect(Paints.Ink, Offset(from, y + h - s / 2), Size(to - from, s))
}

/** Hazard stripes for kerbs and planks. */
fun DrawScope.stripes(at: Offset, area: Size, a: Color, b: Color, step: Float, shift: Float = 0f) {
    clipRect(at.x, at.y, at.x + area.width, at.y + area.height) {
        drawRect(a, at, area)
        val p = Path(); var x = at.x - area.height - step * 2 + (shift % (step * 2))
        while (x < at.x + area.width + step) {
            p.moveTo(x, at.y + area.height); p.lineTo(x + area.height, at.y); p.lineTo(x + area.height + step, at.y); p.lineTo(x + step, at.y + area.height); p.close()
            x += step * 2
        }
        drawPath(p, b)
    }
}
