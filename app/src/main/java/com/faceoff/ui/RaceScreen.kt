package com.faceoff.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.faceoff.Flag
import com.faceoff.game.Game
import com.faceoff.game.InputKind
import com.faceoff.game.RaceSession
import com.faceoff.game.VEHICLES
import com.faceoff.voice.Call
import com.faceoff.voice.Fx
import kotlin.math.exp

private const val SKY = 0.27f

@Composable
fun RaceScreen(game: Game) {
    val s = game.session ?: return
    val owner = LocalLifecycleOwner.current
    val art = LocalArt.current; val painter = remember { RacePainter(art) }; val masks = remember { MaskPainter() }
    var now by remember(s) { mutableLongStateOf(-RaceSession.COUNTDOWN_MS) }
    var fps by remember { mutableFloatStateOf(0f) }
    val needsCamera = s.setups.any { it.kind == InputKind.FACE }

    LaunchedEffect(s) {
        if (needsCamera) game.tracker.start(owner, game.people.size)
        s.begin(SystemClock.elapsedRealtime())
        var beat = Int.MIN_VALUE; var lastFrame = 0L
        while (true) withFrameNanos { frame ->
            if (lastFrame != 0L && frame > lastFrame) fps += (1e9f / (frame - lastFrame) - fps) * 0.05f
            lastFrame = frame
            game.tick(s); game.landings()
            now = s.clock(SystemClock.elapsedRealtime())
            val b = Math.floorDiv(now, 1000L).toInt()
            if (b != beat && !s.paused) { beat = b; if (b in -3..-1) game.sound.play(Fx.TIN) else if (b == 0) { game.sound.play(Fx.HORN); game.sound.call(Call.START) } }
        }
    }

    val touchLanes = s.setups.indices.filter { s.setups[it].kind == InputKind.TOUCH }
    Box(Modifier.fillMaxSize().semantics { contentDescription = "Race" }.pointerInput(s) {
        if (touchLanes.isEmpty()) return@pointerInput
        awaitPointerEventScope {
            while (true) {
                val down = awaitPointerEvent().changes.filter { it.pressed }
                // Two touch players take half the screen each. One takes all of it.
                for (lane in touchLanes) s.touch(lane, down.any { touchLanes.size == 1 || (it.position.x < size.width / 2) == (lane == 0) })
            }
        }
    }) {
        Canvas(Modifier.fillMaxSize()) {
            val t = now; val v = s.view
            with(painter) { race(v, t, sky = SKY) }
            hud(game, s, t, art, masks)
            if (t < 900) countdown(t, art)
            if (touchLanes.size > 1 && t < 600) with(art) {
                sign("Left side", size.width * 0.37f, size.height * 0.94f, 24.dp.toPx(), Paints.Rani, align = Align.CENTER); sign("Right side", size.width * 0.78f, size.height * 0.94f, 24.dp.toPx(), Paints.Peacock, align = Align.CENTER)
            }
        }
        val caption = game.sound.caption
        if (caption.isNotEmpty() && now > 0) Box(Modifier.align(Alignment.TopCenter).padding(top = 20.dp).semantics { liveRegion = LiveRegionMode.Polite }) { Caption(caption, if (needsCamera) 285.dp else 400.dp) }
        if (game.flags[Flag.DEBUG]) Debug(game, { fps }, Modifier.align(Alignment.BottomEnd))
        val lost = game.lostLane
        if (lost != null) Box(Modifier.fillMaxSize().drawBehind { drawRect(Paints.Ink.copy(alpha = 0.72f)) }, Alignment.Center) {
            Panel(band = Paints.lane(lost), pad = 20.dp) {
                Sign("Come back!", size = 46.sp, color = Paints.lane(lost))
                Txt("${VEHICLES[lost]} player is out of the frame. The race waits for you.", Modifier.padding(bottom = 14.dp), size = 18.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PlateButton("Play by touch", color = Paints.Cobalt, size = 19.sp) { game.useTouch(lost) }
                    TextButton("End the race") { game.go(com.faceoff.game.Screen.ATTRACT) }
                }
            }
        }
        SkipCorner(game::skip)
    }
}

/** Pops in with each new line, like a hand-held placard. */
@Composable
private fun Caption(text: String, maxWidth: androidx.compose.ui.unit.Dp) {
    val pop = remember(text) { androidx.compose.animation.core.Animatable(if (motionOn) 0.5f else 1f) }
    LaunchedEffect(text) { pop.animateTo(1f, androidx.compose.animation.core.spring(0.45f, 700f)) }
    Box(Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }) { Sign(text, size = 29.sp, color = Paints.Milk, maxWidth = maxWidth) }
}

private fun DrawScope.hud(game: Game, s: RaceSession, t: Long, art: Art, masks: MaskPainter) {
    val dp = 1.dp.toPx(); val sky = size.height * SKY; val band = (size.height - sky) / 2
    for ((lane, v) in s.view.lanes.withIndex()) {
        val left = lane == 0; val color = Paints.lane(lane)
        // Mask, name and score, one player per corner
        val box = Rect(if (left) 34 * dp else size.width - 104 * dp, 4 * dp, if (left) 104 * dp else size.width - 34 * dp, sky * 0.98f)
        val face = if (s.setups[lane].kind == InputKind.FACE && game.faceSeen(lane)) game.tracker.latest?.seats?.getOrNull(lane) else null
        if (face != null) with(masks) { mask(face, box, color, v.level) }
        val x = if (left) (if (face != null) 112 * dp else 40 * dp) else size.width - (if (face != null) 112 * dp else 40 * dp)
        val side = if (left) Align.LEFT else Align.RIGHT
        with(art) {
            sign("${v.outcomes.count { it == true }}", x, sky * 0.60f, 44 * dp, Paints.Milk, color, side)
            note(if (s.setups[lane].kind == InputKind.BOT) "Bot" else VEHICLES[lane], x, sky * 0.88f, 16 * dp, Paints.Milk, side, Paints.Ink)
        }
        // One bead per hurdle
        for ((i, o) in v.outcomes.withIndex()) {
            val bx = x + (if (left) 1 else -1) * (62 * dp + i * 17 * dp); val by = sky * 0.44f
            drawCircle(Paints.Ink, 7.4f * dp, Offset(bx, by))
            drawCircle(when (o) { true -> Paints.Parrot; false -> Paints.Vermilion; null -> Paints.Milk.copy(alpha = 0.55f) }, 5.4f * dp, Offset(bx, by))
            if (o == false) { drawLine(Paints.Milk, Offset(bx - 2.5f * dp, by - 2.5f * dp), Offset(bx + 2.5f * dp, by + 2.5f * dp), 1.8f * dp); drawLine(Paints.Milk, Offset(bx + 2.5f * dp, by - 2.5f * dp), Offset(bx - 2.5f * dp, by + 2.5f * dp), 1.8f * dp) }
        }
        // The live signal and the level that makes you jump
        val gx = 36 * dp; val gw = 15 * dp; val gt = sky + band * lane + band * 0.16f; val gh = band * 0.62f
        drawRect(Paints.Milk, Offset(gx, gt), Size(gw, gh))
        val lv = (v.level / 1.2f).coerceIn(0f, 1f)
        drawRect(if (v.level >= v.on) Paints.Marigold else color, Offset(gx, gt + gh * (1 - lv)), Size(gw, gh * lv))
        drawRect(Paints.Ink, Offset(gx, gt), Size(gw, gh), style = Stroke(2.5f * dp))
        val y = gt + gh * (1 - v.on / 1.2f); drawLine(Paints.Ink, Offset(gx - 5 * dp, y), Offset(gx + gw + 5 * dp, y), 3 * dp)
        val extra = s.setups[lane].handicapMs
        if (extra > 0) with(art) { note("Fair fight: +$extra ms", gx + gw + 10 * dp, sky + band * lane + band * 0.14f, 14 * dp, Paints.Milk, Align.LEFT, Paints.Ink) }
    }
}

private fun DrawScope.countdown(t: Long, art: Art) {
    val beat = Math.floorDiv(t, 1000L); val p = (t - beat * 1000) / 1000f
    val (word, color) = when (beat) { -3L -> "3" to Paints.Vermilion; -2L -> "2" to Paints.Marigold; -1L -> "1" to Paints.Parrot; 0L -> "Horn OK, go!" to Paints.Milk; else -> return }
    val pop = if (motionOn) 1 + (if (beat == 0L) 0.3f else 0.9f) * exp(-p * 11) else 1f
    val want = size.height * (if (beat == 0L) 0.26f else 0.52f)
    val s = minOf(want, want * size.width * 0.84f / art.width(word, want)) * pop
    with(art) { sign(word, size.width / 2, size.height * 0.56f + s * 0.34f, s, color) }
}

@Composable
private fun Debug(game: Game, fps: () -> Float, modifier: Modifier) {
    var text by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { while (true) { val k = game.tracker.stats
        text = "screen %.0f fps   camera %.0f fps   model %.0f ms %s   camera to jump %.0f ms".format(fps(), k.cameraFps, k.modelMs, if (k.gpu) "GPU" else "CPU", k.delayMs); kotlinx.coroutines.delay(400) } }
    Box(modifier.safe()) { Panel(band = null, pad = 4.dp) { Txt(text, size = 12.sp, bold = true) } }
}
