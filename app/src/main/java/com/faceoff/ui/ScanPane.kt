package com.faceoff.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.faceoff.game.Game
import com.faceoff.input.QrReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Aim at a code, or pick a picture of one. [onText] says whether the code was used. Until it is, looking goes on,
 * and [trouble] tells the person what was wrong.
 */
@Composable
fun ScanPane(game: Game, title: String, line: String, trouble: String?, onText: (String?) -> Boolean, onBack: () -> Unit) {
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current; val rotation = LocalView.current.display?.rotation ?: 0
    val reader = remember { QrReader(context) }; val scope = rememberCoroutineScope(); val clock = rememberClock()
    val use by rememberUpdatedState(onText); var done by remember { mutableStateOf(false) }; var tried by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }
    fun take(text: String?) { if (done || text != null && text == tried) return; tried = text; done = use(text); if (!done) game.buzz(40, 120) }
    DisposableEffect(rotation) { game.tracker.stop(); reader.start(owner, rotation) { take(it) }; onDispose { reader.stop() } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { busy = true; val text = withContext(Dispatchers.Default) { QrReader.read(context, uri) }; busy = false; tried = null; take(text) }
    }
    Backdrop(Paints.Cobalt, lerp(Paints.Cobalt, Paints.Ink, 0.2f)) {
        Row(Modifier.fillMaxSize().safe(), Arrangement.spacedBy(22.dp), Alignment.CenterVertically) {
            Canvas(Modifier.fillMaxHeight().aspectRatio(1.1f, matchHeightConstraintsFirst = true).semantics { contentDescription = "What the back camera sees" }) {
                val b = 9.dp.toPx(); drawRect(Paints.Ink)
                reader.view?.let { v ->
                    val k = maxOf((size.width - b * 2) / v.width, (size.height - b * 2) / v.height); val w = (v.width * k).toInt(); val h = (v.height * k).toInt()
                    clipRect(b, b, size.width - b, size.height - b) { drawImage(v, dstOffset = IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt()), dstSize = IntSize(w, h)) }
                }
                // A truck's wing mirror: marigold bulbs run round whatever is caught in it
                drawRect(Paints.Marigold, style = Stroke(b)); drawRect(Paints.Ink, Offset(b, b), Size(size.width - b * 2, size.height - b * 2), style = Stroke(3.dp.toPx()))
                val n = 34; for (i in 0 until n) { val round = (size.width + size.height) * 2; val d = round * i / n; val at = when { d < size.width -> Offset(d, b / 2); d < size.width + size.height -> Offset(size.width - b / 2, d - size.width); d < size.width * 2 + size.height -> Offset(size.width * 2 + size.height - d, size.height - b / 2); else -> Offset(b / 2, round - d) }
                    drawCircle(if ((i + (clock.value * 6).toInt()) % 3 == 0) Paints.Milk else Paints.Vermilion, 2.6.dp.toPx(), at) }
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) {
                Sign(title, size = 38.sp, maxWidth = 330.dp)
                Panel(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, band = null, pad = 12.dp) { Txt(reader.error ?: (if (busy) "Looking for a code in the picture" else trouble) ?: line, bold = true, size = 17.sp) }
                PlateButton("Use a picture", color = Paints.Peacock, size = 19.sp, enabled = !busy) { pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
                PlateButton("Back", color = Paints.Vermilion, size = 17.sp, slim = true, onClick = onBack)
            }
        }
    }
}
