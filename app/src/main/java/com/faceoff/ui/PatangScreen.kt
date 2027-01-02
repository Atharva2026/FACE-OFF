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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.faceoff.game.InputKind
import com.faceoff.core.KiteFight
import com.faceoff.core.KiteFight.Phase
import com.faceoff.game.Game
import com.faceoff.game.Hasna
import com.faceoff.game.Mode
import com.faceoff.game.Patang
import com.faceoff.game.Patang.Stage
import com.faceoff.game.Screen
import kotlin.math.abs
import kotlin.math.sin

internal val SKY_BLUE = Color(0xFF45B8E6)
private val HAZE = Color(0xFF8FD6EE)

/** Two rooftops, two kites, and the one wire everybody is afraid of. */
@Composable
fun PatangScreen(game: Game) {
    // By touch it needs no camera, so only the face modes ask for one.
    if (game.mode == Mode.TOUCH) Rooftops(game)
    else PermissionGate(Manifest.permission.CAMERA, "Turn on the camera", "Your movement flies the kite, read through the front camera. No picture is saved, shown or sent anywhere.",
        "Use the camera", "Fly by touch", { game.patang.begin(Mode.TOUCH) }) { Rooftops(game) }
}

@Composable
private fun Rooftops(game: Game) {
    val p = game.patang; val owner = LocalLifecycleOwner.current; val art = LocalArt.current
    val masks = remember { List(2) { MaskPainter() } }; val clock = rememberClock()
    val faces = game.people.filter { game.players[it].kind == InputKind.FACE }
    LaunchedEffect(faces.size) { if (faces.isEmpty()) game.tracker.stop() else game.tracker.start(owner, faces.size) }
    var frame by remember { mutableLongStateOf(0L) }
    var seen by remember { mutableStateOf(listOf(false, false)) }; var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { frame = it; p.tick(); seen = List(2) { l -> game.faceSeen(l) }; problem = if (game.mode == Mode.TOUCH) null else game.tracker.error } }
    val s = p.stage; val f = p.fight
    var advice by remember { mutableStateOf(listOf(KiteFight.Advice.UP, KiteFight.Advice.UP)) }
    var phase by remember { mutableStateOf(Phase.SHOW) }; var count by remember { mutableIntStateOf(0) }
    LaunchedEffect(f) { while (f != null) withFrameNanos { phase = f.phase; count = ((f.length - f.spent + 999) / 1000).toInt(); advice = List(2) { f.advice(it) } } }

    Box(Modifier.fillMaxSize().pointerInput(game.mode) {
        if (game.mode == Mode.TOUCH) awaitPointerEventScope {
            while (true) {
                val down = awaitPointerEvent().changes
                // The bottom tenth is rest, and the top tenth is as high as it goes.
                for (lane in 0..1) { val c = down.firstOrNull { it.pressed && (it.position.x >= size.width / 2f) == (lane == 1) }; p.touch(lane, if (c == null) 0f else ((0.86f - c.position.y / size.height) / 0.68f).coerceIn(0f, 1.2f)) }
            }
        }
    }) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Two rooftops with a kite over each and an electric wire across the sky" }) {
            frame
            val t = clock.value
            sky(t)
            if (f != null) fight(f, t, art) else {
                // Before the fight, each kite already follows its player.
                for (lane in 0..1) { val k = Offset(size.width * (if (lane == 0) 0.36f else 0.64f) + sin(t * 0.9f + lane) * 12f, high(0.34f + 0.05f * sin(t * 1.3f + lane * 2))); string(hand(lane), k, t, lane); kite(k, size.height * 0.085f, Paints.lane(lane), sin(t * 1.1f + lane) * 9f, t) }
            }
            for (lane in 0..1) {
                val area = Rect(if (lane == 0) 30.dp.toPx() else size.width - 30.dp.toPx() - size.width * 0.2f, size.height * (if (s == Stage.START) 0.25f else 0.5f), if (lane == 0) 30.dp.toPx() + size.width * 0.2f else size.width - 30.dp.toPx(), size.height * (if (s == Stage.START) 0.72f else 0.95f))
                val kind = game.players[lane].kind
                val face = if (kind == InputKind.FACE && seen[lane]) game.tracker.latest?.seats?.getOrNull(lane) else null
                with(masks[lane]) { if (face != null) mask(face, area, Paints.lane(lane), p.level[lane]) else if (kind == InputKind.FACE) emptyMask(area, Paints.lane(lane)) else robot(area, Paints.lane(lane), kind == InputKind.BOT, t) }
            }
            roofs()
            if (f != null) for (lane in 0..1) for (i in 0 until 3) {
                val x = (if (lane == 0) 62 + i * 30 else -62 - i * 30).dp.toPx(); val at = Offset(if (lane == 0) x else size.width + x, 44.dp.toPx())
                kite(at, 13.dp.toPx(), if (i < f.score[lane]) Paints.lane(lane) else lerp(SKY_BLUE, Paints.Ink, 0.25f), 0f, 0f, tail = false)
            }
            if (s == Stage.OVER && motionOn && f?.leader != null) confetti((SystemClock.elapsedRealtime() - p.overAt) / 1000f)
            truckBand(0f, 15.dp.toPx(), flip = true); truckBand(size.height - 15.dp.toPx(), 15.dp.toPx())
        }

        if (s == Stage.BRIEF && problem == null) HowTo(listOf(
            if (faces.isEmpty()) "Slide your finger up to fly high, down to fly low." else "Move a little to fly low. Move a lot to fly high.",
            "Stay just under the wire. Touch it and you lose the point.", "The higher kite wins the point. First to 3 wins.", "You get 8 seconds to practise first."),
            if (game.mode == Mode.SOLO) "I'm ready" else "We're ready", Modifier.align(Alignment.Center).width(440.dp)) { p.ready() }

        if (s != Stage.BRIEF || problem != null) Column(Modifier.align(Alignment.TopCenter).safe().semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
            val away = p.away && s != Stage.START && s != Stage.BRIEF && s != Stage.OVER
            val title = when {
                problem != null -> "Camera trouble"
                away -> "Come back!"
                s == Stage.START -> if (p.faint.isEmpty()) "Patang" else "Go bigger"
                s == Stage.RELAX -> "Relax your face"
                s == Stage.STRETCH -> if (p.listening) "Get ready" else "Now! Big as you can"
                s == Stage.OVER -> if (f?.leader == null) "Barabar!" else "Bo kaata!"
                phase == Phase.PECH -> "Hold it! $count"
                phase == Phase.AFTER -> if (f?.winner == null) "Nobody is cut" else "Bo kaata!"
                else -> "Get under the wire"
            }
            Sign(title, size = if (s == Stage.START || s == Stage.OVER) 50.sp else 38.sp, color = if (phase == Phase.PECH && s == Stage.FIGHT) Paints.Milk else Paints.Marigold, maxWidth = 440.dp)
            val line = problem ?: when (s) {
                Stage.START -> if (p.faint.isEmpty()) "Your movement flies your kite. The higher kite wins" else if (p.faint.size == 2) "We hardly saw either of you move" else "${if (faces.size == 1) "" else Hasna.side(p.faint.first()) + " player: "}we hardly saw that move"
                Stage.RELAX -> if (p.openMouths.isNotEmpty()) "Close your mouth first" else "Mouth closed, face still. ${p.left}"
                Stage.STRETCH -> if (p.listening) "Start when you hear the drum" else "Hold it there. ${p.left}"
                Stage.BRIEF -> ""
                Stage.FIGHT -> when (phase) { Phase.AFTER -> p.news; Phase.SHOW -> if (f?.round == 1) "Practise now. It counts in $count" else "New height. It counts in $count"; else -> "" }
                Stage.OVER -> p.verdict()
            }
            if (line.isNotEmpty()) Panel(Modifier.padding(top = 2.dp).widthIn(max = 470.dp), band = null, pad = 6.dp) { Txt(line, bold = true, size = 16.sp, align = TextAlign.Center) }
        }

        // Each side's own instruction sits over its own roof.
        for (lane in game.people) Box(Modifier.align(if (lane == 0) Alignment.BottomStart else Alignment.BottomEnd).padding(start = 34.dp, end = 34.dp, bottom = 24.dp).width(250.dp), if (lane == 0) Alignment.BottomStart else Alignment.BottomEnd) {
            val pl = game.players[lane]
            when {
                s == Stage.START && lane in faces -> Panel(band = null, pad = 6.dp) { if (!seen[lane] && game.mode == Mode.FACES) Txt("Nobody here yet", size = 14.sp); Txt(pl.asked.say, bold = true, size = 16.sp, lines = 1); TextButton("Change") { pl.asked = pl.asked.next } }
                (s == Stage.STRETCH || s == Stage.BRIEF) && lane in faces -> Sign(pl.asked.say + if (s == Stage.STRETCH && !p.listening) "!" else "", size = 26.sp, maxWidth = if (s == Stage.BRIEF) 180.dp else 250.dp)
                s == Stage.FIGHT && phase != Phase.AFTER -> Panel(band = null, pad = 5.dp) { Txt(when (advice[lane]) { KiteFight.Advice.UP -> "Higher! ${if (lane in faces) pl.asked.say else "Slide up here"}"; KiteFight.Advice.GOOD -> "Good. Hold it there"; else -> if (lane in faces) "Too high! Do it less" else "Too high! Slide down" }, bold = true, size = 15.sp, lines = 1) }
            }
        }

        Row(Modifier.align(Alignment.BottomCenter).safe(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            when {
                problem != null -> { PlateButton("Try again") { game.tracker.stop(); game.tracker.start(owner, faces.size) }; PlateButton("Fly by touch", color = Paints.Cobalt, size = 19.sp) { p.begin(Mode.TOUCH) } }
                s == Stage.START -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PlateButton("Two players", size = 24.sp, enabled = seen[0] && seen[1], modifier = Modifier.height(64.dp)) { p.begin(Mode.FACES) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { PlateButton("You vs phone", color = Paints.Cobalt, size = 16.sp, slim = true) { p.begin(Mode.SOLO) }; PlateButton("By touch", color = Paints.Cobalt, size = 16.sp, slim = true) { p.begin(Mode.TOUCH) } }
                }
                s == Stage.OVER -> { PlateButton("Done", color = Paints.Vermilion, size = 18.sp) { game.go(Screen.ATTRACT) }; PlateButton("Again", size = 24.sp, modifier = Modifier.height(64.dp)) { p.again() } }
            }
        }
        if (s == Stage.START) Box(Modifier.align(Alignment.TopStart).safe()) { PlateButton("Done", color = Paints.Vermilion, size = 17.sp, slim = true) { game.go(Screen.ATTRACT) } }
        SkipCorner(game::skip)
    }
}

/** Screen height for a kite height: 0 is just over the roofs. */
internal fun DrawScope.high(h: Float) = size.height * (0.72f - 0.5f * h)
internal fun DrawScope.hand(lane: Int) = Offset(if (lane == 0) 30.dp.toPx() + size.width * 0.19f else size.width - 30.dp.toPx() - size.width * 0.19f, size.height * 0.84f)
private fun ease(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

internal fun DrawScope.sky(t: Float) {
    drawRect(SKY_BLUE); drawRect(HAZE, Offset(0f, size.height * 0.62f), Size(size.width, size.height * 0.38f))
    val sun = Offset(size.width * 0.5f, size.height * 0.66f)
    drawCircle(lerp(HAZE, Paints.Milk, 0.5f), size.height * 0.3f, sun); drawCircle(Paints.Milk, size.height * 0.19f, sun)
    // Other people's kites, far away
    for (i in 0 until 9) { val x = (i * 0.131f + 0.05f + sin(t * 0.12f + i) * 0.012f) % 1f; val y = 0.16f + (i * 37 % 41) / 41f * 0.34f + sin(t * 0.5f + i * 2) * 0.012f
        kite(Offset(size.width * x, size.height * y), size.height * (0.013f + i % 3 * 0.004f), lerp(listOf(Paints.Vermilion, Paints.Marigold, Paints.Parrot, Paints.Cobalt)[i % 4], SKY_BLUE, 0.35f), sin(t + i) * 14f, t, tail = false) }
}

/** Old-city rooftops: parapets, black water tanks, an aerial. */
internal fun DrawScope.roofs() {
    val h = size.height; val w = size.width; val ink = Stroke(3.dp.toPx(), join = StrokeJoin.Round)
    fun block(x0: Float, x1: Float, top: Float, c: Color) { drawRect(c, Offset(x0, top), Size(x1 - x0, h - top)); drawRect(Paints.Ink, Offset(x0, top), Size(x1 - x0, h - top), style = ink); drawRect(lerp(c, Color.White, 0.3f), Offset(x0 + 2, top + 3), Size(x1 - x0 - 4, 5.dp.toPx())) }
    // The street between them
    val far = lerp(Paints.Night, HAZE, 0.35f)
    for ((i, x) in listOf(0.27f, 0.36f, 0.47f, 0.56f, 0.65f).withIndex()) { val top = h * (0.80f + (i * 3 % 4) * 0.025f); drawRect(far, Offset(w * x, top), Size(w * 0.1f, h - top)); if (i % 2 == 0) { drawRect(Paints.Ink, Offset(w * (x + 0.03f), top - h * 0.05f), Size(w * 0.03f, h * 0.05f)); drawOval(Paints.Ink, Offset(w * (x + 0.03f), top - h * 0.062f), Size(w * 0.03f, h * 0.025f)) } }
    for (lane in 0..1) { val c = lerp(Paints.lane(lane), Paints.Ink, 0.3f); val x0 = if (lane == 0) -10f else w * 0.72f; val x1 = if (lane == 0) w * 0.28f else w + 10f
        block(x0, x1, h * 0.86f, c)
        stripes(Offset(x0.coerceAtLeast(0f), h * 0.86f + 10.dp.toPx()), Size(x1 - x0, 8.dp.toPx()), Paints.Marigold, Paints.Ink, 9.dp.toPx()) }
}

/** One crossing at this moment: the wire, the strings, the kites. [lanes] has one entry when somebody flies alone. */
internal fun DrawScope.fight(f: KiteFight, t: Float, art: Art, lanes: List<Int> = listOf(1, 0)) {
    val move = if (f.phase == Phase.SHOW) ease(f.spent / 900f) else 1f
    val wire = f.wireBefore + (f.wire - f.wireBefore) * move; val y = high(wire)
    val hot = f.phase == Phase.PECH
    val together = when (f.phase) { Phase.SHOW -> 0f; Phase.PECH -> ease(f.spent / 900f); Phase.AFTER -> 1f - ease((f.spent - 900) / 1200f); Phase.DONE -> 0f }
    val size0 = size.height * 0.085f
    wire(y, hot, t)
    for (lane in lanes) {
        val side = if (lane == 0) -1 else 1
        val home = Offset(size.width * (0.5f + side * (0.15f - 0.2f * together)) + sin(t * 1.1f + lane) * 7f, high(f.height[lane]))
        val burnt = f.phase == Phase.AFTER && f.shocked[lane]
        val cut = f.phase == Phase.AFTER && !burnt && f.winner == 1 - lane && !f.shocked.any { it }
        if (!burnt && !cut) { string(hand(lane), home, t, lane); kite(home, size0, Paints.lane(lane), side * 6f + (f.height[lane] - 0.5f) * -10f * side + sin(t * 2.3f + lane) * 5f, t); continue }
        // A cut kite drifts off on the wind. A burnt one drops.
        val a = f.spent / 1000f
        if (cut) { val at = Offset(home.x + a * size.width * 0.16f * side, home.y - sin(a * 2f) * 30f + a * a * size.height * 0.05f); val end = Offset(at.x + sin(t * 4f) * 24f, at.y + size0 * 2.6f)
            drawPath(Path().apply { moveTo(at.x, at.y); quadraticTo(at.x + sin(t * 5f) * 40f, at.y + size0, end.x, end.y) }, Paints.Ink, style = Stroke(2.5f)); kite(at, size0, Paints.lane(lane), a * 95f * side, t) }
        else { val at = Offset(home.x, y + a * a * size.height * 0.26f); kite(at, size0, lerp(Paints.lane(lane), Paints.Ink, 0.72f), a * 210f, t)
            if (f.spent < 700) bolt(Offset(home.x, y), size0 * 1.9f * (1f - f.spent / 900f), t) }
    }
    if (lanes.size == 2 && hot && together > 0.9f) bolt(Offset(size.width / 2, high((f.height[0] + f.height[1]) / 2) + size0 * 2.1f), size0 * 0.34f, t)      // the strings rubbing
    if (lanes.size == 2 && f.phase == Phase.AFTER && f.winner != null && f.spent < 1500) with(art) { val at = Offset(size.width / 2, size.height * 0.6f); sign("+1", at.x + (if (f.winner == 0) -1 else 1) * size.width * 0.17f, at.y - f.spent * 0.05f, size.height * 0.13f, Paints.lane(f.winner!!)) }
}

private fun DrawScope.wire(y: Float, hot: Boolean, t: Float) {
    val w = size.width
    for (x in listOf(0.028f, 0.972f)) { drawLine(Paints.Ink, Offset(w * x, y - 26.dp.toPx()), Offset(w * x, size.height), 9.dp.toPx()); drawLine(Paints.Ink, Offset(w * x - 18.dp.toPx(), y - 8.dp.toPx()), Offset(w * x + 18.dp.toPx(), y - 8.dp.toPx()), 5.dp.toPx(), StrokeCap.Round); drawCircle(Paints.Milk, 4.dp.toPx(), Offset(w * x, y)) }
    if (hot) drawLine(Paints.Vermilion.copy(alpha = 0.35f + 0.2f * sin(t * 18f)), Offset(w * 0.028f, y), Offset(w * 0.972f, y), 15.dp.toPx())
    drawLine(Paints.Ink, Offset(w * 0.028f, y), Offset(w * 0.972f, y), 4.5.dp.toPx())
    if (hot) for (i in 0 until 7) { val x = w * (0.1f + 0.8f * ((i * 0.37f + (t * 2.2f + i).toInt() * 0.31f) % 1f)); if (((t * 11f).toInt() + i) % 3 == 0) bolt(Offset(x, y), 9.dp.toPx(), t + i) }
    // Parrots sit on it until it goes live
    else for ((i, x) in listOf(0.2f, 0.225f, 0.79f).withIndex()) { val c = Offset(w * x, y - 9.dp.toPx() - abs(sin(t * 2f + i)) * 2.dp.toPx()); val u = 1.dp.toPx()
        drawOval(Paints.Ink, Offset(c.x - 6.5f * u, c.y - 9.5f * u), Size(13 * u, 20 * u)); drawOval(Paints.Parrot, Offset(c.x - 5 * u, c.y - 8 * u), Size(10 * u, 17 * u)); drawCircle(Paints.Ink, 1.4f * u, Offset(c.x + 1.5f * u, c.y - 4 * u)); drawCircle(Paints.Vermilion, 2.2f * u, Offset(c.x + 5 * u, c.y - 3 * u)) }
}

private fun DrawScope.bolt(at: Offset, r: Float, t: Float) {
    if (r <= 0f) return
    val p = Path(); val turn = (t * 14f).toInt() * 1.1f
    for (i in 0 until 16) { val a = turn + i * 0.3927f; val k = if (i % 2 == 0) r else r * 0.42f; val x = at.x + kotlin.math.cos(a) * k; val y = at.y + sin(a) * k; if (i == 0) p.moveTo(x, y) else p.lineTo(x, y) }
    p.close(); drawPath(p, Paints.Marigold); drawPath(p, Paints.Ink, style = Stroke((r * 0.14f).coerceIn(2f, 7f), join = StrokeJoin.Round))
}

internal fun DrawScope.string(from: Offset, to: Offset, t: Float, lane: Int) {
    val sag = 26.dp.toPx() + sin(t * 1.7f + lane) * 6f
    val p = Path().apply { moveTo(from.x, from.y); quadraticTo((from.x + to.x) / 2, (from.y + to.y) / 2 + sag, to.x, to.y) }
    drawPath(p, Paints.Ink, style = Stroke(4.5f)); drawPath(p, Paints.Milk, style = Stroke(1.8f))
}

private val KITE = path { moveTo(0f, -10f); lineTo(9f, 0f); lineTo(0f, 10f); lineTo(-9f, 0f); close() }
private val KITE_TOP = path { moveTo(0f, -10f); lineTo(9f, 0f); lineTo(-9f, 0f); close() }
private val KITE_BOW = path { moveTo(-9f, 0f); quadraticTo(0f, -8f, 9f, 0f) }
private val KITE_FOOT = path { moveTo(0f, 7f); lineTo(4f, 13f); lineTo(-4f, 13f); close() }

/** A paper patang: two colours, a bamboo cross and a paper foot. [r] is half its height. */
internal fun DrawScope.kite(at: Offset, r: Float, color: Color, turn: Float, t: Float, tail: Boolean = true) = translate(at.x, at.y) {
    rotate(turn, Offset.Zero) {
        scaleBy(r / 10f) {
            if (tail) { val p = Path().apply { moveTo(0f, 12f); cubicTo(sin(t * 5f) * 5f, 18f, -sin(t * 5f) * 6f, 23f, sin(t * 5f + 1f) * 4f, 30f) }; drawPath(p, Paints.Ink, style = Stroke(1.5f, cap = StrokeCap.Round)) }
            drawPath(KITE_FOOT, Paints.Marigold); drawPath(KITE_FOOT, Paints.Ink, style = Stroke(1.1f, join = StrokeJoin.Round))
            drawPath(KITE, color); drawPath(KITE_TOP, lerp(color, Color.White, 0.3f)); drawCircle(Paints.Milk, 2.3f, Offset(0f, 2.8f))
            drawLine(Paints.Ink, Offset(0f, -10f), Offset(0f, 10f), 0.9f); drawPath(KITE_BOW, Paints.Ink, style = Stroke(0.9f)); drawPath(KITE, Paints.Ink, style = Stroke(1.4f, join = StrokeJoin.Round))
        }
    }
}

/** Stands in for a mask when nobody's face is flying: the phone itself, or a finger. */
internal fun DrawScope.robot(into: Rect, color: Color, bot: Boolean, t: Float) {
    val u = into.height / 100f; val c = Offset(into.center.x, into.center.y + 8 * u); val w = 40 * u; val h = 64 * u; val r = androidx.compose.ui.geometry.CornerRadius(8 * u)
    drawRoundRect(color, Offset(c.x - w / 2, c.y - h / 2), Size(w, h), r); drawRoundRect(Paints.Ink, Offset(c.x - w / 2, c.y - h / 2), Size(w, h), r, style = Stroke(3 * u))
    drawRoundRect(Paints.Milk, Offset(c.x - w * 0.38f, c.y - h * 0.38f), Size(w * 0.76f, h * 0.68f), androidx.compose.ui.geometry.CornerRadius(3 * u))
    if (bot) { for (s in listOf(-1, 1)) drawCircle(Paints.Ink, 3.4f * u, Offset(c.x + s * 7 * u, c.y - 8 * u + sin(t * 2f) * u)); drawLine(Paints.Ink, Offset(c.x - 7 * u, c.y + 6 * u), Offset(c.x + 7 * u, c.y + 6 * u), 2.6f * u, StrokeCap.Round) }
    else { val y = c.y + sin(t * 2.4f) * 9 * u; drawCircle(color.copy(alpha = 0.4f), 9 * u, Offset(c.x, y)); drawCircle(color, 5 * u, Offset(c.x, y)); drawCircle(Paints.Ink, 5 * u, Offset(c.x, y), style = Stroke(2 * u)) }
}
