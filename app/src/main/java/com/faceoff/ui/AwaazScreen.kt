package com.faceoff.ui

import android.Manifest
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.faceoff.Flag
import com.faceoff.core.Phrases
import com.faceoff.input.Move
import com.faceoff.game.Awaaz
import com.faceoff.game.Game
import com.faceoff.game.Screen

private val WORD_PAINT = listOf(Paints.Cobalt, Paints.Vermilion, Paints.Parrot, Paints.Rani)

/** A painted plate for each phrase, and one for the letters. The bulbs round the lit one go out as its turn runs down; a movement picks it. */
@Composable
fun AwaazScreen(game: Game) {
    var byTouch by remember { mutableStateOf(false) }
    if (byTouch || !game.awaaz.taught) Board(game, camera = false)
    else PermissionGate(Manifest.permission.CAMERA, "Turn on the camera", "Awaaz watches for your movement through the front camera. No picture is saved, shown or sent anywhere.",
        "Use the camera", "Tap the words instead", { byTouch = true }) { Board(game, camera = true) }
}

@Composable
private fun Board(game: Game, camera: Boolean) {
    val a = game.awaaz; val owner = LocalLifecycleOwner.current; val p = game.players[0]
    val masks = remember { MaskPainter() }
    var frame by remember { mutableLongStateOf(0L) }
    var seen by remember { mutableStateOf(false) }; var problem by remember { mutableStateOf<String?>(null) }
    if (camera) LaunchedEffect(Unit) { game.tracker.start(owner, 1) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { frame = it; a.tick(); seen = game.faceSeen(0); problem = game.tracker.error } }
    Backdrop(Paints.Night, lerp(Paints.Night, Paints.Ink, 0.45f), 0.17f, 0.5f) {
        if (a.page == Awaaz.Page.LETTERS) LettersPage(a, p, camera, seen, problem) { frame }
        else if (a.page == Awaaz.Page.EDIT) PhrasesPage(a)
        else Row(Modifier.fillMaxSize().safe(), Arrangement.spacedBy(18.dp)) {
            Column(Modifier.weight(0.3f).fillMaxHeight()) {
                Sign("Awaaz", size = 40.sp, color = Paints.Marigold)
                Canvas(Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = if (seen) "Your painted mask" else "No face in view" }) {
                    frame
                    val face = if (seen) game.tracker.latest?.seats?.getOrNull(0) else null
                    val area = Rect(size.width * 0.02f, 0f, size.width * 0.86f, size.height * 0.98f)
                    with(masks) { if (face != null) mask(face, area, if (a.said != null) Paints.Marigold else Paints.Rani, p.level) else emptyMask(area, Paints.Milk) }
                    val w = 16.dp.toPx(); val h = size.height * 0.7f; val x = size.width - w - 3.dp.toPx(); val top = size.height * 0.15f
                    val lv = if (face != null) (p.level / 1.2f).coerceIn(0f, 1f) else 0f; val on = h * (1 - p.settings.on / 1.2f)
                    drawRect(Paints.Milk, Offset(x, top), Size(w, h)); drawRect(if (p.level >= p.settings.on) Paints.Marigold else Paints.Rani, Offset(x, top + h * (1 - lv)), Size(w, h * lv))
                    drawRect(Paints.Ink, Offset(x, top), Size(w, h), style = Stroke(3.dp.toPx())); drawLine(Paints.Milk, Offset(x - 8.dp.toPx(), top + on), Offset(x + w, top + on), 3.dp.toPx())
                }
                Panel(Modifier.fillMaxWidth(), band = null, pad = 7.dp) {
                    when {
                        !a.taught -> { Txt("Teach it one movement", bold = true, size = 16.sp); Txt("Until then, tap a word to say it", size = 14.sp) }
                        a.note != null -> Txt(a.note!!, bold = true, size = 14.sp)
                        !camera -> Txt("Tap a word to say it", bold = true, size = 16.sp)
                        problem != null -> Txt(problem!!, bold = true, size = 14.sp)
                        !seen -> { Txt("Face the phone", bold = true, size = 16.sp); Txt("The lights wait for you", size = 14.sp) }
                        a.fit == Awaaz.Fit.REST -> { Txt("Relax your face", bold = true, size = 17.sp); Txt("Mouth closed", size = 14.sp) }
                        a.fit == Awaaz.Fit.MOVE -> { Txt(Move.cue(p.movement), bold = true, size = 17.sp); Txt(if (a.listening) "Start when you hear the drum" else "Now! Hold it", size = 14.sp) }
                        else -> { Txt(p.movement, bold = true, size = 17.sp, lines = 1); Txt(a.fitNote ?: game.borrowed?.let { if (it.owner.isEmpty()) "from a card" else "from ${it.owner}'s card" } ?: "picks the lit word", size = 14.sp, lines = 2) }
                    }
                }
            }
            Column(Modifier.weight(0.7f).fillMaxHeight(), Arrangement.spacedBy(12.dp)) {
                val plates = a.words + "Letters"
                for (row in plates.indices.chunked(if (plates.size <= 4) 2 else 3)) Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
                    for (i in row) ScanPlate(plates[i], if (i == a.words.size) Paints.Peacock else WORD_PAINT[i % WORD_PAINT.size], Modifier.weight(1f).fillMaxHeight(), most = 3, lit = { a.lit == i && a.taught && camera && seen && a.fit == null }, said = a.said == i, other = a.said != null && a.said != i, progress = a::progress, frame = { frame }) { if (i < a.words.size) a.say(i) else a.letters() }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    // A borrowed card needs three buttons of its own, and there isn't room for both.
                    if (a.taught && camera && game.borrowed == null) {
                        PlateButton("Slower", color = Paints.Cobalt, size = 16.sp, slim = true, enabled = a.pace > 0) { a.pace(a.pace - 1) }
                        PlateButton("Faster", color = Paints.Cobalt, size = 16.sp, slim = true, enabled = a.pace < Awaaz.PACES.lastIndex) { a.pace(a.pace + 1) }
                    }
                    if (game.borrowed != null) {
                        if (camera) PlateButton("Fit to me", color = Paints.Peacock, size = 16.sp, slim = true, enabled = a.fit == null && seen) { a.fit() }
                        var sure by remember { mutableStateOf(false) }
                        PlateButton(if (sure) "Replace mine?" else "Keep it", size = 16.sp, slim = true) { if (game.hasOwn && !sure) sure = true else game.keepCard() }
                        PlateButton("Put away", color = Paints.Cobalt, size = 16.sp, slim = true) { game.returnCard() }
                    } else if (game.flags[Flag.LEARN]) PlateButton(if (a.taught) "New movement" else "Teach it", color = if (a.taught) Paints.Peacock else Paints.Rani, size = 16.sp, slim = true) { game.teachToTalk() }
                    if (game.borrowed == null) PlateButton("Edit", Modifier.semantics { contentDescription = "Edit the words" }, color = Paints.Cobalt, size = 16.sp, slim = true) { a.edit() }
                    Spacer(Modifier.weight(1f))
                    PlateButton("Done", color = Paints.Vermilion, size = 16.sp, slim = true) { game.go(Screen.ATTRACT) }
                }
            }
        }
        SkipCorner(game::skip)
    }
}

/** One choice on a scanning board. It lights in its turn, and a tap works too. */
@Composable
internal fun ScanPlate(word: String, color: Color, modifier: Modifier, lit: () -> Boolean, said: Boolean, other: Boolean, progress: () -> Float, frame: () -> Long, saidAs: String = word, most: Int = 1, onClick: () -> Unit) {
    val art = LocalArt.current; val source = remember { MutableInteractionSource() }; val shown = if (said) saidAs else word
    val ways = remember(shown, most) { (1..most).map { Phrases.lines(shown, it) }.distinct() }
    Box(modifier.clickable(source, null, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = shown; if (said) liveRegion = LiveRegionMode.Assertive }
        .drawBehind {
            frame()
            val on = lit() && !other
            val paint = color.let { if (said) Paints.Marigold else if (on) it else lerp(it, Paints.Ink, if (other) 0.7f else 0.42f) }
            val depth = 9.dp.toPx(); val face = Size(size.width, size.height - depth); val r = CornerRadius(16.dp.toPx())
            drawRoundRect(Paints.Ink, Offset(0f, depth), face, r)
            drawRoundRect(paint, if (said) Offset(0f, depth * 0.7f) else Offset.Zero, face, r)
            val dy = if (said) depth * 0.7f else 0f
            drawRoundRect(Paints.Ink, Offset(0f, dy), face, r, style = Stroke(4.dp.toPx()))
            bulbs(Rect(0f, dy, face.width, dy + face.height), if (said) 1f else if (on) 1f - progress() else 0f)
            // A long phrase takes as many lines as make its letters biggest.
            val (words, s) = ways.map { l -> val want = face.height * (if (said) 0.52f else 0.44f) * (if (l.size == 1) 1f else 1.7f / l.size); l to minOf(want, want * face.width * 0.78f / l.maxOf { art.width(it, want) }) }.maxByOrNull { it.second }!!
            with(art) { words.forEachIndexed { n, w -> sign(w, face.width / 2, dy + face.height / 2 + s * (0.34f + (n - (words.size - 1) / 2f) * 1.08f), s, if (said) Paints.Vermilion else if (on) Paints.Milk else lerp(Paints.Milk, Paints.Ink, if (other) 0.6f else 0.3f), depth = s * 0.08f, shine = on || said) } }
        })
}

/** Bulbs round the edge of a plate, like a truck dressed for a wedding. They go out clockwise from the top left. */
private fun DrawScope.bulbs(plate: Rect, lit: Float) {
    val i = 13.dp.toPx(); val w = plate.width - i * 2; val h = plate.height - i * 2; val round = (w + h) * 2
    val n = (round / 27.dp.toPx()).toInt().coerceAtLeast(8)
    for (b in 0 until n) {
        val d = round * b / n
        val at = when { d < w -> Offset(d, 0f); d < w + h -> Offset(w, d - w); d < w * 2 + h -> Offset(w * 2 + h - d, h); else -> Offset(0f, round - d) } + Offset(plate.left + i, plate.top + i)
        val on = b >= n * (1 - lit)
        if (on) drawCircle(Color(0x55FFF4D6), 8.dp.toPx(), at)
        drawCircle(Paints.Ink, 5.dp.toPx(), at); drawCircle(if (on) Color(0xFFFFE9A0) else Color(0x40FFF4D6), 3.4.dp.toPx(), at)
    }
}
