package com.faceoff.ui

import android.media.MediaPlayer
import android.widget.VideoView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.faceoff.Flag
import com.faceoff.extras.Reel
import com.faceoff.game.Game
import com.faceoff.game.InputKind
import com.faceoff.game.Screen
import com.faceoff.game.VEHICLES
import com.faceoff.voice.Fx
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun ResultsScreen(game: Game) {
    val round = game.rounds.lastOrNull()
    if (round == null) { LaunchedEffect(Unit) { game.go(Screen.ATTRACT) }; return }
    val art = LocalArt.current; val painter = remember { RacePainter(art) }; val clock = rememberClock()
    val w = round.winner; val color = if (w == null) Paints.Cobalt else Paints.lane(w)
    var reel by remember { mutableStateOf(false) }
    LaunchedEffect(round) { game.narrate() }
    Backdrop(color, lerp(color, Paints.Ink, 0.16f), 0.24f, 0.5f) {
        Row(Modifier.fillMaxSize().safe(), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
            BoxWithConstraints(Modifier.weight(0.36f).fillMaxHeight()) {
                Canvas(Modifier.fillMaxSize()) {
                    val t = (clock.value * 1000).toLong(); val who = if (w == null) listOf(0, 1) else listOf(w)
                    for ((n, i) in who.withIndex()) {
                        val k = minOf(size.width / (if (who.size == 1) 112f else 212f), size.height / 128f)
                        val hop = kotlin.math.abs(kotlin.math.sin(clock.value * 3.2f + n)) * 16 * k
                        val x = if (who.size == 1) size.width / 2 else size.width * (0.26f + 0.49f * n)
                        drawOval(Paints.Ink.copy(alpha = 0.35f), Offset(x - 46 * k, size.height * 0.95f - 4 * k), Size(92 * k, 9 * k))
                        translate(x, size.height * 0.95f - hop) { scaleBy(k) { with(painter) { vehicle(i, t, hop / (16 * k), 0f, false) } } }
                    }
                }
                val title = if (w == null) "It's a draw!" else if (round.kinds[w] == InputKind.BOT) "Bot wins!" else "${VEHICLES[w]} wins!"
                Sign(title, Modifier.align(Alignment.TopCenter), size = 50.sp, color = Paints.Marigold, maxWidth = maxWidth)
            }
            Column(Modifier.weight(0.64f).fillMaxHeight().verticalScroll(rememberScrollState()), Arrangement.spacedBy(9.dp, Alignment.CenterVertically)) {
                Panel(Modifier.fillMaxWidth(), pad = 10.dp) { Table(game) }
                // What the log says, and what the loser says. Only the excuse is made up, and it says so.
                Panel(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, band = null, pad = 9.dp) {
                    val who = game.excuser(round); val coach = game.coach
                    if (coach == null) Txt(game.roast ?: "", size = 17.sp, bold = true)
                    game.excuse?.let { Txt("“$it.”", size = 19.sp, bold = true, color = Paints.Rani); Txt("${if (who == null) "The" else if (round.kinds[who] == InputKind.BOT) "The bot's" else "${VEHICLES[who]}'s"} excuse, made up just now by the AI on this phone", size = 13.sp) }
                    if (coach != null) { Txt("Asli wajah: $coach", size = 17.sp, bold = true); Txt("Measured from your race", size = 13.sp) }
                }
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (game.flags[Flag.ROAR] || game.flags[Flag.SWARM]) PlateButton("One last hurdle", color = Paints.Vermilion, size = 16.sp, slim = true) { game.go(Screen.ROAR) }
                    PlateButton("New players", color = Paints.Cobalt, size = 16.sp, slim = true) { game.go(Screen.ATTRACT) }
                    if (game.flags[Flag.REEL]) PlateButton("Make the reel", color = Paints.Parrot, size = 16.sp, slim = true) { reel = true }
                    if (game.people.any { round.scores[it].cost > 0 }) PlateButton(if (w == null) "What went wrong?" else "Why did I lose?", color = Paints.Marigold, size = 16.sp, slim = true) { game.askCoach() }
                    PlateButton("Race again", color = Paints.Night, size = 16.sp, slim = true) { game.race(true) }
                }
            }
        }
        if (reel) ReelDialog(game) { reel = false }
        SkipCorner(game::skip)
    }
}

/** Each race played, first to last. Straight from the logs. */
@Composable
private fun Table(game: Game) {
    val head = listOf("Cleared", "Late", "No jump", "Accidental"); val wide = listOf(60.dp, 42.dp, 62.dp, 76.dp)
    Row(Modifier.fillMaxWidth()) { Spacer(Modifier.weight(1f)); head.forEachIndexed { n, h -> Txt(h, Modifier.width(wide[n]), size = 13.5.sp, bold = true, align = TextAlign.End) } }
    val rounds = game.rounds.takeLast(2)
    for (r in rounds) for (i in r.kinds.indices) {
        val s = r.scores[i]; val name = if (r.kinds[i] == InputKind.BOT) "Bot" else VEHICLES[i]
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(14.dp)) { drawCircle(Paints.Ink); drawCircle(Paints.lane(i), size.width * 0.36f) }
            Txt("$name, ${if (r.rematch) "rematch" else "race"}", Modifier.weight(1f).padding(start = 7.dp), size = 15.sp, lines = 1)
            listOf("${s.cleared} of ${r.log.hurdles.size}", "${s.late}", "${s.noJump}", "${s.accidental}").forEachIndexed { n, h -> Txt(h, Modifier.width(wide[n]), size = 15.sp, bold = true, align = TextAlign.End) }
        }
    }
}

@Composable
private fun BoxScope.ReelDialog(game: Game, close: () -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope(); val art = LocalArt.current
    val reel = remember { Reel(context.applicationContext, game.sound) }; val painter = remember { RacePainter(art) }
    var done by remember { mutableFloatStateOf(0f) }; var file by remember { mutableStateOf<File?>(null) }
    var error by remember { mutableStateOf(false) }; var saved by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) {
        val from = game.reelFrom ?: game.rounds.lastOrNull() ?: return@LaunchedEffect
        try { file = reel.make(from) { done = it }; game.sound.play(Fx.BELL) }
        catch (e: CancellationException) { throw e }
        catch (e: Throwable) { android.util.Log.e("Reel", "encode", e); error = true }
    }
    androidx.activity.compose.BackHandler(onBack = close)
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Paints.Ink.copy(alpha = 0.93f)) }.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }, Alignment.Center) {
        val f = file
        when {
            error -> Panel(pad = 20.dp) { Sign("No reel this time", size = 34.sp, color = Paints.Rani); Txt("This phone's video encoder stopped. The race is still saved in the Garage.", Modifier.padding(bottom = 12.dp)); PlateButton("Close", onClick = close) }
            f == null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Sign("Painting your reel", size = 42.sp, color = Paints.Marigold)
                Canvas(Modifier.padding(top = 10.dp).size(480.dp, 92.dp)) {
                    val y = size.height * 0.9f; val k = size.height * 0.8f / 80f
                    drawLine(Paints.Milk, Offset(0f, y), Offset(size.width, y), 8f); drawLine(Paints.Rani, Offset(0f, y), Offset(size.width * done, y), 8f)
                    translate(50 * k + (size.width - 100 * k) * done, y) { scaleBy(k) { with(painter) { vehicle(0, (done * 6000).toLong(), 0f, 0f, false) } } }
                }
                TextButton("Cancel", color = Paints.Milk, onClick = close)
            }
            else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                AndroidView({ c -> VideoView(c).apply { setVideoPath(f.path); setOnPreparedListener { m: MediaPlayer -> m.isLooping = true; start() }; setOnErrorListener { _, _, _ -> true } } },
                    Modifier.fillMaxHeight(0.92f).aspectRatio(9f / 16f), onRelease = { it.stopPlayback() })
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Sign("Your reel", size = 42.sp, color = Paints.Marigold)
                    Txt("12 seconds, drawn from the race. No faces in it.", color = Paints.Milk)
                    PlateButton("Share") { reel.share(context, f) }
                    if (android.os.Build.VERSION.SDK_INT >= 29) PlateButton(when (saved) { true -> "Saved to gallery"; false -> "Couldn't save, try again"; null -> "Save to gallery" }, color = Paints.Cobalt, size = 19.sp, enabled = saved != true) { scope.launch { saved = reel.saveToGallery(f) } }
                    TextButton("Close", color = Paints.Milk, onClick = close)
                }
            }
        }
    }
}
