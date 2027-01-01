package com.faceoff.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.faceoff.core.LaneLog
import com.faceoff.core.Rewind
import com.faceoff.core.Sample
import com.faceoff.game.at
import com.faceoff.replay.TOUCH_NAME

/** The player's own movement around one hurdle: when it began and finished, when each setting jumped, and the line. */
class CurvePainter(private val art: Art) {
    fun DrawScope.curve(lane: LaneLog, r: Rewind, t: Long, at: Offset, area: Size, text: Float) {
        val signal = lane.signal
        val from = r.from; val to = r.to
        val top = at.y + text * 3.1f; val floor = at.y + area.height - text * 1.5f
        fun x(ms: Long) = at.x + (ms - from).toFloat() / (to - from) * area.width
        fun y(v: Float) = floor - v.coerceIn(0f, 1.15f) / 1.15f * (floor - top)
        val thin = text * 0.14f
        val color = Paints.lane(r.lane)

        // The jump window and the line that ends it
        drawRect(color.copy(alpha = 0.22f), Offset(x(r.hurdle.appears), top), Size(x(r.hurdle.deadline) - x(r.hurdle.appears), floor - top))
        drawLine(Paints.Ink, Offset(x(r.hurdle.deadline), top - text * 0.2f), Offset(x(r.hurdle.deadline), floor), thin * 1.4f)
        drawLine(Paints.Ink, Offset(at.x, floor), Offset(at.x + area.width, floor), thin, StrokeCap.Round)
        with(art) { note("jump window", (x(r.hurdle.appears) + x(r.hurdle.deadline)) / 2, floor + text * 1.15f, text * 0.86f, Paints.Ink, Align.CENTER) }

        // Each setting's threshold
        val dash = PathEffect.dashPathEffect(floatArrayOf(text * 0.6f, text * 0.45f))
        drawLine(Paints.Vermilion, Offset(at.x, y(r.current.on)), Offset(at.x + area.width, y(r.current.on)), thin, pathEffect = dash)
        if (r.ghostJump != null) drawLine(GREEN, Offset(at.x, y(r.tuned.on)), Offset(at.x + area.width, y(r.tuned.on)), thin, pathEffect = dash)

        // The whole curve faintly, then the part already played
        val all = Path(); val done = Path(); var first = true
        for (s in signal) {
            if (s.t < from - 50 || s.t > to) continue
            val px = x(s.t).coerceAtLeast(at.x)
            if (first) { all.moveTo(px, y(s.v)); done.moveTo(px, y(s.v)); first = false }
            else { all.lineTo(px, y(s.v)); if (s.t <= t) done.lineTo(px, y(s.v)) }
        }
        drawPath(all, Paints.Ink.copy(alpha = 0.25f), style = Stroke(thin * 1.6f, join = StrokeJoin.Round))
        drawPath(done, Paints.Ink, style = Stroke(text * 0.36f, cap = StrokeCap.Round, join = StrokeJoin.Round))

        fun flag(ms: Long, label: String, color: Color, row: Int) {
            if (t < ms) return
            val px = x(ms); val ly = at.y + text * (1.0f + row * 1.25f)
            drawLine(color, Offset(px, ly + text * 0.3f), Offset(px, floor), thin * 1.6f)
            drawCircle(Paints.Ink, text * 0.48f, Offset(px, y(signal.at(ms)))); drawCircle(color, text * 0.34f, Offset(px, y(signal.at(ms))))
            val w = art.width(label, text, art.body)
            val lx = px.coerceIn(at.x + w / 2 + text * 0.5f, at.x + area.width - w / 2 - text * 0.5f)
            drawRoundRect(color, Offset(lx - w / 2 - text * 0.45f, ly - text * 0.92f), Size(w + text * 0.9f, text * 1.24f), androidx.compose.ui.geometry.CornerRadius(text * 0.25f))
            with(art) { note(label, lx, ly, text, Paints.Milk, Align.CENTER) }
        }
        r.onset?.let { if (it in from..t) { drawCircle(Paints.Ink, text * 0.48f, Offset(x(it), y(signal.at(it)))); drawCircle(Paints.Milk, text * 0.3f, Offset(x(it), y(signal.at(it))))
            with(art) { note("you moved", x(it), y(signal.at(it)) - text * 0.8f, text * 0.9f, Paints.Ink, Align.CENTER, Paints.Milk) } } }
        // Early-fire made visible: the ghost's jump comes before this dot. A tap's rise is rounded off by us, so it has no finish of its own.
        r.finished?.takeIf { it in from..t && lane.input != TOUCH_NAME }?.let {
            val c = Offset(x(it), y(signal.at(it))); val label = "you finished moving"
            drawCircle(Paints.Ink, text * 0.48f, c); drawCircle(Paints.Marigold, text * 0.3f, c)
            val lx = (c.x + text * 0.9f).coerceAtMost(at.x + area.width - art.width(label, text * 0.9f, art.body))
            with(art) { note(label, lx, c.y + text * 1.5f, text * 0.9f, Paints.Ink, Align.LEFT, Paints.Milk) }
        }
        r.ghostJump?.let { flag(it, "ghost jumps", GREEN, 0) }
        r.jump?.let { j -> flag(j, if (j > r.hurdle.deadline) "you jumped, ${j - r.hurdle.deadline} ms late" else "you jumped", Paints.Vermilion, 1) }
        val head = x(t.coerceIn(from, to))
        drawLine(Paints.Ink, Offset(head, top), Offset(head, floor), thin * 0.8f)
    }
    private companion object { val GREEN = Color(0xFF2C7A22) }
}
