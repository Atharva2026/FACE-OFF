package com.faceoff.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.faceoff.Flag
import com.faceoff.game.Game
import com.faceoff.game.Mode
import com.faceoff.game.Screen
import com.faceoff.game.Teach.Step
import com.faceoff.input.SIGNAL_NAMES
import com.faceoff.voice.Fx

/** Asks once in the app's own words, then lets Android ask. Falls back to Settings after a firm no. */
@Composable
fun PermissionGate(permission: String, title: String, why: String, ask: String, other: String, onOther: () -> Unit, content: @Composable () -> Unit) {
    val context = LocalContext.current
    fun has() = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    var ok by remember { mutableStateOf(has()) }
    var firm by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        ok = granted
        firm = !granted && !ActivityCompat.shouldShowRequestPermissionRationale(context as Activity, permission)
    }
    if (!ok) LaunchedEffect(Unit) { while (!ok) { kotlinx.coroutines.delay(700); ok = has() } }      // back from Settings
    if (ok) content()
    else Backdrop(Paints.Cobalt, lerp(Paints.Cobalt, Paints.Peacock, 0.35f)) {
        Panel(Modifier.align(Alignment.Center).width(520.dp), pad = 22.dp) {
            Sign(title, size = 34.sp, color = Paints.Rani)
            Txt(why, Modifier.padding(top = 6.dp, bottom = 16.dp), size = 18.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                PlateButton(if (firm) "Open settings" else ask) {
                    if (firm) context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                    else launcher.launch(permission)
                }
                TextButton(other, onClick = onOther)
            }
        }
    }
}

@Composable
fun TeachScreen(game: Game) = PermissionGate(Manifest.permission.CAMERA, "Turn on the camera",
    "FaceOff reads your movement through the front camera. No picture is saved, shown or sent anywhere.",
    "Use the camera", otherWay(game), { byTouch(game) }) { Lesson(game) }

private fun otherWay(game: Game) = if (game.after == Screen.TALK) "Tap the words instead" else "Play by touch"
private fun byTouch(game: Game) = if (game.after == Screen.TALK) game.talk() else game.start(Mode.TOUCH)

@Composable
private fun Lesson(game: Game) {
    val owner = LocalLifecycleOwner.current
    val teach = game.teach
    LaunchedEffect(Unit) { game.tracker.start(owner, game.people.size) }
    var ready by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos {
            ready = game.people.all { game.faceSeen(it) }; problem = game.tracker.error
            teach.tick()?.let { s -> game.sound.play(if (s.isGo) Fx.DHA else if (s == Step.DONE) Fx.HORN else Fx.TIN); if (s.isGo) game.buzz(40, 180) }
        }
    }
    val step = teach.step
    val talk = game.after == Screen.TALK                            // here the movement picks words instead of jumping
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()) { for (lane in game.people) SeatPanel(game, lane, Modifier.weight(1f).fillMaxHeight()) }
        Canvas(Modifier.fillMaxSize()) { truckBand(0f, 15.dp.toPx(), flip = true); truckBand(size.height - 15.dp.toPx(), 15.dp.toPx()) }

        // The one instruction, in the middle, where both players look
        Column(Modifier.align(Alignment.TopCenter).safe().semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
            val title = when {
                problem != null -> "Camera trouble"
                step == Step.WAIT && ready -> if (talk) "Do this to pick a word" else "Do this to jump"
                step == Step.DONE && teach.failed.isNotEmpty() -> "Try that again"
                step == Step.DONE && game.people.any { game.players[it].taught?.weak == true } -> "Go bigger"
                step != Step.WAIT && step != Step.DONE && !ready -> "Come back!"
                step == Step.DONE && !game.flags[Flag.LEARN] -> "Use your eyebrows"
                step == Step.DONE && game.people.all { game.players[it].model != null } -> if (talk) "Fill your bar to pick" else "Fill your bar to jump"
                else -> step.say
            }
            Sign(title, size = if (step.isGo) 60.sp else 44.sp, color = if (step.isGo) Paints.Marigold else Paints.Milk, maxWidth = 560.dp)
            val hint = problem ?: when {
                step == Step.WAIT && ready -> ""
                step == Step.DONE && !game.flags[Flag.LEARN] -> if (talk) "Raise them to pick a word" else "Raise them to jump"
                step == Step.WAIT && game.mode == Mode.SOLO -> "Face the phone"
                step == Step.WAIT -> "Sit side by side, faces to the phone"
                step == Step.READY -> if (teach.listening) "Start when you hear the drum" else "First one in ${teach.left}"
                step == Step.TALK -> if (talk) "So talking never picks a word" else "So talking never makes you jump"
                step.isGo -> "${step.attempt + 1} of 3. Hold it"
                step == Step.REST1 || step == Step.REST2 -> "Next one in ${teach.left}"
                else -> ""
            }
            if (hint.isNotEmpty() && step != Step.DONE || step == Step.DONE && hint.isNotEmpty()) Panel(Modifier.padding(top = 2.dp), band = null, pad = 6.dp) { Txt(hint, bold = true, size = 16.sp) }
            if (step != Step.WAIT && step != Step.DONE) Canvas(Modifier.padding(top = 8.dp).size(300.dp, 16.dp)) {
                drawRect(Paints.Milk); stripes(Offset.Zero, Size(size.width * teach.progress, size.height), Paints.Rani, Paints.Marigold, 14f); drawRect(Paints.Ink, style = Stroke(6f))
            }
        }

        // One player's mask fills the middle, so the buttons stack beside it
        @Composable fun Buttons(content: @Composable () -> Unit) {
            if (game.people.size == 1) Column(Modifier.align(Alignment.BottomEnd).safe(), Arrangement.spacedBy(8.dp), Alignment.End) { content() }
            else Row(Modifier.align(Alignment.BottomCenter).safe(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { content() }
        }
        Buttons {
            when {
                problem != null -> { PlateButton("Try again") { game.tracker.stop(); game.tracker.start(owner, game.people.size) }; PlateButton(otherWay(game), color = Paints.Cobalt) { byTouch(game) } }
                step == Step.WAIT -> {
                    PlateButton(if (game.flags[Flag.LEARN]) "Teach it" else "Start", enabled = ready, size = 28.sp, modifier = Modifier.height(70.dp)) { teach.begin(game.people) }
                    if (ready && game.flags[Flag.LEARN] && game.gestures.has(game.people)) PlateButton("Use last movements", color = Paints.Cobalt, size = 19.sp) { teach.reuse(game.people) }
                    // A judge or a friend can try a race at once, without waiting for the lesson. Eyebrows always work.
                    if (ready && game.flags[Flag.LEARN] && game.after != Screen.TALK && !game.gestures.has(game.people)) PlateButton("Use eyebrows", color = Paints.Cobalt, size = 19.sp) { game.race(false) }
                }
                step == Step.DONE -> {
                    val redo = game.people.filter { it in teach.failed }
                    if (redo.isEmpty() && game.flags[Flag.LEARN] && game.people.any { game.players[it].taught == null })
                        PlateButton("Teach a new one", color = Paints.Cobalt, size = 19.sp) { teach.begin(game.people) }
                    if (redo.isEmpty() && game.after == Screen.TALK) PlateButton("Start talking", size = 26.sp, modifier = Modifier.height(72.dp)) { game.talk() }
                    else if (redo.isEmpty()) PlateButton("Race!", size = 30.sp, modifier = Modifier.height(72.dp)) { game.race(false) }
                    else PlateButton("Teach again", size = 26.sp) { teach.begin(redo) }
                }
            }
        }
        SkipCorner(game::skip)
    }
}

/** One player's half: their mask, their live signal, and what the phone learned. */
@Composable
private fun SeatPanel(game: Game, lane: Int, modifier: Modifier) {
    val art = LocalArt.current; val masks = remember { MaskPainter() }; val clock = rememberClock()
    val color = Paints.lane(lane); val p = game.players[lane]; val teach = game.teach
    var tip by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            val f = game.tracker.latest?.seats?.getOrNull(lane)
            tip = when { f == null || !game.faceSeen(lane) -> "Nobody here yet"; masks.sizeOf(f) < 0.2f -> "Come closer"; masks.sizeOf(f) > 0.85f -> "Move back a little"; else -> "" }
            kotlinx.coroutines.delay(250)
        }
    }
    Box(modifier.clipToBounds()) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "${com.faceoff.game.VEHICLES[lane]} player" }) {
            sunburst(Offset(size.width / 2, size.height * 0.56f), lerp(color, Paints.Ink, 0.35f), lerp(color, Paints.Ink, 0.22f), clock.value * 2)
            val face = if (game.faceSeen(lane)) game.tracker.latest?.seats?.getOrNull(lane) else null
            val area = Rect(size.width * 0.12f, size.height * (if (game.people.size == 1) 0.42f else if (teach.step == Step.WAIT) 0.25f else 0.34f), size.width * 0.88f, size.height * (if (game.people.size == 1) 0.96f else when (teach.step) { Step.WAIT -> 0.58f; Step.DONE -> 0.84f; else -> 0.80f }))
            with(masks) { if (face != null) mask(face, area, color, p.level) else emptyMask(area, color) }
            // The live signal, on the outside edge
            val w = 20.dp.toPx(); val x = if (lane == 0) 40.dp.toPx() else size.width - 60.dp.toPx(); val top = size.height * 0.28f; val h = size.height * 0.5f
            drawRect(Paints.Milk, Offset(x, top), Size(w, h))
            val lv = (p.level / 1.2f).coerceIn(0f, 1f)
            if (face != null) drawRect(if (p.level >= p.settings.on) Paints.Marigold else color, Offset(x, top + h * (1 - lv)), Size(w, h * lv))
            drawRect(Paints.Ink, Offset(x, top), Size(w, h), style = Stroke(3.dp.toPx()))
            val y = top + h * (1 - p.settings.on / 1.2f); drawLine(Paints.Ink, Offset(x - 7.dp.toPx(), y), Offset(x + w + 7.dp.toPx(), y), 3.dp.toPx())
            drawRect(Paints.Ink, Offset(if (lane == 0) size.width - 3.dp.toPx() else 0f, 0f), Size(if (game.people.size > 1) 3.dp.toPx() else 0f, size.height))
        }
        val taught = p.taught
        val alone = game.people.size == 1
        val running = teach.step != Step.WAIT && teach.step != Step.DONE
        Box(if (alone) Modifier.align(Alignment.BottomStart).padding(start = 84.dp, bottom = 30.dp).widthIn(max = 250.dp) else Modifier.align(Alignment.BottomCenter).padding(bottom = if (running) 26.dp else 104.dp, start = if (lane == 0) 44.dp else 0.dp, end = if (lane == 0) 0.dp else 44.dp), Alignment.Center) {
            when {
                running && tip.isNotEmpty() && !game.faceSeen(lane) -> Panel(band = null, pad = 8.dp) { Txt(tip, bold = true) }
                running -> Order(game, lane)
                lane in teach.failed -> Panel(Modifier.width(290.dp), band = color, pad = 10.dp) {
                    Txt(if (p.asked.signals.isEmpty()) "Nothing learned yet" else "We didn't see it", bold = true, size = 20.sp)
                    Txt("${p.asked.say}. Go bigger, or change it.", size = 15.sp)
                    TextButton("Change") { p.asked = p.asked.next }
                }
                teach.step == Step.DONE && taught != null -> Learned(taught, p.movement, color, { teach.begin(listOf(lane)) })
                teach.step == Step.DONE && p.model != null -> Panel(band = null, pad = 8.dp) { Txt(p.movement, bold = true, size = 20.sp) }
                teach.step == Step.WAIT && game.flags[Flag.LEARN] -> Panel(band = null, pad = 7.dp) {
                    if (tip.isNotEmpty()) Txt(tip, size = 15.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Txt(p.asked.say, bold = true, size = 20.sp, lines = 1)
                        TextButton("Change") { p.asked = p.asked.next }
                    }
                }
                tip.isNotEmpty() -> Panel(band = null, pad = 8.dp) { Txt(tip, bold = true) }
            }
        }
    }
}

/** What this player has to do right now, on their own side. */
@Composable
private fun Order(game: Game, lane: Int) {
    val teach = game.teach; val s = teach.step; val say = game.players[lane].asked.say
    val text = when {
        lane !in teach.lanes -> "Wait for the other side"
        s == Step.RELAX -> if (lane in teach.openMouths) "Close your mouth" else "Mouth closed, face still"
        s == Step.TALK -> "Say your name out loud"
        s == Step.READY -> say
        s.isGo -> "$say!"
        else -> "Relax your face"
    }
    val loud = lane in teach.lanes && (s.isGo || s == Step.READY || lane in teach.openMouths)
    Sign(text, size = if (loud) 30.sp else 24.sp, color = if (s.isGo && loud) Paints.Marigold else Paints.Milk, maxWidth = if (game.people.size == 1) 250.dp else 350.dp)
}

/** The learning made visible: the three signals the model leans on most. */
@Composable
private fun Learned(t: com.faceoff.core.Taught, name: String, color: androidx.compose.ui.graphics.Color, redo: () -> Unit) {
    val grow = remember(t) { androidx.compose.animation.core.Animatable(if (motionOn) 0f else 1f) }
    LaunchedEffect(t) { grow.animateTo(1f, androidx.compose.animation.core.tween(700)) }
    Panel(Modifier.width(290.dp), band = color, pad = 10.dp) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Txt(name, Modifier.weight(1f), bold = true, size = 20.sp, lines = 1)
            TextButton("Redo", onClick = redo)
        }
        for (s in t.topSignals) Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(SIGNAL_NAMES.getOrElse(s.index) { "" }, Modifier.width(128.dp), size = 14.sp, lines = 1)
            Canvas(Modifier.weight(1f).height(13.dp)) {
                val w = (size.width * (s.share / t.topSignals[0].share.coerceAtLeast(0.01f)) * grow.value).coerceAtLeast(4f)
                drawRect(color, size = Size(w, size.height)); drawRect(Paints.Ink, size = Size(w, size.height), style = Stroke(4f))
            }
        }
        Txt(when {
            t.weak -> "That one is faint. Try a bigger or different movement."
            t.gaze -> "This follows where you look, so reading the screen can set it off. Redo it with your face."
            t.falseTriggers > 0 -> "Talking set it off ${t.falseTriggers} times. Redo it if you chat a lot."
            else -> "Talking didn't set it off"
        }, Modifier.padding(top = 3.dp), size = 14.sp, bold = t.weak || t.gaze)
    }
}
