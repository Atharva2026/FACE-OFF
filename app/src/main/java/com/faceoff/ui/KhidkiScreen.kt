package com.faceoff.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.faceoff.core.Act
import com.faceoff.core.BodyMove
import com.faceoff.core.Controls
import com.faceoff.core.Firm
import com.faceoff.extras.KhidkiService
import com.faceoff.extras.TapService
import com.faceoff.game.Game
import com.faceoff.game.Khidki
import com.faceoff.game.Screen

private val SWIPING = setOf(Act.LEFT, Act.RIGHT, Act.UP, Act.DOWN)

/** Practise the moves here, choose what they do, then open the window over another game. */
@Composable
fun KhidkiScreen(game: Game) {
    PermissionGate(Manifest.permission.CAMERA, "Turn on the camera", "Khidki watches your head and face, and plays your game with them. No picture is saved, shown or sent anywhere.",
        "Use the camera", "Back", { game.go(Screen.ATTRACT) }) { Workshop(game) }
}

@Composable
private fun Workshop(game: Game) {
    val k = game.khidki; val owner = LocalLifecycleOwner.current; val masks = remember { MaskPainter() }
    var frame by remember { mutableLongStateOf(0L) }
    var line by remember { mutableStateOf("") }; var problem by remember { mutableStateOf<String?>(null) }
    val floating = KhidkiService.running; val swipes = k.controls.map.values.any { it in SWIPING }
    // The floating window gives the camera back only once it is down.
    LaunchedEffect(floating) { if (!floating) { k.open(); game.tracker.start(owner, 1) } }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos {
            frame = it; problem = game.tracker.error
            line = when {
                k.phase == Khidki.Phase.NO_FACE -> "Come into view"
                k.phase == Khidki.Phase.LEARNING -> "Sit normally and look at the phone"
                k.lastActAt > 0 && SystemClock.elapsedRealtime() - k.lastActAt < 1400 -> k.lastAct.label + "!"
                else -> "Now try each move"
            }
        }
    }
    Backdrop(Paints.Peacock, lerp(Paints.Peacock, Paints.Cobalt, 0.35f), 0.17f, 0.5f) {
        Row(Modifier.fillMaxSize().safe(), Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(0.36f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Sign("Khidki", size = 38.sp, color = Paints.Marigold)
                Canvas(Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = "You, in the window" }) {
                    frame
                    val face = k.face; val flash = if (k.lastActAt == 0L) 0f else 1f - (SystemClock.elapsedRealtime() - k.lastActAt) / 500f
                    khidki(Rect(Offset.Zero, size), if (face == null) 0.5f else 1f, k.lastAct, flash) { r -> with(masks) { if (face != null) mask(face, r.inflate(r.width * 0.12f), Paints.Rani, flash.coerceIn(0f, 1f)) else emptyMask(r, Paints.Milk) } }
                }
                Panel(Modifier.padding(top = 8.dp).fillMaxWidth(), band = null, pad = 8.dp) { Txt(problem ?: line, Modifier.fillMaxWidth(), bold = true, size = 17.sp, align = TextAlign.Center) }
            }
            Column(Modifier.weight(0.64f).fillMaxHeight()) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Kind("Swipe games", "Like Subway Surfers", swipes) { k.controls = Controls.SWIPES.copy(firm = k.controls.firm) }
                    Kind("One-tap games", "Like Dino", !swipes) { k.controls = Controls.ONE_TAP.copy(firm = k.controls.firm) }
                    Spacer(Modifier.weight(1f))
                    PlateButton("Done", size = 18.sp, slim = true) { game.go(Screen.ATTRACT) }
                }
                Panel(Modifier.padding(top = 10.dp).weight(1f).fillMaxWidth(), band = null, pad = 10.dp) { Moves(game) { frame } }
                Row(Modifier.padding(top = 10.dp).fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Txt("Use it with offline games. Online games may not allow it.", Modifier.weight(1f), size = 14.sp, color = Paints.Milk)
                    if (problem != null) PlateButton("Try again", size = 20.sp) { game.tracker.stop(); game.tracker.start(owner, 1) } else NextStep(k)
                }
            }
        }
    }
}

@Composable
private fun Kind(title: String, detail: String, on: Boolean, pick: () -> Unit) {
    Column(Modifier.clickable(role = Role.RadioButton, onClick = pick).drawBehind {
        drawRect(Paints.Ink, Offset(3.dp.toPx(), 4.dp.toPx()), size); drawRect(if (on) Paints.Marigold else Paints.Milk); drawRect(Paints.Ink, style = androidx.compose.ui.graphics.drawscope.Stroke((if (on) 3.5f else 2f).dp.toPx()))
    }.padding(horizontal = 14.dp, vertical = 6.dp).semantics { contentDescription = if (on) "$title, chosen" else title }) { Txt(title, bold = true, size = 17.sp); Txt(detail, size = 14.sp) }
}

/** Every move with what it does. The bar behind each one fills as the player does it. */
@Composable
private fun Moves(game: Game, frame: () -> Long) {
    val k = game.khidki; val c = k.controls; var more by remember { mutableStateOf(false) }
    val taught = remember { game.gestures.load(0)?.first }
    val steer = if (c.byBody) listOf(BodyMove.LEAN_LEFT, BodyMove.LEAN_RIGHT) else listOf(BodyMove.TILT_LEFT, BodyMove.TILT_RIGHT)
    val extra = listOfNotNull(BodyMove.POUT, BodyMove.SMILE, BodyMove.TAUGHT.takeIf { taught != null })
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
        for (m in steer + BodyMove.BROWS + BodyMove.MOUTH + BodyMove.SHOUT + extra.filter { more || (c.map[it] ?: Act.NONE) != Act.NONE }) key(m) {
            val act = c.map[m] ?: Act.NONE; val say = if (m == BodyMove.TAUGHT) "Your own move: $taught" else m.say
            val next = { k.controls = k.controls.set(m, Act.entries[(act.ordinal + 1) % Act.entries.size]) }
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = next).clearAndSetSemantics { contentDescription = "$say, ${act.label}"; role = Role.Button; onClick("Change") { next(); true } }.drawBehind {
                frame(); val v = if (k.phase == Khidki.Phase.WATCHING) (k.board.level(m) / c.firm.on).coerceIn(0f, 1f) else 0f
                drawRect(Paints.Ink.copy(alpha = 0.08f)); if (v > 0.02f) drawRect(if (v >= 1f) Paints.Marigold else Paints.Marigold.copy(alpha = 0.45f), size = Size(size.width * v, size.height))
            }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Txt(say, bold = true, size = 17.sp); if (m == BodyMove.SHOUT) Txt("Works once the window is open", size = 14.sp) }
                Canvas(Modifier.size(26.dp)) { arrow(act, center, size.minDimension * 0.4f, Paints.Rani, 1.6.dp.toPx()) }
                Txt(act.label, Modifier.padding(start = 10.dp).width(104.dp), bold = act != Act.NONE, size = 16.sp)
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            TextButton(if (c.byBody) "Steer with: body" else "Steer with: head") { k.controls = k.controls.steer(!k.controls.byBody) }
            TextButton("Feel: ${c.firm.label}") { k.controls = k.controls.copy(firm = Firm.entries[(c.firm.ordinal + 1) % Firm.entries.size]) }
            if (!more) TextButton("More moves") { more = true }
        }
        Txt("Tap a move to change what it does.", Modifier.padding(start = 10.dp), size = 14.sp)
    }
}

/** One button. It always says the one thing that is left to do. */
@Composable
private fun NextStep(k: Khidki) {
    val context = LocalContext.current
    fun has(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    var asked by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf(false) }; var stuck by remember { mutableStateOf(false) }
    val open = { stuck = false; opening = true; KhidkiService.start(context) }
    // FaceOff steps back only once the window is really up, so nobody is left looking at an empty home screen.
    LaunchedEffect(opening, KhidkiService.running) {
        if (!opening) return@LaunchedEffect
        if (KhidkiService.running) { opening = false; (context as? Activity)?.moveTaskToBack(true) } else { kotlinx.coroutines.delay(3000); opening = false; stuck = true }
    }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { asked = true }
    val notes = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { open() }      // it works without the notification too
    when {
        BodyMove.SHOUT in k.controls.moves && !asked && !has(Manifest.permission.RECORD_AUDIO) -> PlateButton("Let it hear a shout", color = Paints.Cobalt, size = 20.sp) { mic.launch(Manifest.permission.RECORD_AUDIO) }
        !TapService.connected -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Txt("If Android says it's restricted: FaceOff's app info, three dots, Allow restricted settings.", Modifier.widthIn(max = 210.dp), size = 14.sp, color = Paints.Milk)
            PlateButton("Switch on in Accessibility", color = Paints.Cobalt, size = 18.sp) { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (stuck) Txt("The window didn't open. Switch FaceOff off and on in Accessibility, then try again.", Modifier.widthIn(max = 230.dp), size = 14.sp, color = Paints.Milk)
            PlateButton("Open the window", color = Paints.Rani, size = 23.sp) { if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS)) notes.launch(Manifest.permission.POST_NOTIFICATIONS) else open() }
        }
    }
}

/** The window in the wall of the start screen. Every few seconds somebody looks out. */
@Composable
fun KhidkiSign(modifier: Modifier, onClick: () -> Unit) {
    val art = LocalArt.current; val clock = rememberClock()
    Canvas(modifier.size(278.dp, 66.dp).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = "Khidki, play any game with your face" }) {
        val t = clock.value % 6f; val open = if (!motionOn) 1f else ((t - 0.8f) / 0.5f).coerceIn(0f, 1f) * (1f - ((t - 5f) / 0.5f).coerceIn(0f, 1f))
        val left = 62.dp.toPx()
        drawRect(Paints.Ink, Offset(left - 14.dp.toPx() + 4.dp.toPx(), 14.dp.toPx()), Size(size.width - left + 10.dp.toPx(), size.height - 15.dp.toPx()))
        drawRect(Paints.Milk, Offset(left - 14.dp.toPx(), 9.dp.toPx()), Size(size.width - left + 10.dp.toPx(), size.height - 15.dp.toPx())); drawRect(Paints.Ink, Offset(left - 14.dp.toPx(), 9.dp.toPx()), Size(size.width - left + 10.dp.toPx(), size.height - 15.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
        khidki(Rect(0f, 0f, left, size.height), open) { r -> peeker(r, t) }
        with(art) {
            sign("Khidki", left + 8.dp.toPx(), 34.dp.toPx(), 22.dp.toPx(), Paints.Rani, Paints.Ink, Align.LEFT, depth = 1.6.dp.toPx(), shine = false)
            note("Play any game with your face", left + 8.dp.toPx(), 51.dp.toPx(), 14.dp.toPx(), Paints.Ink)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.peeker(r: Rect, t: Float) {
    val u = r.height / 60f; val rise = ((t - 1.1f) / 0.4f).coerceIn(0f, 1f).let { if (motionOn) it else 1f }; val lean = if (t in 2.4f..3.4f) -1f else if (t in 3.6f..4.6f) 1f else 0f
    drawContext.canvas.save(); drawContext.transform.translate(r.center.x, r.center.y + (1f - rise) * 50f * u); drawContext.transform.rotate(lean * 17f, Offset(0f, 30f * u)); drawContext.transform.scale(u, u, Offset.Zero)
    drawOval(Paints.Rani, Offset(-16f, -18f), Size(32f, 44f)); drawOval(Paints.Ink, Offset(-16f, -18f), Size(32f, 44f), style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
    for (s in listOf(-1, 1)) { drawCircle(Paints.Milk, 4.6f, Offset(s * 6.6f, -1f)); drawCircle(Paints.Ink, 2.1f, Offset(s * 6.6f + lean * 1.8f, -1f)); drawLine(Paints.Ink, Offset(s * 2.6f, -8f), Offset(s * 11f, -10f), 2.4f) }
    drawLine(Paints.Ink, Offset(-5f, 14f), Offset(5f, 13f), 2.2f)
    drawContext.canvas.restore()
}
