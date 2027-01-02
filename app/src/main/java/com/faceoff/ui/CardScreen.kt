package com.faceoff.ui

import android.Manifest
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.faceoff.Flag
import com.faceoff.core.MoveCard
import com.faceoff.extras.Share
import com.faceoff.extras.Swarm
import com.faceoff.game.Card
import com.faceoff.game.Game
import com.faceoff.game.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CardScreen(game: Game) {
    val c = game.card; val offer = c.offered; val setup = c.setup
    when {
        setup != null -> SetupOffer(game, setup)
        offer != null -> Offer(game, offer)
        c.scanning -> PermissionGate(Manifest.permission.CAMERA, "Turn on the camera", "The back camera reads the code. The picture is not saved or sent anywhere.", "Use the camera", "Go back", { c.scan(false) }) {
            ScanPane(game, if (c.forSetup) "Scan a setup" else "Scan a card", if (c.forSetup) "Hold the code on your friend's phone inside the frame" else "Hold the code side of the card inside the frame", c.trouble, c::read) { c.scan(false) }
        }
        else -> Wallet(game)
    }
}

@Composable
private fun Wallet(game: Game) {
    val c = game.card; val art = LocalArt.current; val context = LocalContext.current; val scope = rememberCoroutineScope(); val clock = rememberClock()
    val card = c.mine; var busy by remember { mutableStateOf(false) }
    Backdrop(Paints.Peacock, lerp(Paints.Peacock, Paints.Ink, 0.16f)) {
        Column(Modifier.fillMaxSize().safe(), Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Sign("Ishara Card", size = 38.sp)
                PlateButton("Done", color = Paints.Vermilion, size = 17.sp, slim = true) { game.go(Screen.ATTRACT) }
            }
            c.trouble?.let { Txt(it, bold = true, size = 17.sp, color = Paints.Marigold) }
            if (card == null) Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
                Panel(Modifier.weight(1f), pad = 18.dp) {
                    Txt("No movement on this phone yet", bold = true, size = 21.sp)
                    Txt("Teach it one and it can go on a card. Any phone with FaceOff scans the card and knows the movement at once.", Modifier.padding(top = 4.dp, bottom = 14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { if (game.flags[Flag.LEARN]) PlateButton("Teach it", size = 19.sp) { game.teachToTalk() }; PlateButton("Scan a card", color = Paints.Cobalt, size = 19.sp) { c.scan(true) } }
                }
                Canvas(Modifier.weight(0.6f).fillMaxHeight()) { movedFace(Offset(size.width / 2, size.height * 0.55f), size.height * 0.8f, "Brows up", clock.value) }
            } else {
                val cells = remember(card) { Swarm.qr(Card.address(card)) }
                Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                    Canvas(Modifier.weight(1f, false).aspectRatio(CARD_SHAPE).semantics { contentDescription = "Front of the card. ${card.owner} ${Card.cue(card.name)}" }) { cardFront(card, art, Rect(Offset.Zero, size), clock.value) }
                    Canvas(Modifier.weight(1f, false).aspectRatio(CARD_SHAPE).semantics { contentDescription = "Back of the card, with the code to scan" }) { cardBack(cells, art, Rect(Offset.Zero, size)) }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    NameField(c.owner, "Whose card? (optional)", 18, Modifier.width(230.dp), onChange = c::owner)
                    Spacer(Modifier.weight(1f))
                    PlateButton("Scan a card", color = Paints.Cobalt, size = 18.sp, slim = true) { c.scan(true) }
                    PlateButton(if (busy) "Painting" else "Share the card", size = 18.sp, slim = true, enabled = !busy) {
                        scope.launch { busy = true; val file = withContext(Dispatchers.Default) { runCatching { Share.picture(context, "ishara-card.png", cardPicture(card, Art(context))) }.getOrNull() }; busy = false; if (file != null) Share.send(context, file, "image/png", "Ishara Card") }
                    }
                }
            }
        }
    }
}

/** A card that arrived through a link. Nothing changes on this phone until someone says yes. */
@Composable
private fun Offer(game: Game, card: MoveCard) {
    val clock = rememberClock()
    Backdrop(Paints.Peacock, lerp(Paints.Peacock, Paints.Ink, 0.16f)) {
        Row(Modifier.align(Alignment.Center).safe(), Arrangement.spacedBy(22.dp), Alignment.CenterVertically) {
            Canvas(Modifier.size(210.dp, 250.dp)) { movedFace(Offset(size.width / 2, size.height * 0.55f), size.height * 0.84f, card.name, clock.value) }
            Panel(Modifier.width(430.dp), pad = 18.dp) {
                Sign(if (card.owner.isEmpty()) "A card arrived" else "${card.owner}'s card", size = 32.sp, color = Paints.Rani, maxWidth = 390.dp)
                Txt(Card.cue(card.name), bold = true, size = 20.sp)
                Txt("Use this movement for the talking board? The one saved on this phone stays saved.", Modifier.padding(top = 4.dp, bottom = 14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { PlateButton("Use the card", size = 20.sp) { game.card.use(card) }; TextButton("No, thanks") { game.card.refuse() } }
            }
        }
    }
}

/** One painted line to write a name on. */
@Composable
fun NameField(value: String, hint: String, max: Int, modifier: Modifier = Modifier, caps: KeyboardCapitalization = KeyboardCapitalization.Words, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current; var text by remember(hint) { mutableStateOf(value) }
    BasicTextField(text, { text = it.replace("\n", "").take(max); onChange(text) }, modifier.semantics { contentDescription = hint }, singleLine = true,
        textStyle = TextStyle(color = Paints.Ink, fontSize = 18.sp, fontFamily = Baloo, fontWeight = FontWeight(800)), cursorBrush = SolidColor(Paints.Rani),
        keyboardOptions = KeyboardOptions(capitalization = caps, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { focus.clearFocus() })) { inner ->
        Box(Modifier.heightIn(min = 48.dp).background(Paints.Milk).border(3.dp, Paints.Ink).padding(horizontal = 12.dp), Alignment.CenterStart) { if (text.isEmpty()) Txt(hint, size = 16.sp, color = lerp(Paints.Ink, Paints.Milk, 0.35f)); inner() }
    }
}
