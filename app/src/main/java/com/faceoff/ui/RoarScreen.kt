package com.faceoff.ui

import android.Manifest
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.faceoff.Flag
import com.faceoff.core.Course
import com.faceoff.extras.Swarm
import com.faceoff.game.Game
import com.faceoff.game.LaneView
import com.faceoff.game.RaceView
import com.faceoff.game.Screen
import com.faceoff.input.RoomMic.Phase
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** The last hurdle is a truck. No hands, no faces: the whole hall has to shout. */
@Composable
fun RoarScreen(game: Game) {
    if (!game.flags[Flag.ROAR]) Finale(game, useMic = false)
    else PermissionGate(Manifest.permission.RECORD_AUDIO, "Let it hear the hall", "FaceOff measures how loud the room is. It doesn't record or keep any sound.",
        "Use the microphone", "Skip this", { game.go(Screen.ATTRACT) }) { Finale(game, useMic = true) }
}

@Composable
private fun Finale(game: Game, useMic: Boolean) {
    var go by remember { mutableIntStateOf(0) }
    DisposableEffect(go) { game.listen(useMic); onDispose { game.stopListening() } }
    val art = LocalArt.current; val painter = remember { RacePainter(art) }; val clock = rememberClock()
    val rider = game.rounds.lastOrNull()?.winner ?: 0
    var phase by remember { mutableStateOf(Phase.MEASURING) }
    LaunchedEffect(go) { while (true) withFrameNanos { phase = if (useMic) game.mic.phase else Phase.LISTENING } }
    val by = game.roarBy
    val empty = remember { RaceView(emptyList(), listOf(LaneView(emptyList(), emptyList(), emptyList()))) }

    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "A truck blocks the road" }) {
            // The road crawls until the jump, then everything flies.
            val since = if (game.roarAt == 0L) -1f else (SystemClock.elapsedRealtime() - game.roarAt + clock.value * 0) / 1000f
            val t = (clock.value * 260 + (if (since > 0) minOf(since, 2f) * 1500 else 0f)).toLong()
            val lift = size.height * 0.62f
            val crowd = game.swarm.url != null                       // the QR plate takes the left edge, so make room
            drawContext.canvas.save()
            with(painter) { race(empty, t, sky = 0.46f, vehicles = listOf(rider), empty = true) }
            val ground = size.height * (0.46f + 0.54f * 0.8f)
            val k = size.height * 0.30f / 72f
            val p = if (since < 0) -1f else (since / 1.9f).coerceAtMost(1f)
            val tx = size.width * (if (crowd) 0.80f else 0.74f) - (if (p >= 0) p * size.width * 0.30f else sin(clock.value * 9f) * 2)
            translate(tx, ground) { scaleBy(k * 1.25f) { with(painter) { truck(t) } } }
            val x = size.width * (if (crowd) 0.38f else 0.25f) + (if (p >= 0) p * size.width * (if (crowd) 0.45f else 0.52f) else 0f)
            val hop = if (p >= 0) 1 - abs(2 * p - 1).pow(2.6f) else 0f
            val level = if (useMic && by == null) game.mic.level else 0f
            drawOval(Color(0x66170833), Offset(x - 42 * k, ground - 3 * k), Size(84 * k * (1 - hop * 0.5f), 8 * k))
            translate(x + (if (by == null) sin(clock.value * 60f) * 2.2f * level * k else 0f), ground - hop * lift) { rotate(if (p in 0f..0.999f) -18f * cos(p * PI.toFloat()) else 0f, Offset.Zero) { scaleBy(k) { with(painter) { vehicle(rider, t * 3, if (p >= 0) 1.2f else level, 0f, false) } } } }

            if (p >= 0) for (i in 0 until 70) {      // marigolds from the sky
                val s = (since * 0.5f + i * 0.0143f) % 1f
                val px = (i * 97 % 101) / 101f * size.width + sin(since * 3 + i) * 20
                drawCircle(if (i % 4 == 0) Paints.Vermilion else if (i % 4 == 1) Paints.Milk else Paints.Marigold, (5f + i % 4 * 1.6f).dp.toPx() * 0.8f, Offset(px, s * size.height * 1.1f - 20))
            }
            if (by == null && useMic) {              // the giant meter
                val h = 25.dp.toPx(); val y = size.height - h - 6.dp.toPx(); val l = 44.dp.toPx(); val w = size.width - l * 2
                drawRect(Paints.Ink, Offset(l - 5, y - 5), Size(w + 10, h + 10)); drawRect(Paints.Milk, Offset(l, y), Size(w, h))
                if (phase == Phase.MEASURING) stripes(Offset(l, y), Size(w, h), Paints.Milk, Color(0xFFD9CFEA), h * 0.5f, clock.value * 90)
                else stripes(Offset(l, y), Size(w * game.mic.level.coerceIn(0f, 1f), h), Paints.Vermilion, Paints.Marigold, h * 0.5f, clock.value * 160)
                drawRect(Paints.Ink, Offset(l, y), Size(w, h), style = Stroke(3.dp.toPx()))
            }
            drawContext.canvas.restore()
            truckBand(0f, 15.dp.toPx(), flip = true)
        }
        Column(Modifier.align(Alignment.TopCenter).safe(), horizontalAlignment = Alignment.CenterHorizontally) {
            val title = when (by) {
                Game.RoarBy.HALL -> "The hall did that!"; Game.RoarBy.CROWD -> "The crowd did that!"; Game.RoarBy.PRESENTER -> "And over it goes!"
                null -> when { !useMic -> "Everybody tap!"; phase == Phase.MEASURING -> "Shh, listening to the hall"; phase == Phase.FAILED -> "The microphone is busy"; else -> "Now shout!" }
            }
            Sign(title, size = if (phase == Phase.LISTENING && by == null) 66.sp else 48.sp, color = if (by == null) Paints.Milk else Paints.Marigold, maxWidth = if (by == null && game.swarm.url != null) 340.dp else 560.dp)
            if (by == null && phase == Phase.LISTENING && useMic) Panel(band = null, pad = 6.dp) { Txt("Fill the meter and keep it full", bold = true) }
            if (by == null && !useMic && game.swarm.url == null) Panel(band = null, pad = 6.dp) { Txt("Turn on this phone's hotspot so others can join", bold = true) }
        }
        val url = game.swarm.url
        if (by == null && url != null) QrPlate(url, game, Modifier.align(Alignment.CenterStart).safe())
        if (by != null) Row(Modifier.align(Alignment.BottomStart).safe(), Arrangement.spacedBy(12.dp)) {
            PlateButton("Finish", size = 19.sp, slim = true) { game.go(Screen.ATTRACT) }
            PlateButton("Once more", color = Paints.Cobalt, size = 19.sp, slim = true) { go++ }
        }
        else if (phase == Phase.FAILED) Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(14.dp)) { PlateButton("Try again") { go++ }; PlateButton("Finish", color = Paints.Cobalt) { game.go(Screen.ATTRACT) } }
        // The presenter's trigger: long press, bottom left. The screen then never credits the crowd.
        if (by == null) Box(Modifier.align(Alignment.BottomStart).size(90.dp).clearAndSetSemantics { }.pointerInput(Unit) { detectTapGestures(onLongPress = { game.roar(Game.RoarBy.PRESENTER) }) })
        SkipCorner(game::skip)
    }
}

@Composable
private fun QrPlate(url: String, game: Game, modifier: Modifier) {
    val cells = remember(url) { Swarm.qr(url) }
    Panel(modifier, band = Paints.Cobalt, pad = 9.dp) {
        Canvas(Modifier.size(128.dp).semantics { contentDescription = "QR code for $url" }) {
            drawRect(Color.White); val n = cells.size + 4; val c = size.width / n
            cells.forEachIndexed { y, row -> row.forEachIndexed { x, on -> if (on) drawRect(Color.Black, Offset((x + 2) * c, (y + 2) * c), Size(c + 0.6f, c + 0.6f)) } }
        }
        Txt("Join the hotspot, scan, tap", size = 13.sp, bold = true)
        Txt(if (game.swarm.phones == 0) "No phones yet" else "${game.swarm.phones} in, ${game.swarm.needed} must tap together", size = 13.sp)
    }
}
