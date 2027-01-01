package com.faceoff.ui

import android.Manifest
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.faceoff.game.Game
import com.faceoff.game.Hasna
import com.faceoff.game.Hasna.Stage
import com.faceoff.game.Mode
import com.faceoff.game.Screen
import kotlin.math.sin

/** Two masks, one very serious newsreader. */
@Composable
fun HasnaScreen(game: Game) = PermissionGate(Manifest.permission.CAMERA, "Turn on the camera",
    "The phone watches for a smile through the front camera. No picture is saved, shown or sent anywhere.",
    "Use the camera", "Go back", { game.go(Screen.ATTRACT) }) { Studio(game) }

@Composable
private fun Studio(game: Game) {
    val h = game.hasna; val owner = LocalLifecycleOwner.current
    LaunchedEffect(game.people.size) { game.tracker.start(owner, game.people.size) }
    var seen by remember { mutableStateOf(listOf(false, false)) }; var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { h.tick(); seen = List(2) { game.faceSeen(it) }; problem = game.tracker.error } }
    val s = h.stage; val solo = game.people.size == 1
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()) { for (lane in game.people) Side(game, lane, Modifier.weight(1f).fillMaxHeight()) }
        Canvas(Modifier.fillMaxSize()) { truckBand(0f, 15.dp.toPx(), flip = true); truckBand(size.height - 15.dp.toPx(), 15.dp.toPx()) }

        Column(Modifier.align(Alignment.TopCenter).safe().semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
            val title = when {
                problem != null -> "Camera trouble"
                (s == Stage.PLAY || s == Stage.RELAX) && h.away -> "Come back!"
                s == Stage.START -> "Hasna mana hai!"
                s == Stage.RELAX -> "Straight faces"
                s == Stage.PLAY -> ""
                h.laughed.isEmpty() -> "Made of stone!"
                else -> "Hans diya!"
            }
            if (title.isNotEmpty()) Sign(title, size = if (s == Stage.OVER) 54.sp else 46.sp, color = Paints.Marigold, maxWidth = 560.dp)
            val line = problem ?: when (s) {
                Stage.START -> "No laughing. The first one to smile loses"
                Stage.RELAX -> if (h.early.isEmpty()) "No smiling. It starts in ${h.left}" else if (solo) "Stop smiling first" else "${Hasna.side(h.early.first())} player, stop smiling first"
                Stage.PLAY -> if (h.away) "The game waits while you hide" else ""
                Stage.OVER -> h.verdict()
            }
            if (line.isNotEmpty()) Panel(Modifier.padding(top = 2.dp).widthIn(max = 560.dp), band = null, pad = 7.dp) { Txt(line, bold = true, size = 18.sp, align = TextAlign.Center) }
            if (s == Stage.PLAY && !h.away) {
                if (h.joke.isEmpty()) Sign("Shhh...", size = 46.sp)
                else Panel(Modifier.width(600.dp), band = Paints.Vermilion, pad = 9.dp) {
                    Txt(h.aside.ifEmpty { h.joke }, Modifier.fillMaxWidth(), bold = true, size = 25.sp, align = TextAlign.Center)
                    if (h.fresh && h.aside.isEmpty()) Txt("The phone just made this one up", Modifier.fillMaxWidth(), size = 14.sp, align = TextAlign.Center)
                }
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).safe(), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            if (s == Stage.OVER && !solo) Panel(band = null, pad = 6.dp) { Txt("Left ${h.wins[0]}, right ${h.wins[1]}", bold = true, size = 17.sp) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                when {
                    problem != null -> PlateButton("Try again") { game.tracker.stop(); game.tracker.start(owner, game.people.size) }
                    s == Stage.START -> { PlateButton("Two players", size = 24.sp, enabled = seen[0] && seen[1], modifier = Modifier.height(66.dp)) { h.begin(Mode.FACES) }; PlateButton("Play alone", color = Paints.Cobalt, size = 19.sp) { h.begin(Mode.SOLO) } }
                    s == Stage.OVER -> PlateButton("Again", size = 24.sp, modifier = Modifier.height(66.dp)) { h.again() }
                }
            }
        }
        if (s == Stage.START || s == Stage.OVER) Box(Modifier.align(Alignment.BottomStart).safe()) { PlateButton("Done", color = Paints.Vermilion, size = 17.sp, slim = true) { game.go(Screen.ATTRACT) } }
        SkipCorner(game::skip)
    }
}

@Composable
private fun Side(game: Game, lane: Int, modifier: Modifier) {
    val h = game.hasna; val masks = remember { MaskPainter() }; val clock = rememberClock(); val art = LocalArt.current
    val color = Paints.lane(lane); val solo = game.people.size == 1
    var here by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { here = game.faceSeen(lane); kotlinx.coroutines.delay(200) } }
    Box(modifier.clipToBounds()) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "${Hasna.side(lane)} player's mask" }) {
            val t = clock.value; val s = h.stage; val over = s == Stage.OVER
            val lost = over && lane in h.laughed; val won = over && !lost
            val since = if (over) (SystemClock.elapsedRealtime() - h.overAt) / 1000f else 0f
            sunburst(Offset(size.width / 2, size.height * 0.6f), if (won) Paints.Marigold else lerp(color, Paints.Ink, 0.35f), if (won) lerp(Paints.Marigold, Paints.Vermilion, 0.28f) else lerp(color, Paints.Ink, 0.22f), t * (if (won) 14f else 2f + h.silly * 3f))
            if (won && motionOn) confetti(since)
            // A caught player's mask stays as it was at that moment, and shakes with laughter.
            val live = if (game.faceSeen(lane)) game.tracker.latest?.seats?.getOrNull(lane) else null
            val face = if (lost) h.proof(lane) ?: live else live
            val shake = if (lost && motionOn) sin(since * 34f) * 9.dp.toPx() * (1f - since / 2.5f).coerceIn(0f, 1f) else 0f
            val area = Rect(size.width * (if (solo) 0.25f else 0.14f), size.height * 0.33f + shake, size.width * (if (solo) 0.75f else 0.86f), size.height * (if (s == Stage.PLAY || s == Stage.RELAX) 0.97f else 0.80f) + shake)
            with(masks) { if (face != null) mask(face, area, color, h.shown(lane), if (over) 0 else h.silly, if (motionOn) t else 0f) else emptyMask(area, color) }
            if (s != Stage.START) gauge(if (lane == 0) 40.dp.toPx() else size.width - 60.dp.toPx(), if (over) (if (lost) 1.1f else 0f) else h.shown(lane), color)
            if (s != Stage.START && !over) with(art) { note("Smile", if (lane == 0) 50.dp.toPx() else size.width - 50.dp.toPx(), size.height * 0.78f + 20.dp.toPx(), 15.dp.toPx(), Paints.Milk, Align.CENTER, Paints.Ink) }
            drawRect(Paints.Ink, Offset(if (lane == 0) size.width - 3.dp.toPx() else 0f, 0f), Size(if (solo) 0f else 3.dp.toPx(), size.height))
        }
        if (h.stage == Stage.START && !here) Panel(Modifier.align(Alignment.Center).padding(top = 60.dp), band = null, pad = 8.dp) { Txt("Nobody here yet", bold = true) }
    }
}

/** The bar fills as the corners of the mouth go up. The line is where the game is lost. */
private fun DrawScope.gauge(x: Float, level: Float, color: androidx.compose.ui.graphics.Color) {
    val w = 20.dp.toPx(); val top = size.height * 0.28f; val h = size.height * 0.5f; val v = (level / 1.2f).coerceIn(0f, 1f)
    drawRect(Paints.Milk, Offset(x, top), Size(w, h)); drawRect(if (level >= 1f) Paints.Vermilion else color, Offset(x, top + h * (1 - v)), Size(w, h * v))
    drawRect(Paints.Ink, Offset(x, top), Size(w, h), style = Stroke(3.dp.toPx()))
    val y = top + h * (1 - 1f / 1.2f); drawLine(Paints.Ink, Offset(x - 7.dp.toPx(), y), Offset(x + w + 7.dp.toPx(), y), 3.dp.toPx())
}

/** Flower petals thrown over a winner. */
internal fun DrawScope.confetti(since: Float) {
    for (i in 0 until 30) { val f = (since * 0.42f + scatter(i + 50)) % 1f; drawCircle(listOf(Paints.Rani, Paints.Milk, Paints.Vermilion, Paints.Parrot)[i % 4], (4 + i % 3 * 1.5f).dp.toPx(), Offset(scatter(i) * size.width, f * size.height * 1.1f - 20)) }
}

/** The same scattered 0..1 value for the same number, every frame. */
private fun scatter(i: Int): Float { val x = sin(i * 12.9898f) * 43758.547f; return x - kotlin.math.floor(x) }
