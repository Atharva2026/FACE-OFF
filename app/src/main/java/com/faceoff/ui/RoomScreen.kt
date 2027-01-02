package com.faceoff.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.faceoff.Flag
import com.faceoff.extras.BtKeys
import com.faceoff.game.Awaaz
import com.faceoff.game.Game
import com.faceoff.game.Room
import com.faceoff.game.Room.Thing
import com.faceoff.game.Screen

private fun paint(t: Thing) = when (t) { Thing.FAN -> Paints.Peacock; Thing.TV -> Paints.Rani; Thing.LAPTOP -> Paints.Cobalt }

/** Bina Taar: one movement works the fan, the TV or a laptop. */
@Composable
fun RoomScreen(game: Game) {
    val r = game.room; var byTouch by remember { mutableStateOf(false) }
    when {
        !r.board -> Workbench(game)
        byTouch || !r.taught -> Switchboard(game, camera = false)
        else -> PermissionGate(Manifest.permission.CAMERA, "Turn on the camera", "Your movement presses the buttons, read through the front camera. No picture is saved, shown or sent anywhere.", "Use the camera", "Tap the buttons instead", { byTouch = true }) { Switchboard(game, camera = true) }
    }
}

// ---- setting up ----

@Composable
private fun Workbench(game: Game) {
    val r = game.room; val clock = rememberClock()
    Backdrop(Color(0xFF7A3B12), lerp(Color(0xFF7A3B12), Paints.Ink, 0.3f), 0.5f, 0.2f) {
        Column(Modifier.fillMaxSize().safe(), Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Sign("Bina Taar", size = 36.sp)
                Spacer(Modifier.weight(1f))
                PlateButton("Done", color = Paints.Vermilion, size = 17.sp, slim = true) { game.go(Screen.ATTRACT) }
                val n = r.ready().size
                PlateButton(if (n == 0) "Start" else "Start with $n", size = 20.sp, enabled = n > 0, slim = true) { r.begin() }
            }
            Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
                for (t in listOf(Thing.FAN, Thing.TV)) Bench(t, clock, Modifier.weight(1f)) { Remote(game, t) }
                Bench(Thing.LAPTOP, clock, Modifier.weight(1f)) { Laptop(game) }
            }
        }
    }
}

@Composable
private fun Bench(t: Thing, clock: State<Float>, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) = Panel(modifier.fillMaxHeight(), band = paint(t), pad = 11.dp) {
    Row(verticalAlignment = Alignment.CenterVertically) { Canvas(Modifier.size(50.dp, 40.dp)) { thing(t, clock.value) }; Txt(t.say, Modifier.padding(start = 8.dp), size = 21.sp, bold = true) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 4.dp), Arrangement.spacedBy(7.dp), content = content)
}

/** Tries one remote after another while somebody watches the fan. */
@Composable
private fun ColumnScope.Remote(game: Game, t: Thing) {
    val r = game.room; val name = t.say.let { if (t == Thing.TV) it else it.lowercase() }
    var typing by remember { mutableStateOf(false) }; var text by remember { mutableStateOf("") }; var wrong by remember { mutableStateOf(false) }
    if (!r.ir.there) { Txt("This phone has no infrared lamp, so it can't work a $name. The laptop side still works.", size = 15.sp); return }
    val brand = r.brand(t)
    if (r.testing == t) {
        val list = r.candidates(t); val now = list.getOrNull(r.at)
        if (now == null) {
            Txt("None of these matched your $name.", bold = true, size = 16.sp); Txt("Makers use many codes, and this phone can't copy a remote's light. If you find your remote's code in a list, type it here.", size = 14.sp)
            PlateButton("Type a code", size = 15.sp, slim = true) { typing = true; r.stopTest() }; TextButton("Close") { r.stopTest() }
        } else {
            Txt("${now.brand} (${r.at + 1} of ${list.size})", bold = true, size = 17.sp); Txt("Point the top of the phone at the $name.", size = 14.sp)
            PlateButton(if (r.asked) "Send again" else "Send on/off", size = 16.sp, slim = true) { r.tryNow() }
            if (r.asked) { Txt("Did the $name switch?", bold = true, size = 16.sp); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { PlateButton("Yes", color = Paints.Parrot, size = 16.sp, slim = true) { r.worked() }; PlateButton("No, next", color = Paints.Vermilion, size = 16.sp, slim = true) { r.next() } } }
            TextButton("Stop") { r.stopTest() }
        }
        return
    }
    if (typing) {
        Txt("Eight letters and numbers, like 20DF10EF", size = 14.sp); NameField(text, "Code for on/off", 14, Modifier.fillMaxWidth()) { text = it; wrong = false }
        if (wrong) Txt("That isn't a code of this kind. Check each letter.", bold = true, size = 14.sp, color = Paints.Vermilion)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { PlateButton("Save", size = 15.sp, slim = true) { if (r.typed(t, text)) typing = false else wrong = true }; TextButton("Cancel") { typing = false } }
        return
    }
    if (brand == null) { Txt("Nothing set up yet.", size = 15.sp); PlateButton("Find my remote", size = 16.sp, slim = true) { r.test(t) }; TextButton("Type a code") { typing = true } }
    else { Txt(brand, bold = true, size = 16.sp); Plates(r, t); TextButton("Set up again") { r.forget(t); r.test(t) } }
}

/** Which buttons go on the board. */
@Composable
private fun Plates(r: Room, t: Thing) {
    val full = r.ready().size >= Room.MOST
    for (p in r.able().filter { it.thing == t }) {
        val on = p in r.chosen; val open = on || !full
        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).clickable(enabled = open, role = Role.Checkbox) { r.choose(p) }.semantics { contentDescription = p.say; stateDescription = if (on) "On the board" else "Not on the board" }, verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(28.dp)) { val c = center; drawCircle(Paints.Ink, 12.dp.toPx(), c); drawCircle(if (on) Paints.Marigold else Color(0xFF8D84A0), 9.5.dp.toPx(), c); if (on) drawCircle(Paints.Milk, 4.dp.toPx(), c) }
            Txt(p.say, Modifier.padding(start = 8.dp), bold = on, size = 16.sp, color = if (open) Paints.Ink else lerp(Paints.Ink, Paints.Milk, 0.45f))
        }
    }
    if (full) Txt("Six is the most the board holds", size = 13.sp)
}

@Composable
private fun ColumnScope.Laptop(game: Game) {
    val k = game.room.keys; val context = LocalContext.current; var refused by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refused = !BtKeys.allowed(context); k.start() }
    val show = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    fun settings(action: String) { runCatching { context.startActivity(Intent(action)) } }
    var all by remember { mutableStateOf(k.computers()) }
    LaunchedEffect(k.state) { while (true) { all = k.computers(); if (k.state == BtKeys.State.IDLE || k.state == BtKeys.State.OFF) if (BtKeys.allowed(context)) k.start(); kotlinx.coroutines.delay(1500) } }
    when (k.state) {
        BtKeys.State.IDLE, BtKeys.State.NEEDS_PERMISSION -> {
            Txt("The phone acts as a small keyboard. The laptop needs nothing installed.", size = 15.sp)
            if (refused) { Txt("Nearby devices is switched off for FaceOff.", bold = true, size = 14.sp); PlateButton("Open settings", size = 15.sp, slim = true) { runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null))) } } }
            PlateButton("Use Bluetooth", color = Paints.Cobalt, size = 16.sp, slim = true) { if (BtKeys.allowed(context)) k.start() else ask.launch(BtKeys.PERMISSIONS) }
        }
        BtKeys.State.OFF -> { Txt("Bluetooth is off.", bold = true, size = 16.sp); PlateButton("Bluetooth settings", color = Paints.Cobalt, size = 15.sp, slim = true) { settings(Settings.ACTION_BLUETOOTH_SETTINGS) } }
        BtKeys.State.NOT_HERE -> Txt("This phone's maker switched off the part that lets it act as a keyboard, so the laptop can't be used from here.", size = 15.sp)
        BtKeys.State.STARTING -> Txt("Getting the keyboard ready", size = 15.sp)
        BtKeys.State.READY -> {
            if (all.isEmpty()) Txt("First time: make the phone visible, then add it in the laptop's Bluetooth settings.", size = 15.sp)
            else { Txt("Connect to", size = 14.sp); for (d in all.take(4)) PlateButton(k.name(d).take(18), color = Paints.Cobalt, size = 15.sp, slim = true) { k.connect(d) } }
            TextButton("Make the phone visible") { runCatching { show.launch(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)) } }
            if (all.isNotEmpty()) Txt("If it won't connect, remove the phone on the laptop and add it again while this page is open.", size = 13.sp)
        }
        BtKeys.State.CONNECTING -> Txt("Connecting to ${k.host ?: "the laptop"}", bold = true, size = 15.sp)
        BtKeys.State.CONNECTED -> { Txt("Connected to ${k.host ?: "the laptop"}", bold = true, size = 15.sp); Plates(game.room, Thing.LAPTOP) }
    }
}

// ---- the board ----

@Composable
private fun Switchboard(game: Game, camera: Boolean) {
    val r = game.room; val owner = LocalLifecycleOwner.current; val p = game.players[0]; val masks = remember { MaskPainter() }
    var frame by remember { mutableLongStateOf(0L) }; var seen by remember { mutableStateOf(false) }; var problem by remember { mutableStateOf<String?>(null) }
    if (camera) LaunchedEffect(Unit) { game.tracker.start(owner, 1) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { frame = it; r.tick(); seen = game.faceSeen(0); problem = game.tracker.error } }
    Backdrop(Color(0xFF7A3B12), lerp(Color(0xFF7A3B12), Paints.Ink, 0.45f), 0.17f, 0.5f) {
        Row(Modifier.fillMaxSize().safe(), Arrangement.spacedBy(18.dp)) {
            Column(Modifier.weight(0.26f).fillMaxHeight()) {
                Sign("Bina Taar", size = 32.sp, maxWidth = 190.dp)
                Canvas(Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = if (seen) "Your painted mask" else "No face in view" }) {
                    frame
                    val face = if (seen) game.tracker.latest?.seats?.getOrNull(0) else null; val area = Rect(0f, 0f, size.width * 0.84f, size.height)
                    with(masks) { if (face != null) mask(face, area, if (r.said != null) Paints.Marigold else Paints.Rani, p.level) else emptyMask(area, Paints.Milk) }
                    if (camera && r.taught) { val w = 14.dp.toPx(); val h = size.height * 0.7f; val x = size.width - w - 3.dp.toPx(); val top = size.height * 0.15f; val lv = if (face != null) (p.level / 1.2f).coerceIn(0f, 1f) else 0f; val on = h * (1 - p.settings.on / 1.2f)
                        drawRect(Paints.Milk, Offset(x, top), Size(w, h)); drawRect(if (p.level >= p.settings.on) Paints.Marigold else Paints.Rani, Offset(x, top + h * (1 - lv)), Size(w, h * lv)); drawRect(Paints.Ink, Offset(x, top), Size(w, h), style = Stroke(3.dp.toPx())); drawLine(Paints.Milk, Offset(x - 8.dp.toPx(), top + on), Offset(x + w, top + on), 3.dp.toPx()) }
                }
                Panel(Modifier.fillMaxWidth(), band = null, pad = 7.dp) {
                    when {
                        !r.taught -> { Txt("Tap a button", bold = true, size = 16.sp); Txt("Teach a movement in Awaaz to use your face", size = 14.sp) }
                        !camera -> Txt("Tap a button", bold = true, size = 16.sp)
                        problem != null -> Txt(problem!!, bold = true, size = 14.sp)
                        !seen -> { Txt("Face the phone", bold = true, size = 16.sp); Txt("The lights wait for you", size = 14.sp) }
                        else -> { Txt(p.movement, bold = true, size = 17.sp, lines = 1); Txt("presses the lit button", size = 14.sp) }
                    }
                }
            }
            Column(Modifier.weight(0.74f).fillMaxHeight(), Arrangement.spacedBy(10.dp)) {
                val each = if (r.shown.size <= 4) 2 else 3
                for (row in r.shown.indices.chunked(each)) Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                    for (i in row) { val plate = r.shown[i]
                        ScanPlate(plate.say, paint(plate.thing), Modifier.weight(1f).fillMaxHeight(), lit = { r.lit == i && r.taught && camera && seen }, said = r.said == i, other = r.said != null && r.said != i, progress = r::progress, frame = { frame }, saidAs = r.news) { r.press(i) } }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    if (r.taught && camera) { PlateButton("Slower", color = Paints.Cobalt, size = 16.sp, slim = true, enabled = r.pace > 0) { r.pace(r.pace - 1) }; PlateButton("Faster", color = Paints.Cobalt, size = 16.sp, slim = true, enabled = r.pace < Awaaz.PACES.lastIndex) { r.pace(r.pace + 1) } }
                    else if (!r.taught && game.flags[Flag.AWAAZ]) PlateButton("Teach it", size = 16.sp, slim = true) { game.teachToTalk() }
                    Spacer(Modifier.weight(1f))
                    PlateButton("Set up", color = Paints.Peacock, size = 16.sp, slim = true) { r.setUp() }
                    PlateButton("Done", color = Paints.Vermilion, size = 16.sp, slim = true) { game.go(Screen.ATTRACT) }
                }
            }
        }
        SkipCorner(game::skip)
    }
}

/** The three things, painted small. */
internal fun DrawScope.thing(t: Thing, time: Float) {
    val c = Offset(size.width / 2, size.height / 2); val u = size.height / 40f; val ink = Stroke(2.2f * u, cap = StrokeCap.Round)
    when (t) {
        Thing.FAN -> { drawLine(Paints.Ink, Offset(c.x, 0f), c, 3.4f * u); for (i in 0..2) rotate(i * 120f + (if (motionOn) time * 260f else 20f), c) { drawOval(Paints.Peacock, Offset(c.x + 3 * u, c.y - 4.5f * u), Size(18 * u, 9 * u)); drawOval(Paints.Ink, Offset(c.x + 3 * u, c.y - 4.5f * u), Size(18 * u, 9 * u), style = ink) }; drawCircle(Paints.Marigold, 5.5f * u, c); drawCircle(Paints.Ink, 5.5f * u, c, style = ink) }
        Thing.TV -> { val o = Offset(c.x - 21 * u, c.y - 14 * u); drawLine(Paints.Ink, Offset(c.x, c.y - 14 * u), Offset(c.x - 8 * u, 0f), 2f * u); drawLine(Paints.Ink, Offset(c.x, c.y - 14 * u), Offset(c.x + 8 * u, 0f), 2f * u); drawRect(Paints.Rani, o, Size(42 * u, 29 * u)); stripes(Offset(o.x + 4 * u, o.y + 4 * u), Size(27 * u, 21 * u), Paints.Marigold, Paints.Peacock, 5 * u, if (motionOn) time * 20 else 0f); drawRect(Paints.Ink, o, Size(42 * u, 29 * u), style = ink); for (i in 0..1) drawCircle(Paints.Milk, 2.4f * u, Offset(o.x + 36.5f * u, o.y + (8 + i * 8) * u)) }
        Thing.LAPTOP -> { val o = Offset(c.x - 17 * u, c.y - 15 * u); drawRect(Paints.Cobalt, o, Size(34 * u, 22 * u)); drawRect(Paints.Milk, Offset(o.x + 3 * u, o.y + 3 * u), Size(28 * u, 16 * u)); drawRect(Paints.Ink, o, Size(34 * u, 22 * u), style = ink); drawLine(Paints.Ink, Offset(c.x - 23 * u, c.y + 10 * u), Offset(c.x + 23 * u, c.y + 10 * u), 5 * u, StrokeCap.Round); val x = if (motionOn) (time * 0.8f).toInt() % 3 else 1; for (i in 0..2) drawCircle(if (i == x) Paints.Vermilion else Paints.Ink, 2.2f * u, Offset(c.x + (i - 1) * 8 * u, c.y - 4 * u)) }
    }
}
