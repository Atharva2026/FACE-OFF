package com.faceoff.ui

import android.Manifest
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.faceoff.Flag
import com.faceoff.core.FaceLock
import com.faceoff.game.Game
import com.faceoff.game.Screen
import com.faceoff.game.Taala
import com.faceoff.game.Taala.Stage

private val BRASS = Color(0xFFE0A12B)
private val STEEL = Color(0xFFC9C3DA)

/** A shop shutter with a brass padlock on it. The right face rolls it up. */
@Composable
fun TaalaScreen(game: Game) = PermissionGate(Manifest.permission.CAMERA, "Turn on the camera",
    "The lock reads faces through the front camera. Only the painted mask is kept, and only until you leave this game.",
    "Use the camera", "Go back", { game.go(Screen.ATTRACT) }) { Shop(game) }

@Composable
private fun Shop(game: Game) {
    val t = game.taala; val owner = LocalLifecycleOwner.current; val art = LocalArt.current
    val mine = remember { MaskPainter() }; val theirs = remember { MaskPainter() }
    var frame by remember { mutableLongStateOf(0L) }
    var seen by remember { mutableStateOf(false) }; var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { game.tracker.start(owner, 1) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { frame = it; t.tick(); seen = game.faceSeen(0); problem = game.tracker.error } }
    val s = t.stage
    val guest = s in listOf(Stage.GUEST, Stage.TRY, Stage.MISSED, Stage.SHUT, Stage.OPEN)
    val hideMe = s == Stage.LOCKED                                    // the owner's face must not give it away
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = if (s == Stage.OPEN) "The shutter is open" else "A padlock on a closed shutter" }) {
            frame
            val clock = SystemClock.elapsedRealtime()
            val since = if (s == Stage.OPEN) (clock - t.openedAt) / 1000f else 0f
            val up = if (s != Stage.OPEN) 0f else if (!motionOn) 1f else ((since - 0.35f) / 0.7f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
            if (up > 0f) {
                sunburst(Offset(size.width / 2, size.height * 0.56f), Paints.Marigold, lerp(Paints.Marigold, Paints.Vermilion, 0.28f), if (motionOn) since * 14f else 0f)
                if (motionOn) for (i in 0 until 46) { val f = (since * 0.42f + i * 0.0217f) % 1f; drawCircle(listOf(Paints.Rani, Paints.Milk, Paints.Vermilion, Paints.Parrot)[i % 4], (5 + i % 3 * 2).dp.toPx() * 0.7f, Offset((i * 97 % 101) / 101f * size.width, f * size.height * 1.1f - 20)) }
            }
            if (up < 1f) shopShutter(1f - up)
            if (!guest && !hideMe) for (x in listOf(0.145f, 0.855f)) lotus(Offset(size.width * x, size.height * 0.44f), size.height * 0.15f, if (x < 0.5f) Paints.Rani else Paints.Vermilion, Paints.Marigold)

            // Masks: the secret on the left, the person in front of the phone on the right
            val face = if (seen && !hideMe) game.tracker.latest?.seats?.getOrNull(0) else null
            val top = size.height * 0.30f; val bottom = size.height * 0.86f
            if (guest) {
                val left = Rect(size.width * 0.05f, top, size.width * 0.36f, bottom); val right = Rect(size.width * 0.64f, top, size.width * 0.95f, bottom)
                if (s != Stage.GUEST) t.replay(clock)?.let { with(theirs) { mask(it, left, Paints.Rani, 0.4f) } } else with(theirs) { emptyMask(left, Paints.Rani) }
                if (s == Stage.TRY || s == Stage.MISSED) with(art) { note("The secret", left.center.x, bottom + 20.dp.toPx(), 20.dp.toPx(), Paints.Milk, Align.CENTER, Paints.Ink); note("You", right.center.x, bottom + 20.dp.toPx(), 20.dp.toPx(), Paints.Milk, Align.CENTER, Paints.Ink) }
                with(mine) { if (face != null) mask(face, right, Paints.Peacock, if (s == Stage.TRY) t.live else 0.3f) else emptyMask(right, Paints.Peacock) }
            } else if (!hideMe) {
                val area = Rect(size.width * 0.31f, size.height * 0.34f, size.width * 0.69f, size.height * 0.88f)
                with(mine) { if (face != null) mask(face, area, Paints.Rani, 0.3f) else emptyMask(area, Paints.Milk) }
            }
            if (guest || hideMe) {
                val drop = if (s == Stage.OPEN && motionOn) (since - 0.3f).coerceAtLeast(0f).let { it * it * size.height * 2.2f } else 0f
                val u = size.height * (if (hideMe) 0.0046f else 0.0035f)
                if (!(s == Stage.OPEN && !motionOn)) translate(size.width / 2, size.height * (if (hideMe) 0.60f else 0.545f) + drop) {
                    scaleBy(u) { padlock(if (s == Stage.OPEN) 1f else t.live.takeIf { s == Stage.TRY } ?: if (hideMe) 0f else t.best, t.best.takeIf { s == Stage.TRY } ?: 0f, if (s == Stage.OPEN) (since / 0.18f).coerceIn(0f, 1f) else 0f) }
                }
                if (guest && s != Stage.OPEN) for (k in 0 until Taala.TRIES) key(Offset(size.width / 2 + (k - 1) * 46.dp.toPx(), size.height * 0.763f), 1.1.dp.toPx(), left = k >= t.used)
            }
            if (s.ms > 0) {
                val w = 300.dp.toPx(); val h = 14.dp.toPx(); val at = Offset((size.width - w) / 2, size.height - 44.dp.toPx())
                drawRect(Paints.Milk, at, Size(w, h)); stripes(at, Size(w * t.progress, h), Paints.Rani, Paints.Marigold, 14f); drawRect(Paints.Ink, at, Size(w, h), style = Stroke(6f))
            }
            truckBand(0f, 15.dp.toPx(), flip = true); truckBand(size.height - 15.dp.toPx(), 15.dp.toPx())
        }

        Column(Modifier.align(Alignment.TopCenter).safe().semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
            val away = s.ms > 0 && !seen
            Sign(if (problem != null) "Camera trouble" else if (away) "Come back!" else if (s.pull && t.listening) "Get ready" else s.say, size = if (s == Stage.SECRET || s == Stage.AGAIN || s == Stage.TRY || s == Stage.OPEN) 52.sp else 46.sp,
                color = if (s == Stage.OPEN) Paints.Rani else if (s.ms > 0) Paints.Marigold else Paints.Milk, maxWidth = 560.dp)
            val line = problem ?: when (s) {
                Stage.UNSURE -> t.note
                Stage.MISSED -> "${Taala.percent(t.best)}% alike, and it needs ${Taala.percent(FaceLock.OPENS)}%. ${t.note}"
                Stage.SHUT -> "${s.hint}. Best of the last try: ${Taala.percent(t.best)}%"
                Stage.OPEN -> "${s.hint}. ${Taala.percent(t.best)}% alike on try ${t.used}. The secret was: ${t.parts().joinToString(", ").lowercase()}"
                else -> if (t.openMouth) "Close your mouth first" else if (s.pull && t.listening) (if (s == Stage.TRY) "Look at the pink mask. Copy it on the drum" else if (s == Stage.AGAIN) "The same face again, on the drum" else "Pull your secret face on the drum") else s.hint.replace("%d", "${t.left}")
            }
            Panel(Modifier.padding(top = 2.dp).widthIn(max = 560.dp), band = null, pad = 6.dp) { Txt(line, bold = true, size = 16.sp, align = TextAlign.Center) }
        }

        Column(Modifier.align(Alignment.BottomEnd).safe(), Arrangement.spacedBy(8.dp), Alignment.End) {
            when {
                problem != null -> PlateButton("Try again") { game.tracker.stop(); game.tracker.start(owner, 1) }
                s == Stage.START -> PlateButton("Make the lock", size = 24.sp, enabled = seen, modifier = Modifier.height(68.dp)) { t.make() }
                s == Stage.UNSURE -> PlateButton("Start over", size = 22.sp, enabled = seen) { t.make() }
                s == Stage.LOCKED -> PlateButton("I'm the friend", size = 24.sp, modifier = Modifier.height(68.dp)) { t.nextGuest() }
            }
        }
        // While two masks are up, the buttons go between them
        Row(Modifier.align(Alignment.BottomCenter).safe(), Arrangement.spacedBy(12.dp)) {
            if (s == Stage.MISSED) PlateButton(if (Taala.TRIES - t.used == 1) "Last try" else "Try again", size = 21.sp, slim = true, enabled = seen) { t.retry() }
            if (s == Stage.OPEN || s == Stage.SHUT) { PlateButton("Next friend", color = Paints.Cobalt, size = 18.sp, slim = true) { t.nextGuest() }; PlateButton("New secret", size = 18.sp, slim = true) { t.make() } }
        }
        if (s.ms == 0L) Box(Modifier.align(Alignment.BottomStart).safe()) { PlateButton("Done", color = Paints.Vermilion, size = 17.sp, slim = true) { game.go(Screen.ATTRACT) } }
        SkipCorner(game::skip)
    }
}

/** The shop's shutter, [down] 0..1, with its painted panel. */
internal fun DrawScope.shopShutter(down: Float) {
    val h = size.height * down; val n = 15; val slat = size.height / n
    clipRect(0f, 0f, size.width, h) {
        for (i in 0 until n) {
            val y = h - size.height + i * slat
            drawRect(if (i % 2 == 0) Paints.Cobalt else lerp(Paints.Cobalt, Paints.Ink, 0.16f), Offset(0f, y), Size(size.width, slat + 1))
            drawRect(lerp(Paints.Cobalt, Color.White, 0.16f), Offset(0f, y + 2.dp.toPx()), Size(size.width, 1.5.dp.toPx()))
            drawRect(Paints.Ink, Offset(0f, y + slat - 2.dp.toPx()), Size(size.width, 2.dp.toPx()))
        }
    }
    drawRect(Paints.Ink, Offset(0f, h - 6.dp.toPx()), Size(size.width, 6.dp.toPx()))
}

/** Brass body, steel shackle. The keyhole side fills with the live match; the notch is what opens it. About 100 units tall. */
internal fun DrawScope.padlock(level: Float, best: Float, open: Float) {
    val ink = 3.2f
    val lift = -13f * open
    val shackle = Path().apply { moveTo(-19f, 8f + lift); lineTo(-19f, -22f + lift); cubicTo(-19f, -50f + lift, 19f, -50f + lift, 19f, -22f + lift); lineTo(19f, (if (open > 0f) -6f else 8f) + lift) }
    drawPath(shackle, Paints.Ink, style = Stroke(15f, cap = StrokeCap.Round)); drawPath(shackle, STEEL, style = Stroke(9f, cap = StrokeCap.Round))
    val r = CornerRadius(9f)
    drawRoundRect(Paints.Ink, Offset(-31f, 0f), Size(66f, 54f), r)
    drawRoundRect(BRASS, Offset(-33f, -4f), Size(66f, 54f), r); drawRoundRect(lerp(BRASS, Color.White, 0.35f), Offset(-29f, -1f), Size(58f, 7f), CornerRadius(4f))
    drawRoundRect(Paints.Ink, Offset(-33f, -4f), Size(66f, 54f), r, style = Stroke(ink))
    // The gauge
    val g = Rect(13f, 10f, 23f, 44f); val lv = level.coerceIn(0f, 1f)
    drawRect(Paints.Milk, g.topLeft, g.size); drawRect(if (level >= FaceLock.OPENS) Paints.Parrot else Paints.Rani, Offset(g.left, g.bottom - g.height * lv), Size(g.width, g.height * lv))
    if (best > 0f) { val y = g.bottom - g.height * best.coerceAtMost(1f); drawLine(Paints.Cobalt, Offset(g.left, y), Offset(g.right, y), 1.6f) }
    drawRect(Paints.Ink, g.topLeft, g.size, style = Stroke(2f))
    val y = g.bottom - g.height * FaceLock.OPENS; drawLine(Paints.Ink, Offset(g.left - 4f, y), Offset(g.right + 3f, y), 2.4f)
    // The keyhole, with a lotus round it as on the real ones
    lotus(Offset(-9f, 23f), 15f, Paints.Vermilion, Paints.Marigold, petals = 8)
    drawCircle(Paints.Ink, 4.6f, Offset(-9f, 21f)); drawPath(Path().apply { moveTo(-10.5f, 22f); lineTo(-7.5f, 22f); lineTo(-5.5f, 32f); lineTo(-12.5f, 32f); close() }, Paints.Ink)
}

/** One key for each try. A spent key goes dark. */
private fun DrawScope.key(at: Offset, dp: Float, left: Boolean) = translate(at.x, at.y) {
    scaleBy(dp) {
        val c = if (left) Paints.Marigold else lerp(Paints.Cobalt, Paints.Ink, 0.5f)
        for ((w, col) in listOf(9f to Paints.Ink, 4.5f to c)) { drawCircle(col, 6f, Offset(-10f, 0f), style = Stroke(w)); drawLine(col, Offset(-3f, 0f), Offset(15f, 0f), w); drawLine(col, Offset(9f, 0f), Offset(9f, 7f), w); drawLine(col, Offset(15f, 0f), Offset(15f, 6f), w) }
    }
}
