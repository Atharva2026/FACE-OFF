package com.faceoff.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.faceoff.core.Act
import com.faceoff.core.BodyMove
import com.faceoff.core.Controls
import com.faceoff.core.Setup
import com.faceoff.extras.Share
import com.faceoff.extras.Swarm
import com.faceoff.game.Game
import com.faceoff.game.Khidki
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun kindOf(c: Controls) = when {
    c.sticks -> "Joysticks"
    c.phone -> "Phone"
    c.hands -> "Hands"
    c.map.values.any { it in listOf(Act.LEFT, Act.RIGHT, Act.UP, Act.DOWN) } -> "Face swipes"
    else -> "Taps"
}
private fun whose(s: Setup) = s.movement?.let { if (it.owner.isEmpty()) "a friend's movement" else "${it.owner}'s movement" }
private fun address(s: Setup) = "faceoff:" + s.code()

/** The list of saved setups. The line for a new name is at the top, above the keyboard. */
@Composable
internal fun SetupsPage(game: Game, k: Khidki) {
    val showing = k.showing
    if (showing != null) { ShowSetup(k, showing); return }
    val focus = LocalFocusManager.current; var name by remember { mutableStateOf("") }; var fresh by remember { mutableIntStateOf(0) }; var sure by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().safe(), Arrangement.spacedBy(9.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            key(fresh) { NameField("", "Name what is set now, like Mini Militia", 24, Modifier.weight(1f)) { name = it } }
            PlateButton("Save it", size = 16.sp, slim = true) { if (k.save(name)) { name = ""; fresh++; focus.clearFocus() } }
            PlateButton("Scan a setup", color = Paints.Cobalt, size = 16.sp, slim = true) { game.scanSetup() }
            PlateButton("Back", color = Paints.Vermilion, size = 16.sp, slim = true) { focus.clearFocus(); k.shelf(false) }
        }
        Txt(k.note ?: if (k.setups.isEmpty()) "Nothing saved yet" else "Pick one and its moves, rings and buttons come back", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, size = 16.sp, bold = true, color = Paints.Milk)
        if (k.setups.isEmpty()) Panel(Modifier.fillMaxWidth(), band = null) {
            Txt("One setup for each game", bold = true, size = 20.sp)
            Txt("Choose the moves, open the window over your game and drag the markers into place. Then come back here and give it a name. Next time you don't have to drag anything.")
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            for (s in k.setups) key(s.name) {
                val on = s.name == k.current?.name
                Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).drawBehind { drawRect(if (on) Paints.Marigold else Paints.Milk); drawRect(Paints.Ink, style = Stroke(3.dp.toPx())) }.padding(horizontal = 14.dp, vertical = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Txt(s.name, bold = true, size = 19.sp, lines = 1); Txt(listOfNotNull(kindOf(s.controls), whose(s), "in use now".takeIf { on }).joinToString(", "), size = 14.sp, lines = 1) }
                    PlateButton(if (on) "Go on" else "Use", Modifier.semantics { contentDescription = "Use ${s.name}" }, size = 16.sp, slim = true) { k.use(s) }
                    PlateButton("Share", Modifier.semantics { contentDescription = "Share ${s.name}" }, color = Paints.Peacock, size = 16.sp, slim = true) { k.show(s) }
                    PlateButton(if (sure == s.name) "Sure?" else "Delete", Modifier.semantics { contentDescription = if (sure == s.name) "Yes, delete ${s.name}" else "Delete ${s.name}" }, color = Paints.Cobalt, size = 16.sp, slim = true) { if (sure == s.name) { sure = null; k.remove(s) } else sure = s.name }
                }
            }
        }
    }
}

/** One setup as a code for a friend's phone. */
@Composable
private fun ShowSetup(k: Khidki, s: Setup) {
    val cells = remember(s) { Swarm.qr(address(s)) }; val context = LocalContext.current; val scope = rememberCoroutineScope(); var busy by remember { mutableStateOf(false) }
    val mine = k.setups.none { it.name == s.name && it.movement != null }        // otherwise it came with the setup
    Row(Modifier.fillMaxSize().safe(), Arrangement.spacedBy(22.dp), Alignment.CenterVertically) {
        Canvas(Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true).semantics { contentDescription = "The code for ${s.name}" }) { qr(cells, Rect(Offset.Zero, size)); drawRect(Paints.Ink, style = Stroke(5.dp.toPx())) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) {
            Sign(s.name, size = 36.sp, maxWidth = 340.dp)
            Panel(Modifier.fillMaxWidth(), band = null, pad = 12.dp) {
                Txt("On the other phone: Khidki, My setups, Scan a setup", bold = true, size = 17.sp)
                // What leaves the phone is said before it leaves.
                s.movement?.let { Txt("The code also carries ${if (mine) "your movement" else "the movement"}, ${it.name.lowercase()}, and no photo.", Modifier.padding(top = 3.dp), size = 15.sp) }
                Txt("On a screen of another shape the markers may need a small drag.", Modifier.padding(top = 3.dp), size = 15.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                PlateButton(if (busy) "Painting" else "Send as a picture", size = 18.sp, slim = true, enabled = !busy) {
                    scope.launch { busy = true; val file = withContext(Dispatchers.Default) { runCatching { Share.picture(context, "khidki-setup.png", setupPicture(s, Art(context))) }.getOrNull() }; busy = false; if (file != null) Share.send(context, file, "image/png", "Khidki setup") }
                }
                PlateButton("Back", color = Paints.Vermilion, size = 18.sp, slim = true) { k.show(null) }
            }
        }
    }
}

/** A friend's setup, with every move it holds, before it is taken. */
@Composable
internal fun SetupOffer(game: Game, s: Setup) {
    Backdrop(Paints.Peacock, lerp(Paints.Peacock, Paints.Ink, 0.16f)) {
        Row(Modifier.fillMaxSize().safe(), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(0.48f), Arrangement.spacedBy(12.dp)) {
                Sign(s.name, size = 36.sp, maxWidth = 320.dp)
                Txt(listOfNotNull("A Khidki setup: ${kindOf(s.controls).lowercase()}", whose(s)?.let { "with $it" }).joinToString(", "), bold = true, size = 18.sp, color = Paints.Milk)
                Txt(game.card.trouble ?: "It is added to your setups. The ones you have stay as they are, and so does your own movement.", size = 16.sp, color = if (game.card.trouble == null) Paints.Milk else Paints.Marigold)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { PlateButton("Add and use it", size = 19.sp) { game.card.take() }; PlateButton("No, thanks", color = Paints.Cobalt, size = 16.sp, slim = true) { game.card.refuse() } }
            }
            Panel(Modifier.weight(0.52f).heightIn(max = 320.dp), band = null, pad = 14.dp) {
                Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(5.dp)) {
                    Txt("What it does", bold = true, size = 18.sp)
                    if (s.controls.sticks) Txt("Two fists hold the joysticks", size = 16.sp)
                    if (s.controls.hands) {
                        Txt("Hand swipes move the character", size = 16.sp)
                        Txt("Pinch thumb and index finger to tap", size = 16.sp)
                    }
                    for (m in s.controls.moves) Row(Modifier.fillMaxWidth()) {
                        Txt(if (m == BodyMove.TAUGHT) s.movement?.name ?: "Your own move" else m.say, Modifier.weight(1f), size = 16.sp); Txt(s.controls.map.getValue(m).label, bold = true, size = 16.sp)
                    }
                }
            }
        }
    }
}

private fun setupPicture(s: Setup, art: Art): Bitmap {
    val w = 1080; val h = 1440; val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    CanvasDrawScope().draw(Density(2f), LayoutDirection.Ltr, Canvas(b.asImageBitmap()), Size(w.toFloat(), h.toFloat())) {
        drawRect(Paints.Cobalt); truckBand(0f, 46f, flip = true); truckBand(h - 46f, 46f)
        with(art) {
            sign(s.name, w / 2f, 190f, minOf(120f, 120f * 900f / width(s.name, 120f)), Paints.Marigold)
            note("A Khidki setup", w / 2f, 262f, 46f, Paints.Milk, Align.CENTER)
            note("FaceOff app: Khidki, My setups, Scan a setup", w / 2f, 1330f, 42f, Paints.Milk, Align.CENTER)
        }
        qr(Swarm.qr(address(s)), Rect(60f, 300f, 1020f, 1260f)); drawRect(Paints.Ink, Offset(60f, 300f), Size(960f, 960f), style = Stroke(10f))
    }
    return b
}
