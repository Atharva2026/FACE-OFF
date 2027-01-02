package com.faceoff.ui

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.faceoff.core.MoveCard
import com.faceoff.extras.Swarm
import com.faceoff.game.Card

/** A bank card's shape, so it fits a wallet or a lanyard. */
const val CARD_SHAPE = 1.586f

/** The side people read: what to watch for, and a painted face doing it. */
fun DrawScope.cardFront(card: MoveCard, art: Art, into: Rect, t: Float = 0.6f) = clipRect(into.left, into.top, into.right, into.bottom) {
    translate(into.left, into.top) {
        val w = into.width; val h = into.height
        drawRect(Paints.Cobalt, Offset.Zero, Size(w, h))
        drawRect(Paints.Marigold, Offset(w * 0.64f, 0f), Size(w * 0.36f, h)); drawRect(Paints.Ink, Offset(w * 0.64f, 0f), Size(h * 0.012f, h))
        movedFace(Offset(w * 0.825f, h * 0.53f), h * 0.66f, card.name, t)
        with(art) {
            val title = card.owner.ifEmpty { "Ishara Card" }; val big = h * 0.15f; sign(title, w * 0.05f, h * 0.235f, big * (w * 0.55f / width(title, big)).coerceAtMost(1f), Paints.Marigold, align = Align.LEFT)
            val cue = Card.cue(card.name); val lines = wrap(cue, h * 0.125f, w * 0.55f, this@with)
            lines.forEachIndexed { i, l -> note(l, w * 0.05f, h * (0.43f + i * 0.13f), h * 0.125f, Paints.Milk) }
            val small = h * 0.062f; val y = h * (0.45f + lines.size * 0.13f)
            listOf("That is how I choose. Scan the back with", "FaceOff and hold the phone to my face.").forEachIndexed { i, l -> note(l, w * 0.05f, y + i * small * 1.35f, small * (w * 0.56f / width(l, small, body)).coerceAtMost(1f), Paints.Milk) }
        }
        val band = h * 0.055f
        clipRect(0f, 0f, w, h) { truckBand(h - band, band, to = w) }
        drawRect(Paints.Ink, Offset.Zero, Size(w, h), style = Stroke(h * 0.018f))
    }
}

private fun wrap(s: String, size: Float, room: Float, art: Art): List<String> {
    val out = ArrayList<String>(); var line = ""
    for (word in s.split(' ')) { val next = if (line.isEmpty()) word else "$line $word"; if (art.width(next, size, art.body) > room && line.isNotEmpty()) { out += line; line = word } else line = next }
    return (out + line).take(3)
}

/** The side phones read. White round the code, or it won't scan. */
fun DrawScope.cardBack(cells: List<BooleanArray>, art: Art, into: Rect) = translate(into.left, into.top) {
    val w = into.width; val h = into.height
    drawRect(Paints.Milk, Offset.Zero, Size(w, h))
    val side = h * 0.88f; qr(cells, Rect(h * 0.06f, h * 0.06f, h * 0.06f + side, h * 0.06f + side))
    with(art) {
        val x = h * 1.02f; val room = w - x - h * 0.06f
        listOf("FaceOff app:", "Ishara Card,", "Scan a card").forEachIndexed { i, l -> val s = h * 0.1f; note(l, x, h * (0.2f + i * 0.13f), s * (room / width("Scan a card", s, body)).coerceAtMost(1f), Paints.Ink) }
        listOf("Holds a movement,", "not a photo.").forEachIndexed { i, l -> val s = h * 0.062f; note(l, x, h * (0.66f + i * 0.085f), s * (room / width("Holds a movement,", s, body)).coerceAtMost(1f), Paints.Ink) }
    }
    lotus(Offset(w - h * 0.14f, h * 0.87f), h * 0.085f)
    drawRect(Paints.Ink, Offset.Zero, Size(w, h), style = Stroke(h * 0.018f))
}

/** Black on white with a quiet border, the way scanners want it. */
fun DrawScope.qr(cells: List<BooleanArray>, into: Rect) {
    drawRect(Color.White, into.topLeft, into.size)
    val n = cells.size + 8; val c = into.width / n
    for ((y, row) in cells.withIndex()) { var x = 0; while (x < row.size) { if (!row[x]) { x++; continue }; val from = x; while (x < row.size && row[x]) x++; drawRect(Color.Black, Offset(into.left + (from + 4) * c, into.top + (y + 4) * c), Size((x - from) * c + 0.4f, c + 0.4f)) } }
}

/** Front over back with a fold between, for a printer or a chat. */
fun cardPicture(card: MoveCard, art: Art): Bitmap {
    val w = 1600; val h = (w / CARD_SHAPE).toInt(); val gap = 24; val b = Bitmap.createBitmap(w, h * 2 + gap, Bitmap.Config.ARGB_8888)
    CanvasDrawScope().draw(Density(2f), LayoutDirection.Ltr, Canvas(b.asImageBitmap()), Size(w.toFloat(), (h * 2 + gap).toFloat())) {
        drawRect(Color.White)
        cardFront(card, art, Rect(0f, 0f, w.toFloat(), h.toFloat()))
        cardBack(Swarm.qr(Card.address(card)), art, Rect(0f, (h + gap).toFloat(), w.toFloat(), (h * 2 + gap).toFloat()))
    }
    return b
}

/** A calm painted face with the one part that moves picked out in rays. */
fun DrawScope.movedFace(at: Offset, tall: Float, movement: String, t: Float) = translate(at.x, at.y) {
    val m = movement.lowercase(); val go = (kotlin.math.sin(t * 2.6f) * 0.5f + 0.5f)
    scaleBy(tall / 112f) {
        for (i in 0 until 9) rotate(-72f + i * 18f, Offset(0f, 4f)) { translate(0f, -41f) { drawOval(if (i % 2 == 0) Paints.Vermilion else Paints.Milk, Offset(-6f, -13f), Size(12f, 20f)); drawOval(Paints.Ink, Offset(-6f, -13f), Size(12f, 20f), style = Stroke(1.8f)) } }
        drawOval(Paints.Rani, Offset(-34f, -42f), Size(68f, 90f)); drawOval(Paints.Ink, Offset(-34f, -42f), Size(68f, 90f), style = Stroke(3f))
        drawCircle(Paints.Marigold, 3.4f, Offset(0f, -30f)); drawLine(lerp(Paints.Rani, Paints.Ink, 0.45f), Offset(0f, -12f), Offset(0f, 8f), 2f, StrokeCap.Round); drawLine(Paints.Ink, Offset(-5f, 11f), Offset(5f, 11f), 2.4f, StrokeCap.Round)
        val brow = if ("brow" in m) (if ("down" in m) 4f * go else -7f * go) else 0f
        for (s in listOf(-1, 1)) {
            // The player's own left is on the right of a face you look at.
            val side = if (s == 1) "left" else "right"; val shut = "wink" in m && (side in m || ("left" !in m && "right" !in m)) && go > 0.5f
            val one = "left brow" in m || "right brow" in m; val b = if (one && side !in m) 0f else brow
            val e = Offset(s * 14f, -8f)
            if (shut) drawArc(Paints.Ink, 20f, 140f, false, Offset(e.x - 9f, e.y - 8f), Size(18f, 12f), style = Stroke(3f, cap = StrokeCap.Round))
            else { val k = if ("wide" in m) 1f + 0.3f * go else if ("squint" in m) 1f - 0.5f * go else 1f; drawOval(Paints.Milk, Offset(e.x - 9f, e.y - 6.5f * k), Size(18f, 13f * k)); drawOval(Paints.Ink, Offset(e.x - 9f, e.y - 6.5f * k), Size(18f, 13f * k), style = Stroke(2.2f)); drawCircle(Paints.Cobalt, 4.4f, e); drawCircle(Paints.Ink, 2.2f, e) }
            drawPath(Path().apply { moveTo(e.x - 10f, -20f + b); quadraticTo(e.x, -27f + b * 1.2f, e.x + 10f, -20f + b) }, Paints.Ink, style = Stroke(4.6f, cap = StrokeCap.Round))
            if ("cheek" in m) { drawCircle(lerp(Paints.Rani, Color.White, 0.35f), 8f + 4f * go, Offset(s * 24f, 14f)); drawCircle(Paints.Ink, 8f + 4f * go, Offset(s * 24f, 14f), style = Stroke(1.8f)) }
        }
        val x = (if ("mouth left" in m || "jaw left" in m) 8f else if ("mouth right" in m || "jaw right" in m) -8f else 0f) * go
        when {
            "open" in m || "jaw forward" in m -> { drawOval(Paints.Vermilion, Offset(-12f, 20f), Size(24f, 8f + 16f * go)); drawOval(Paints.Ink, Offset(-8f, 23f), Size(16f, 2f + 13f * go)); drawOval(Paints.Ink, Offset(-12f, 20f), Size(24f, 8f + 16f * go), style = Stroke(2.4f)) }
            "smile" in m || "dimple" in m || "stretch" in m -> drawPath(Path().apply { val k = 12f + 6f * go; moveTo(-k, 24f - 3f * go); quadraticTo(0f, 27f + 12f * go, k, 24f - 3f * go) }, Paints.Ink, style = Stroke(5f, cap = StrokeCap.Round))
            "pout" in m || "funnel" in m -> { val k = 1f - 0.45f * go; drawOval(Paints.Vermilion, Offset(-11f * k, 20f), Size(22f * k, 12f)); drawOval(Paints.Ink, Offset(-11f * k, 20f), Size(22f * k, 12f), style = Stroke(2.4f)); drawCircle(Paints.Ink, 2.2f, Offset(0f, 26f)) }
            "frown" in m -> drawPath(Path().apply { moveTo(-13f, 28f + 4f * go); quadraticTo(0f, 24f - 6f * go, 13f, 28f + 4f * go) }, Paints.Ink, style = Stroke(5f, cap = StrokeCap.Round))
            else -> { drawOval(Paints.Vermilion, Offset(-12f + x, 21f), Size(24f, 9f)); drawOval(Paints.Ink, Offset(-12f + x, 21f), Size(24f, 9f), style = Stroke(2.4f)); drawLine(Paints.Ink, Offset(-10f + x, 25.5f), Offset(10f + x, 25.5f), 1.8f, StrokeCap.Round) }
        }
        val spot = when { "brow" in m -> -24f; "eye" in m || "wink" in m -> -8f; "cheek" in m || "nose" in m -> 12f; else -> 26f }
        for (s in listOf(-1, 1)) for (i in -1..1) { val a = i * 0.45f; drawLine(Paints.Milk, Offset(s * 39f, spot + i * 5f), Offset(s * (45f + 3f * go), spot + i * 9f + a), 3f, StrokeCap.Round, alpha = 0.95f) }
    }
}
