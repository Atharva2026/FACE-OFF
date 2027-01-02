package com.faceoff.ui

import android.Manifest
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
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
import com.faceoff.core.Hunt
import com.faceoff.game.Game
import com.faceoff.game.Hasna
import com.faceoff.game.Kaunsa
import com.faceoff.game.Kaunsa.Stage
import com.faceoff.game.Mode
import com.faceoff.game.Screen
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal val CLAY = Color(0xFFC65A2A)

/** Dahi handi, climbed with a face. Your own mask is the climber, and only the right face takes it up to the pot. */
@Composable
fun KaunsaScreen(game: Game) = PermissionGate(Manifest.permission.CAMERA, "Turn on the camera",
    "The game watches which face you pull through the front camera. No picture is saved, shown or sent anywhere.",
    "Use the camera", "Go back", { game.go(Screen.ATTRACT) }) { Street(game) }

@Composable
private fun Street(game: Game) {
    val k = game.kaunsa; val owner = LocalLifecycleOwner.current
    val masks = remember { List(2) { MaskPainter() } }; val clock = rememberClock()
    LaunchedEffect(game.people.size) { game.tracker.start(owner, game.people.size) }
    var frame by remember { mutableLongStateOf(0L) }
    var seen by remember { mutableStateOf(listOf(false, false)) }; var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { frame = it; k.tick(); seen = List(2) { l -> game.faceSeen(l) }; problem = game.tracker.error } }
    val s = k.stage; val lanes = game.people; val alone = lanes.size == 1

    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Clay pots hang over the street. Each player's mask climbs towards one." }) {
            frame
            val t = clock.value; val since = (SystemClock.elapsedRealtime() - k.stageAt) / 1000f
            sunburst(Offset(size.width / 2, size.height * 1.1f), Paints.Night, lerp(Paints.Night, Paints.Rani, 0.16f), if (motionOn) t * 1.5f else 0f, rays = 14)
            houses()
            bunting(t)
            if (s != Stage.BRIEF) for (lane in lanes) {
                val x = size.width * (if (alone) 0.5f else if (lane == 0) 0.2f else 0.8f); val pot = Offset(x, size.height * 0.27f); val r = size.height * 0.095f
                val near = when (s) { Stage.HUNT -> k.near[lane]; Stage.FOUND -> if (k.finder == lane) 1f else 0.25f; else -> 0f }
                val held = if (s == Stage.HUNT) k.held(lane).coerceIn(0f, 1f) else 0f
                val broken = s == Stage.FOUND && k.finder == lane
                ladder(x, pot.y + r * 1.3f, near, Paints.lane(lane))
                if (broken) burst(pot, r, since) else handi(pot, r, held, if (motionOn) sin(t * 1.6f + lane) * 3f + sin(t * 60f) * held * 4f else 0f)
                // The mask is the climber
                val h = size.height * 0.42f; val top = size.height * (0.56f - 0.24f * (near / Hunt.HOLD_AT).coerceAtMost(1f))
                val area = Rect(x - size.width * 0.14f, top, x + size.width * 0.14f, top + h)
                val face = if (seen[lane]) game.tracker.latest?.seats?.getOrNull(lane) else null
                with(masks[lane]) { if (face != null) mask(face, area, Paints.lane(lane), near) else emptyMask(area, Paints.Milk) }
            }
            if (!alone) for (lane in lanes) for (i in 0..1) small(Offset((if (lane == 0) 62 + i * 34 else 0).dp.toPx() + (if (lane == 1) size.width - (62 + i * 34).dp.toPx() else 0f), 46.dp.toPx()), 11.dp.toPx(), i < k.score[lane])
            if (s == Stage.OVER && motionOn) confetti(since)
            if (s.ms > 0 && s != Stage.FOUND) {
                val w = 300.dp.toPx(); val h = 14.dp.toPx(); val at = Offset((size.width - w) / 2, size.height - 44.dp.toPx())
                drawRect(Paints.Milk, at, Size(w, h)); stripes(at, Size(w * k.progress, h), Paints.Rani, Paints.Marigold, 14f); drawRect(Paints.Ink, at, Size(w, h), style = Stroke(6f))
            }
            truckBand(0f, 15.dp.toPx(), flip = true); truckBand(size.height - 15.dp.toPx(), 15.dp.toPx())
        }

        if (s == Stage.BRIEF && problem == null) HowTo(listOf("The phone picked one face you just made. It won't say which.", "Try your faces one at a time. Your mask climbs when you're close.",
            "At the top, hold that face until the pot breaks.", if (alone) "There are three rounds." else "You both play at once. First to break a pot wins the round."),
            if (alone) "I'm ready" else "We're ready", Modifier.align(Alignment.Center).width(560.dp)) { k.ready() }

        if (s != Stage.BRIEF || problem != null) Column(Modifier.align(if (alone && s != Stage.START) Alignment.TopStart else Alignment.TopCenter).safe().widthIn(max = if (alone) 300.dp else 430.dp).semantics { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = if (alone && s != Stage.START) Alignment.Start else Alignment.CenterHorizontally) {
            val away = k.away && s != Stage.START && s != Stage.BRIEF && s != Stage.OVER && s != Stage.FOUND
            val title = when {
                problem != null -> "Camera trouble"
                away -> "Come back!"
                else -> when (s) { Stage.START -> "Kaunsa Muh?"; Stage.RELAX -> "Relax your face"; Stage.PULL -> if (k.listening || k.ask < 0) "Get ready" else Kaunsa.ASKS[k.ask]; Stage.BRIEF -> "How to play"; Stage.NEXT -> if (k.secret?.parts?.size == 2) "Two faces at once" else "A new face"; Stage.HUNT -> if (k.secret?.parts?.size == 2) "Kaunse do muh?" else "Kaunsa muh?"; Stage.FOUND -> k.secret?.say ?: ""; Stage.OVER -> if (alone) "Handi toot gayi!" else "Govinda!" }
            }
            Sign(title, size = if (s == Stage.START || s == Stage.OVER || s == Stage.PULL) 46.sp else 38.sp, maxWidth = if (alone && s != Stage.START) 290.dp else 420.dp)
            val line = problem ?: when (s) {
                Stage.START -> "Find the secret face that lifts you up, and break the pot"
                Stage.RELAX -> if (k.openMouths.isNotEmpty()) "Close your mouth first" else "Mouth closed, face still. ${k.left}"
                Stage.PULL -> if (k.listening || k.ask < 0) "Copy each face the phone asks for" else "Make it big. Face ${k.ask + 1} of ${Kaunsa.ASKS.size}"
                Stage.BRIEF -> ""
                Stage.NEXT -> if (k.secret?.parts?.size == 2) "Make both together, and hold them" else "Find it, and hold it"
                Stage.HUNT -> if (k.hinted) k.hint() else if (k.secret?.parts?.size == 2) "Make two faces together. Hold the pair that climbs" else "Try your faces one by one. Hold the one that climbs"
                Stage.FOUND -> k.finder?.let { "${if (alone) "You" else Hasna.side(it) + " player"} held it after ${k.seconds(k.times.last())}" } ?: "That was it. Nobody held it in time"
                Stage.OVER -> k.verdict()
            }
            Panel(Modifier.padding(top = 2.dp), band = null, pad = 6.dp) { Txt(line, bold = true, size = 16.sp, align = TextAlign.Center) }
        }

        Row(Modifier.align(Alignment.BottomCenter).safe(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            when {
                problem != null -> PlateButton("Try again") { game.tracker.stop(); game.tracker.start(owner, lanes.size) }
                s == Stage.START -> { PlateButton("Just me", color = Paints.Cobalt, size = 19.sp, enabled = seen.any { it }) { k.begin(Mode.SOLO) }; PlateButton("Two players", size = 24.sp, enabled = seen[0] && seen[1], modifier = Modifier.height(64.dp)) { k.begin(Mode.FACES) } }
                s == Stage.OVER -> { PlateButton("Done", color = Paints.Vermilion, size = 18.sp) { game.go(Screen.ATTRACT) }; PlateButton("Again", size = 24.sp, modifier = Modifier.height(64.dp)) { k.again() } }
            }
        }
        if (s == Stage.START) Box(Modifier.align(Alignment.TopStart).safe()) { PlateButton("Done", color = Paints.Vermilion, size = 17.sp, slim = true) { game.go(Screen.ATTRACT) } }
        SkipCorner(game::skip)
    }
}

/** A chawl on both sides of the lane, with people's windows lit. */
private fun DrawScope.houses() {
    val w = size.width; val h = size.height; val wall = lerp(Paints.Night, Paints.Ink, 0.45f)
    for ((x, top) in listOf(-0.02f to 0.44f, 0.36f to 0.66f, 0.52f to 0.60f, 0.9f to 0.5f)) {
        val wide = w * (if (x in 0.1f..0.8f) 0.14f else 0.12f); val left = w * x
        drawRect(wall, Offset(left, h * top), Size(wide, h)); drawRect(Paints.Ink, Offset(left, h * top), Size(wide, h), style = Stroke(3.dp.toPx()))
        for (r in 0..3) for (c in 0..1) { val lit = (r * 3 + c * 5 + (x * 10).toInt()) % 3 != 0; drawRect(if (lit) lerp(Paints.Marigold, wall, 0.35f) else Paints.Ink, Offset(left + wide * (0.18f + c * 0.4f), h * (top + 0.05f + r * 0.13f)), Size(wide * 0.24f, h * 0.07f)) }
    }
}

/** Mango leaves and paper flags on the rope that holds the pots. */
private fun DrawScope.bunting(t: Float) {
    val y = size.height * 0.11f; val rope = Path().apply { moveTo(0f, y); quadraticTo(size.width / 2, y + size.height * 0.07f, size.width, y) }
    drawPath(rope, Paints.Ink, style = Stroke(4.dp.toPx())); drawPath(rope, Paints.Marigold, style = Stroke(1.6.dp.toPx()))
    val n = 26
    for (i in 1 until n) {
        val x = i / n.toFloat(); val at = Offset(size.width * x, y + size.height * 0.14f * x * (1 - x)); val d = size.height * 0.045f
        rotate(sin(t * 1.8f + i) * 7f, at) {
            val flag = Path().apply { moveTo(at.x - d * 0.45f, at.y); lineTo(at.x + d * 0.45f, at.y); lineTo(at.x, at.y + d); close() }
            drawPath(flag, listOf(Paints.Parrot, Paints.Vermilion, Paints.Marigold, Paints.Peacock)[i % 4]); drawPath(flag, Paints.Ink, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
        }
    }
}

/** The rungs light up as far as the climber has come. */
private fun DrawScope.ladder(x: Float, top: Float, near: Float, color: Color) {
    val w = size.width * 0.095f; val foot = size.height; val n = 9
    for (s in listOf(-1, 1)) drawLine(Paints.Ink, Offset(x + s * w, top), Offset(x + s * w * 1.25f, foot), 5.dp.toPx(), StrokeCap.Round)
    for (i in 0 until n) { val f = i / (n - 1f); val y = foot - (foot - top) * f; val half = w * (1.25f - 0.25f * f); val on = near / Hunt.HOLD_AT > f && near > 0.06f
        drawLine(Paints.Ink, Offset(x - half, y), Offset(x + half, y), 7.dp.toPx(), StrokeCap.Round); drawLine(if (on) color else lerp(Paints.Milk, Paints.Night, 0.6f), Offset(x - half, y), Offset(x + half, y), 3.5.dp.toPx(), StrokeCap.Round) }
}

private val POT = path { moveTo(-7f, -11f); cubicTo(-7f, -7f, -14f, -5f, -14f, 3f); cubicTo(-14f, 11f, -7f, 14f, 0f, 14f); cubicTo(7f, 14f, 14f, 11f, 14f, 3f); cubicTo(14f, -5f, 7f, -7f, 7f, -11f); close() }

/** The clay pot, full of curd. It cracks while somebody holds the right face. */
internal fun DrawScope.handi(at: Offset, r: Float, cracks: Float, swing: Float) = rotate(swing, Offset(at.x, at.y - r * 2f)) {
    drawLine(Paints.Ink, Offset(at.x, at.y - r * 2.2f), Offset(at.x, at.y - r), 3.dp.toPx())
    translate(at.x, at.y) { scaleBy(r / 14f) {
        drawPath(POT, CLAY); drawOval(Paints.Milk, Offset(-9f, -14f), Size(18f, 6f)); drawOval(Paints.Ink, Offset(-9f, -14f), Size(18f, 6f), style = Stroke(1.5f))
        for (i in -2..2) { drawCircle(Paints.Marigold, 1.7f, Offset(i * 4.6f, 1.4f)); drawLine(Paints.Milk, Offset(i * 4.6f - 1.6f, 6.4f), Offset(i * 4.6f, 4.4f), 1f); drawLine(Paints.Milk, Offset(i * 4.6f, 4.4f), Offset(i * 4.6f + 1.6f, 6.4f), 1f) }
        drawPath(POT, Paints.Ink, style = Stroke(1.9f, join = StrokeJoin.Round))
        if (cracks > 0.05f) for (i in 0 until 5) { val a = (i * 1.27f + 0.4f); val p = Path().apply { moveTo(0f, 3f); lineTo(cos(a) * 5f * cracks + 1f, 3f + sin(a) * 5f * cracks); lineTo(cos(a + 0.25f) * 12f * cracks, 3f + sin(a + 0.25f) * 10f * cracks) }; drawPath(p, Paints.Ink, style = Stroke(1.3f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    } }
}

/** Broken: shards fly and the curd comes down. */
private fun DrawScope.burst(at: Offset, r: Float, t: Float) {
    if (!motionOn) { for (i in 0 until 8) drawCircle(Paints.Milk, r * 0.25f, Offset(at.x + cos(i * 0.785f) * r, at.y + sin(i * 0.785f) * r)); return }
    for (i in 0 until 34) { val a = i * 2.399f; val v = (0.9f + (i * 37 % 11) / 11f) * r * 3.1f; val p = Offset(at.x + cos(a) * v * t * 0.8f, at.y + sin(a) * v * t * 0.5f + t * t * size.height * 0.55f); val d = r * (0.12f + (i % 4) * 0.05f)
        drawCircle(Paints.Ink, d + 2.dp.toPx(), p); drawCircle(Paints.Milk, d, p) }
    for (i in 0 until 7) { val a = i * (2 * PI.toFloat() / 7); val v = r * 3.4f; val p = Offset(at.x + cos(a) * v * t, at.y + sin(a) * v * t * 0.6f + t * t * size.height * 0.7f)
        rotate(t * 300f + i * 50f, p) { val s = Path().apply { moveTo(p.x - r * 0.4f, p.y - r * 0.2f); lineTo(p.x + r * 0.35f, p.y - r * 0.35f); lineTo(p.x + r * 0.1f, p.y + r * 0.4f); close() }; drawPath(s, CLAY); drawPath(s, Paints.Ink, style = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round)) } }
}

private fun DrawScope.small(at: Offset, r: Float, broken: Boolean) = translate(at.x, at.y) { scaleBy(r / 14f) { drawPath(POT, if (broken) Paints.Marigold else lerp(CLAY, Paints.Ink, 0.55f)); drawPath(POT, Paints.Ink, style = Stroke(2.6f, join = StrokeJoin.Round)) } }
