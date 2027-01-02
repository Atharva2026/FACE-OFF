package com.faceoff.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.faceoff.extras.Share
import com.faceoff.game.Game
import com.faceoff.game.Screen
import com.faceoff.game.Shakal
import com.faceoff.game.Shakal.Stage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.sin

/** The glass wall of a photo studio. Make a face, and whoever is making it too comes to the front. */
@Composable
fun ShakalScreen(game: Game) {
    val s = game.shakal
    val pick = rememberLauncherForActivityResult(PickMultipleVisualMedia(Shakal.PICK)) { s.read(it) }
    val choose = { pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
    if (s.stage == Stage.PICK || s.stage == Stage.READING) Counter(game, choose)
    else PermissionGate(Manifest.permission.CAMERA, "Turn on the camera", "Your face picks the photo, read through the front camera. No camera picture is saved, shown or sent anywhere.", "Use the camera", "Go back", { game.go(Screen.ATTRACT) }) { Studio(game, choose) }
}

private val STUDIO = Color(0xFF0E5A4E)

@Composable
private fun Counter(game: Game, choose: () -> Unit) {
    val s = game.shakal; val clock = rememberClock()
    Backdrop(STUDIO, lerp(STUDIO, Paints.Ink, 0.2f), 0.72f, 0.5f) {
        Row(Modifier.fillMaxSize().safe(), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
            Panel(Modifier.weight(1f), pad = 18.dp) {
                Sign("Wahi Shakal", size = 42.sp, color = Paints.Rani)
                if (s.stage == Stage.READING) {
                    Txt("Looking at photo ${(s.done + 1).coerceAtMost(s.total)} of ${s.total}", Modifier.padding(vertical = 8.dp), bold = true, size = 19.sp)
                    Canvas(Modifier.fillMaxWidth().height(18.dp)) { drawRect(Paints.Milk); stripes(Offset.Zero, Size(size.width * s.done / s.total.coerceAtLeast(1), size.height), Paints.Rani, Paints.Marigold, 14f); drawRect(Paints.Ink, style = Stroke(3.dp.toPx())) }
                    TextButton("Stop") { s.close() }
                } else {
                    Txt("Pick photos of your friends and family. Make a face, and the photo with that face comes up.", size = 18.sp)
                    s.news?.let { Txt(it, Modifier.padding(top = 6.dp), bold = true, size = 17.sp, color = Paints.Vermilion) }
                    Txt("The photos are read on this phone and forgotten when FaceOff closes.", Modifier.padding(top = 6.dp, bottom = 14.dp), size = 15.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { PlateButton("Pick photos", size = 22.sp, onClick = choose); PlateButton("Done", color = Paints.Vermilion, size = 17.sp, slim = true) { game.go(Screen.ATTRACT) } }
                }
            }
            Canvas(Modifier.weight(0.8f).fillMaxHeight()) { studioWall(clock.value) }
        }
    }
}

/** Three frames, three people pulling the same face in turn. */
internal fun DrawScope.studioWall(t: Float) {
    val moves = listOf("smile", "mouth open", "pout", "cheek puff"); val m = moves[(t / 3.2f).toInt() % moves.size]; val h = size.height
    for ((i, p) in listOf(Triple(0.27f, 0.33f, -4f), Triple(0.73f, 0.4f, 3f), Triple(0.47f, 0.75f, 1.5f)).withIndex()) {
        val w = minOf(size.width * 0.4f, h * 0.44f); val c = Offset(size.width * p.first, h * p.second)
        rotate(p.third, c) { val r = Rect(c.x - w / 2, c.y - w / 2, c.x + w / 2, c.y + w / 2); mount(r); drawRect(listOf(Paints.Marigold, Paints.Peacock, SKY_BLUE)[i], Offset(r.left + w * 0.07f, r.top + w * 0.07f), Size(w * 0.86f, w * 0.86f)); movedFace(Offset(c.x, c.y + w * 0.04f), w * 0.74f, m, t) }
    }
}

/** A print on card with black corners, the way studios hand them over. */
private fun DrawScope.mount(r: Rect) {
    drawRect(Paints.Ink, Offset(r.left + 5.dp.toPx(), r.top + 6.dp.toPx()), r.size); drawRect(Paints.Milk, r.topLeft, r.size); drawRect(Paints.Ink, r.topLeft, r.size, style = Stroke(3.dp.toPx()))
}

@Composable
private fun Studio(game: Game, choose: () -> Unit) {
    val s = game.shakal; val owner = LocalLifecycleOwner.current; val context = LocalContext.current; val scope = rememberCoroutineScope(); val mask = remember { MaskPainter() }; val clock = rememberClock()
    LaunchedEffect(Unit) { game.tracker.start(owner, 1) }
    var frame by remember { mutableLongStateOf(0L) }; var seen by remember { mutableStateOf(false) }; var problem by remember { mutableStateOf<String?>(null) }; var percent by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { frame = it; s.tick(); seen = game.faceSeen(0); problem = game.tracker.error; percent = (s.alike * 100).toInt() } }
    val prints = remember(s.faces) { s.faces.map { it.picture.asImageBitmap() } }
    val on = s.stage == Stage.LIVE
    Backdrop(STUDIO, lerp(STUDIO, Paints.Ink, 0.2f), 0.6f, 0.5f) {
        Row(Modifier.fillMaxSize().safe(), Arrangement.spacedBy(18.dp)) {
            Column(Modifier.weight(0.26f).fillMaxHeight(), Arrangement.spacedBy(6.dp)) {
                Sign("Wahi Shakal", size = 30.sp, maxWidth = 175.dp)
                Canvas(Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = if (seen) "Your painted mask" else "No face in view" }) {
                    frame; val face = if (seen) game.tracker.latest?.seats?.getOrNull(0) else null; val area = Rect(Offset.Zero, size)
                    with(mask) { if (face != null) mask(face, area, Paints.Rani, if (on) s.alike else 0f) else emptyMask(area, Paints.Milk) }
                }
                Panel(Modifier.fillMaxWidth(), band = null, pad = 8.dp) {
                    Txt(problem ?: if (!seen) "Face the phone" else if (on) "Make any face" else if (s.openMouth) "Close your mouth first" else "Relax your face, mouth closed. ${s.left}", bold = true, size = 17.sp)
                    Txt(s.news ?: "${s.faces.size} faces to pick from", size = 14.sp, lines = 2)
                }
            }
            Canvas(Modifier.weight(0.42f).fillMaxHeight().semantics { contentDescription = "The photo whose face is most like yours" }) {
                frame; val side = minOf(size.width, size.height - 44.dp.toPx()) * 0.96f; val c = Offset(size.width / 2, 6.dp.toPx() + side / 2)
                rotate(if (motionOn) sin(clock.value * 0.8f) * 0.7f - 1f else -1f, c) {
                    val r = Rect(c.x - side / 2, c.y - side / 2, c.x + side / 2, c.y + side / 2); mount(r); val b = side * 0.045f; val inner = Rect(r.left + b, r.top + b, r.right - b, r.bottom - b)
                    val first = s.order.firstOrNull()?.let(prints::getOrNull)
                    if (on && first != null) print(first, inner) else drawRect(lerp(STUDIO, Paints.Ink, 0.5f), inner.topLeft, inner.size)
                }
                if (on) { val w = side; val h = 16.dp.toPx(); val at = Offset(c.x - w / 2, size.height - h - 4.dp.toPx()); drawRect(Paints.Milk, at, Size(w, h)); stripes(at, Size(w * s.alike, h), Paints.Rani, Paints.Marigold, 14f); drawRect(Paints.Ink, at, Size(w, h), style = Stroke(3.dp.toPx())) }
            }
            Column(Modifier.weight(0.32f).fillMaxHeight(), Arrangement.spacedBy(8.dp)) {
                Panel(Modifier.fillMaxWidth(), band = null, pad = 7.dp) { Txt(if (on) "$percent% alike" else "Wait for it", bold = true, size = 19.sp); if (on) Txt("compares expressions, not people", size = 12.sp, lines = 2) }
                Canvas(Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = "The next closest photos" }) {
                    frame; val next = if (on) s.order.drop(1) else emptyList(); val n = Shakal.SHOWN - 1; val d = minOf(size.width / n - 6.dp.toPx(), size.height * 0.9f)
                    for ((i, k) in next.withIndex()) { val r = Rect(Offset(i * (d + 6.dp.toPx()), (size.height - d) / 2), Size(d, d)); mount(r); val b = d * 0.05f; prints.getOrNull(k)?.let { print(it, Rect(r.left + b, r.top + b, r.right - b, r.bottom - b)) } }
                }
                if (on) PlateButton("Share this one", size = 15.sp, slim = true) { s.order.firstOrNull()?.let(s.faces::getOrNull)?.let { f -> scope.launch { val file = withContext(Dispatchers.IO) { runCatching { Share.picture(context, "wahi-shakal.png", f.picture) }.getOrNull() }; if (file != null) Share.send(context, file, "image/png", "Share this photo") } } }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (on) PlateButton("Relax", color = Paints.Peacock, size = 15.sp, slim = true) { s.relax() }
                    if (s.faces.size < Shakal.MOST) PlateButton("Add photos", color = Paints.Cobalt, size = 15.sp, slim = true, onClick = choose)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { PlateButton("Done", color = Paints.Vermilion, size = 15.sp, slim = true) { game.go(Screen.ATTRACT) }; TextButton("Forget all", color = Paints.Milk) { s.forget() } }
            }
        }
        SkipCorner(game::skip)
    }
}

private fun DrawScope.print(p: ImageBitmap, r: Rect) = drawImage(p, dstOffset = IntOffset(r.left.toInt(), r.top.toInt()), dstSize = IntSize(r.width.toInt(), r.height.toInt()))
