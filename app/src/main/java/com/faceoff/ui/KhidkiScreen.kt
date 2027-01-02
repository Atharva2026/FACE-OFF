package com.faceoff.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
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
import com.faceoff.core.Hand
import com.faceoff.core.HandMove
import com.faceoff.core.Side
import com.faceoff.core.sameAsBrows
import com.faceoff.extras.KhidkiService
import com.faceoff.extras.TapService
import com.faceoff.game.Game
import com.faceoff.game.Khidki
import com.faceoff.game.Screen

/** Practise the moves here, choose what they do, then open the window over another game. */
@Composable
fun KhidkiScreen(game: Game) {
    PermissionGate(Manifest.permission.CAMERA, "Turn on the camera", "Khidki watches your head, face and hands, and plays your game or scrolls your phone with them. No picture is saved, shown or sent anywhere.",
        "Use the camera", "Back", { game.go(Screen.ATTRACT) }) { Workshop(game) }
}

@Composable
private fun Workshop(game: Game) {
    val k = game.khidki; val owner = LocalLifecycleOwner.current; val masks = remember { MaskPainter() }
    var frame by remember { mutableLongStateOf(0L) }
    var line by remember { mutableStateOf("") }; var problem by remember { mutableStateOf<String?>(null) }
    var check by remember { mutableStateOf(false) }
    val floating = KhidkiService.running
    val sticks = k.controls.sticks; val hands = k.controls.hands; val phone = k.controls.phone
    val taps = !sticks && !hands && !phone && k.controls.map.values.none { it in listOf(Act.LEFT, Act.RIGHT, Act.UP, Act.DOWN) }
    val startTracker = {
        game.tracker.stop()
        game.tracker.start(owner, 1, hands = sticks || hands, face = !hands)
    }
    // The floating window gives the camera back only once it is down.
    LaunchedEffect(floating, sticks, hands) { if (!floating) { k.open(); startTracker() } }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos {
            frame = it; problem = game.tracker.error
            line = when {
                KhidkiService.running -> if (k.controls.phone) "The window is open. Go to any app and try it there" else "The window is open. Go to your game and play there"
                hands -> k.handWords(SystemClock.elapsedRealtime())
                k.controls.sticks && k.lastActAt > 0 && SystemClock.elapsedRealtime() - k.lastActAt < 1400 -> k.lastAct.label + "!"
                k.controls.sticks -> k.handWords(SystemClock.elapsedRealtime()).ifEmpty { if (Side.entries.all { k.hold(it) != null }) "Both sticks held" else "One stick held" }
                k.phase == Khidki.Phase.NO_FACE -> "Come into view"
                k.phase == Khidki.Phase.LEARNING -> "Sit still and look here. ${(k.board.restLeftMs + 999) / 1000}"
                k.lastActAt > 0 && SystemClock.elapsedRealtime() - k.lastActAt < 1800 -> k.lastAct.label + "!"
                else -> "Now try each move"
            }
        }
    }
    Backdrop(Paints.Peacock, lerp(Paints.Peacock, Paints.Cobalt, 0.35f), 0.17f, 0.5f) {
        if (k.shelf) SetupsPage(game, k) else Row(Modifier.fillMaxSize().safe(), Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(0.36f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Txt("Universal\nController", Modifier.padding(top = 4.dp), size = 27.sp, color = Paints.Milk, bold = true, align = TextAlign.Center, lines = 2, face = Space)
                Txt("Khidki · face & hands", size = 13.sp, color = Paints.Marigold, face = Space)
                Canvas(Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = when { sticks -> "You, in the window, with your two sticks"; hands -> "Your hand, in the window"; else -> "You, in the window" } }) {
                    frame
                    val face = k.face; val hand = k.hand
                    val flash = if (k.lastActAt == 0L) 0f else 1f - (SystemClock.elapsedRealtime() - k.lastActAt) / 500f
                    val window = Rect(0f, 0f, size.width, if (sticks) size.height * 0.5f else size.height)
                    if (sticks) for (s in Side.entries) airStick(Offset(size.width * (if (s == Side.LEFT) 0.25f else 0.75f), size.height * 0.76f), minOf(size.width * 0.22f, size.height * 0.22f), k.hold(s), if (s == Side.LEFT) Paints.Marigold else Paints.Rani)
                    khidki(window, if (face == null && (!hands || hand == null)) 0.5f else 1f, k.lastAct, flash) { r ->
                        when {
                            face != null -> with(masks) { mask(face, r.inflate(r.width * 0.12f), Paints.Rani, flash.coerceIn(0f, 1f)) }
                            hands && hand != null -> handSketch(hand, r.inflate(r.width * 0.06f), flash.coerceIn(0f, 1f))
                            else -> with(masks) { emptyMask(r, Paints.Milk) }
                        }
                    }
                }
                Panel(Modifier.padding(top = 8.dp).fillMaxWidth(), band = null, pad = 8.dp) { Txt(problem ?: line, Modifier.fillMaxWidth(), bold = true, size = 17.sp, align = TextAlign.Center) }
                Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                    PlateButton("My setups", color = Paints.Cobalt, size = 16.sp, slim = true) { k.shelf(true) }
                    PlateButton(if (check) "Practice" else "Setup check", color = Paints.Peacock, size = 16.sp, slim = true) { check = !check }
                }
            }
            Column(Modifier.weight(0.64f).fillMaxHeight()) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(end = 4.dp, bottom = 5.dp), Arrangement.spacedBy(8.dp)) {
                        Kind("Hands", "Subway Surfers", hands) { k.preset(Controls.HANDS.copy(firm = k.controls.firm)) }
                        Kind("Face swipe", "Head & brows", !sticks && !taps && !phone && !hands) { k.preset(Controls.SWIPES.copy(firm = k.controls.firm)) }
                        Kind("One tap", "Dino", taps) { k.preset(Controls.ONE_TAP.copy(firm = k.controls.firm)) }
                        Kind("Joysticks", "Mini Militia", sticks) { k.preset(Controls.STICKS.copy(firm = k.controls.firm)) }
                        Kind("Phone", "Any app", phone) { k.preset(Controls.phone(game.gestures.load(0)?.second?.sameAsBrows() == false).copy(firm = k.controls.firm)) }
                    }
                    PlateButton("Done", size = 16.sp, slim = true) { game.go(Screen.ATTRACT) }
                }
                Panel(Modifier.padding(top = 10.dp).weight(1f).fillMaxWidth(), band = null, pad = 10.dp) { if (check) SetupCheck(game) else Moves(game) { frame } }
                Row(Modifier.padding(top = 10.dp).fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    val hint = when {
                        phone -> "Open any app and tilt your head to scroll. Some apps, like banking ones, may block it."
                        sticks -> "In the game, drag the rings onto its sticks, then tap the window. Offline games only."
                        hands -> "Hold one hand up, palm to the camera. Swipes move, pinch taps. Offline games only."
                        else -> "Use it with offline games. Online games may not allow it."
                    }
                    if (problem != null) { Spacer(Modifier.weight(1f)); PlateButton("Try again", size = 20.sp) { startTracker() } } else NextStep(k, hint)
                }
            }
        }
    }
}

/** Draws the hand's 21 joints, the way the camera sees them mirrored. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.handSketch(hand: Hand, r: Rect, flash: Float) {
    val pts = hand.points
    if (pts == null || pts.size < 42) {
        drawCircle(Paints.Marigold, r.width * 0.2f, r.center); drawCircle(Paints.Ink, r.width * 0.2f, r.center, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx())); return
    }
    fun at(i: Int) = Offset(r.left + pts[i * 2].coerceIn(0f, 1f) * r.width, r.top + pts[i * 2 + 1].coerceIn(0f, 1f) * r.height)
    val links = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 0 to 5, 5 to 6, 6 to 7, 7 to 8, 5 to 9, 9 to 10, 10 to 11, 11 to 12, 9 to 13, 13 to 14, 14 to 15, 15 to 16, 13 to 17, 17 to 18, 18 to 19, 19 to 20, 0 to 17)
    for ((a, b) in links) drawLine(if (flash > 0f) Paints.Vermilion else Paints.Rani, at(a), at(b), 3.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
    for (i in 0..20) drawCircle(if (i == 4 || i == 8) Paints.Marigold else Paints.Milk, if (i == 4 || i == 8) 5.dp.toPx() else 3.dp.toPx(), at(i))
    if (hand.pinch < com.faceoff.core.HandMoves.PINCH_OFF) drawCircle(Paints.Marigold.copy(alpha = 0.6f), 10.dp.toPx(), (at(4) + at(8)) / 2f, style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
}

/** Why the camera might not follow the player over another game, and what to do about it on this phone. */
@Composable
private fun SetupCheck(game: Game) {
    val context = LocalContext.current
    val pm = remember { context.getSystemService(PowerManager::class.java) }
    var batteryFree by remember { mutableStateOf(pm?.isIgnoringBatteryOptimizations(context.packageName) == true) }
    LaunchedEffect(Unit) { while (true) { batteryFree = pm?.isIgnoringBatteryOptimizations(context.packageName) == true; kotlinx.coroutines.delay(1000) } }
    fun has(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Arrangement.spacedBy(7.dp)) {
        Txt("Setup check", bold = true, size = 20.sp)
        Txt((if (has(Manifest.permission.CAMERA)) "✓" else "✗") + " Camera permission", bold = true, size = 17.sp)
        Txt((if (TapService.connected) "✓" else "✗") + " Accessibility service: FaceOff Khidki", bold = true, size = 17.sp)
        Txt((if (batteryFree) "✓" else "!") + " Battery: " + if (batteryFree) "unrestricted" else "restricted, so iQOO/vivo may freeze FaceOff while a game is open", bold = true, size = 17.sp)
        if (!batteryFree) TextButton("Open battery settings") { runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        Txt("On iQOO/vivo: Battery → Background power consumption management → FaceOff → allow high background power use, and turn on Autostart. Allow FaceOff in Game Space / Ultra Game Mode and keep it locked in Recents.", size = 15.sp)
        Txt("If a game says the camera is busy: App info → that game → Permissions → Camera → Don't allow, and close other camera apps or screen recorders. If it still happens, turn off the game's AR mode.", size = 15.sp)
        Txt("Online games may block automatic touches, and some ban them. Use offline games.", size = 15.sp)
        game.tracker.error?.let { Txt("Right now: $it. FaceOff keeps trying; check the battery and camera notes above.", bold = true, size = 16.sp, color = Paints.Vermilion) }
        TextButton("Open FaceOff app info") { runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }
}

@Composable
private fun Kind(title: String, detail: String, on: Boolean, pick: () -> Unit) {
    Column(Modifier.clickable(role = Role.RadioButton, onClick = pick).drawBehind {
        drawRect(Paints.Ink, Offset(3.dp.toPx(), 4.dp.toPx()), size); drawRect(if (on) Paints.Marigold else Paints.Milk); drawRect(Paints.Ink, style = androidx.compose.ui.graphics.drawscope.Stroke((if (on) 3.5f else 2f).dp.toPx()))
    }.padding(horizontal = 10.dp, vertical = 6.dp).semantics { contentDescription = if (on) "$title, chosen" else title }) { Txt(title, bold = true, size = 17.sp); Txt(detail, size = 14.sp) }
}

/** Every move with what it does. The bar behind each one fills as the player does it. */
@Composable
private fun Moves(game: Game, frame: () -> Long) {
    val k = game.khidki; val c = k.controls; var more by remember { mutableStateOf(false) }
    if (c.hands) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Arrangement.spacedBy(7.dp)) {
            Txt("Hand gestures", bold = true, size = 20.sp)
            Txt("Hold one hand up, palm to the camera. Swipe quickly from rest, then pause before the next swipe. Close the thumb and index finger together to tap.", bold = true, size = 16.sp)
            for (g in HandMove.entries) Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt(g.say, Modifier.weight(1f), bold = true, size = 17.sp)
                Canvas(Modifier.size(24.dp)) { arrow(g.act, center, size.minDimension * 0.38f, Paints.Rani, 1.5.dp.toPx()) }
                Txt(g.act.label, Modifier.padding(start = 10.dp).width(104.dp), bold = true, size = 16.sp)
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                TextButton("Feel: ${c.firm.label}") { k.controls = k.controls.copy(firm = Firm.entries[(c.firm.ordinal + 1) % Firm.entries.size]) }
                Txt("Easy needs a smaller swipe", size = 14.sp)
            }
            Txt("Hand mode does not load the face model, so it is cooler and quicker. Use Face swipe if you prefer head and eyebrow moves.", size = 14.sp)
        }
        return
    }
    val own = remember { game.gestures.load(0)?.first }; val friend = k.current?.movement; val taught = friend?.name ?: own
    val steer = if (c.byBody) listOf(BodyMove.LEAN_LEFT, BodyMove.LEAN_RIGHT) else listOf(BodyMove.TILT_LEFT, BodyMove.TILT_RIGHT)
    val extra = (if (c.sticks) listOf(BodyMove.TILT_LEFT, BodyMove.TILT_RIGHT) else emptyList()) + listOfNotNull(BodyMove.POUT, BodyMove.SMILE, BodyMove.TAUGHT.takeIf { taught != null })
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
        k.current?.let { Txt("Setup: ${it.name}. Changes here are kept in it.", bold = true, size = 16.sp, color = Paints.Rani) }
        if (c.sticks) {
            Txt("Close a fist to grab a stick. Move it to push. Open your hand to let go.", bold = true, size = 17.sp)
            Txt("In most shooting games the left stick moves and the right one aims and shoots.", size = 15.sp)
        }
        if (c.phone) Txt("Each tilt scrolls once. Come back to the middle, then tilt again.", bold = true, size = 17.sp)
        for (m in (if (c.sticks) emptyList() else steer) + BodyMove.BROWS + BodyMove.MOUTH + BodyMove.SHOUT + extra.filter { more || (c.map[it] ?: Act.NONE) != Act.NONE }) key(m) {
            val act = c.map[m] ?: Act.NONE; val say = if (m == BodyMove.TAUGHT) (if (friend == null) "Your own move: $taught" else if (friend.owner.isEmpty()) "From the setup: $taught" else "${friend.owner}'s move: $taught") else m.say
            val next = { k.controls = k.controls.set(m, c.acts[(c.acts.indexOf(act) + 1) % c.acts.size]) }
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
            if (!c.sticks) TextButton(if (c.byBody) "Steer with: body" else "Steer with: head") { k.controls = k.controls.steer(!k.controls.byBody) }
            TextButton("Feel: ${c.firm.label}") { k.controls = k.controls.copy(firm = Firm.entries[(c.firm.ordinal + 1) % Firm.entries.size]) }
            if (!more) TextButton("More moves") { more = true }
        }
        Txt("Tap a move to change what it does.", Modifier.padding(start = 10.dp), size = 14.sp)
    }
}

/** A joystick that a fist holds in the air. [hold] is null while nobody has it. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.airStick(at: Offset, r: Float, hold: Pair<Float, Float>?, color: androidx.compose.ui.graphics.Color) {
    val line = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx())
    drawCircle(Paints.Milk.copy(alpha = if (hold == null) 0.25f else 0.9f), r, at); drawCircle(Paints.Ink, r, at, style = line)
    val knob = at + (if (hold == null) Offset.Zero else Offset(hold.first, hold.second) * (r * 0.66f))
    drawCircle(if (hold == null) color.copy(alpha = 0.45f) else color, r * 0.38f, knob); drawCircle(Paints.Ink, r * 0.38f, knob, style = line)
}

/** One button that always says the one thing that is left to do, and one note beside it. */
@Composable
private fun RowScope.NextStep(k: Khidki, hint: String) {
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
    Txt(when { !TapService.connected -> "If Android says it's restricted: FaceOff's app info, three dots, Allow restricted settings."; stuck -> "The window didn't open. Switch FaceOff off and on in Accessibility, then try again."; else -> hint },
        Modifier.weight(1f), size = 14.sp, color = Paints.Milk)
    // The setup check tab explains iQOO/vivo battery and Game Space settings if the window misbehaves.
    when {
        BodyMove.SHOUT in k.controls.moves && !asked && !has(Manifest.permission.RECORD_AUDIO) -> PlateButton("Let it hear a shout", color = Paints.Cobalt, size = 20.sp) { mic.launch(Manifest.permission.RECORD_AUDIO) }
        !TapService.connected -> PlateButton("Switch on in Accessibility", color = Paints.Cobalt, size = 18.sp) { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        else -> PlateButton("Open the window", color = Paints.Rani, size = 23.sp) { if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS)) notes.launch(Manifest.permission.POST_NOTIFICATIONS) else open() }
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
