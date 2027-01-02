package com.faceoff.ui

import android.Manifest
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.faceoff.core.Flight
import com.faceoff.core.KiteFight
import com.faceoff.core.KiteFight.Phase
import com.faceoff.extras.Share
import com.faceoff.extras.Swarm
import com.faceoff.game.Game
import com.faceoff.game.Kati
import com.faceoff.game.Kati.Stage
import com.faceoff.game.Screen
import kotlin.math.sin

/** Fly a kite, cut it loose, and let a friend catch it somewhere else. */
@Composable
fun KatiScreen(game: Game) {
    val k = game.kati
    when {
        k.scanning -> PermissionGate(Manifest.permission.CAMERA, "Turn on the camera", "The back camera reads the code of your friend's kite. The picture is not saved or sent anywhere.", "Use the camera", "Go back", { k.scan(false) }) {
            ScanPane(game, "Catch a kite", "Hold the code on your friend's phone inside the frame", k.trouble, k::read) { k.scan(false) }
        }
        k.stage == Stage.DESK -> Desk(game)
        k.stage == Stage.SEND -> Send(game)
        k.byTouch -> Flying(game)
        else -> PermissionGate(Manifest.permission.CAMERA, "Turn on the camera", "Your movement flies the kite, read through the front camera. No picture is saved, shown or sent anywhere.", "Use the camera", "Fly by touch", { k.begin(true, k.alone) }) { Flying(game) }
    }
}

@Composable
private fun Desk(game: Game) {
    val k = game.kati; val p = game.players[0]; val clock = rememberClock(); val rival = k.rival
    LaunchedEffect(Unit) { game.tracker.stop() }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = if (rival == null) "A kite over the rooftops" else "Two kites over the rooftops" }) {
            val t = clock.value; sky(t)
            val x = if (rival == null) 0.78f else 0.72f; val at = Offset(size.width * x + sin(t * 0.9f) * 14f, size.height * (0.36f + 0.03f * sin(t * 1.3f)))
            string(Offset(size.width * 0.9f, size.height), at, t, 0); kite(at, size.height * 0.15f, Paints.lane(0), sin(t * 1.1f) * 9f, t)
            if (rival != null) { val b = Offset(size.width * 0.88f + sin(t * 0.8f + 2) * 12f, size.height * (0.26f + 0.03f * sin(t * 1.2f + 2))); string(Offset(size.width, size.height * 0.7f), b, t, 1); kite(b, size.height * 0.12f, Paints.lane(1), sin(t * 1.2f + 2) * 9f, t) }
            roofs(); truckBand(0f, 15.dp.toPx(), flip = true); truckBand(size.height - 15.dp.toPx(), 15.dp.toPx())
        }
        Column(Modifier.align(Alignment.CenterStart).safe().padding(start = 14.dp).width(470.dp), Arrangement.spacedBy(8.dp)) {
            Sign(if (rival == null) "Kati Patang" else "${k.friend}'s kite is up".let { if (rival.names.isEmpty()) "A kite is up" else it }, size = 42.sp, maxWidth = 460.dp)
            Panel(Modifier.fillMaxWidth(), pad = 14.dp) {
                if (k.faint) Txt("We hardly saw that move. Go bigger, or pick another movement.", Modifier.padding(bottom = 6.dp), bold = true, size = 17.sp, color = Paints.Vermilion)
                Txt(if (rival == null) "Fly five crossings alone. Then send the flight, and a friend fights your kite." else "It flies as it was flown. Be higher than it at each crossing, and stay under the wire.", size = 17.sp)
                if (rival != null && rival.names.size > 1) Txt("Flown before by ${rival.names.dropLast(1).joinToString(", ")}", Modifier.padding(top = 4.dp), size = 14.sp, lines = 1)
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) { Txt("You fly with: ${p.asked.say}", bold = true, size = 16.sp, lines = 1); TextButton("Change") { p.asked = p.asked.next; k.newFace() } }
                Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    PlateButton(if (rival == null) "Fly it" else "Fight it", size = 23.sp) { k.begin(false, rival == null) }
                    PlateButton("By touch", color = Paints.Cobalt, size = 17.sp, slim = true) { k.begin(true, rival == null) }
                    if (rival != null) TextButton("Let it go") { k.clear() }
                }
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).safe()) {
            PlateButton("Catch a friend's kite", color = Paints.Peacock, size = 16.sp, slim = true) { k.scan(true) }
        }
        Box(Modifier.align(Alignment.TopEnd).safe()) { PlateButton("Done", color = Paints.Vermilion, size = 17.sp, slim = true) { game.go(Screen.ATTRACT) } }
        SkipCorner(game::skip)
    }
}

@Composable
private fun Flying(game: Game) {
    val k = game.kati; val owner = LocalLifecycleOwner.current; val art = LocalArt.current; val mask = remember { MaskPainter() }; val clock = rememberClock()
    LaunchedEffect(k.byTouch) { if (k.byTouch) game.tracker.stop() else game.tracker.start(owner, 1) }
    val s = k.stage; val f = k.fight; val p = game.players[0]
    var frame by remember { mutableLongStateOf(0L) }; var seen by remember { mutableStateOf(false) }; var problem by remember { mutableStateOf<String?>(null) }
    var advice by remember { mutableStateOf(KiteFight.Advice.UP) }; var phase by remember { mutableStateOf(Phase.SHOW) }; var count by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { frame = it; k.tick(); seen = game.faceSeen(0); problem = if (k.byTouch) null else game.tracker.error; k.fight?.let { g -> phase = g.phase; count = ((g.length - g.spent + 999) / 1000).toInt(); advice = g.advice(0) } } }

    Box(Modifier.fillMaxSize().pointerInput(k.byTouch) {
        if (k.byTouch) awaitPointerEventScope { while (true) { val c = awaitPointerEvent().changes.firstOrNull { it.pressed }; k.touch(if (c == null) 0f else ((0.86f - c.position.y / size.height) / 0.68f).coerceIn(0f, 1.2f)) } }
    }) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Your kite, and an electric wire across the sky" }) {
            frame
            val t = clock.value; sky(t)
            if (f != null) fight(f, t, art, if (k.alone) listOf(0) else listOf(1, 0))
            else { val at = Offset(size.width * 0.36f + sin(t * 0.9f) * 12f, high(0.34f + 0.05f * sin(t * 1.3f))); string(hand(0), at, t, 0); kite(at, size.height * 0.085f, Paints.lane(0), sin(t * 1.1f) * 9f, t) }
            val w = size.width * 0.2f; val m = 30.dp.toPx(); val mine = Rect(m, size.height * 0.5f, m + w, size.height * 0.95f); val theirs = Rect(size.width - m - w, size.height * 0.5f, size.width - m, size.height * 0.95f)
            val face = if (!k.byTouch && seen) game.tracker.latest?.seats?.getOrNull(0) else null
            with(mask) { if (face != null) mask(face, mine, Paints.lane(0), k.level[0]) else if (!k.byTouch) emptyMask(mine, Paints.lane(0)) else robot(mine, Paints.lane(0), false, t) }
            if (!k.alone) robot(theirs, Paints.lane(1), true, t)
            roofs()
            fun tally(lane: Int, n: Int, on: (Int) -> Boolean) { for (i in 0 until n) { val x = (62 + i * 30).dp.toPx(); val at = Offset(if (lane == 0) x else size.width - x, 44.dp.toPx()); kite(at, 13.dp.toPx(), if (on(i)) Paints.lane(lane) else lerp(SKY_BLUE, Paints.Ink, 0.25f), 0f, 0f, tail = false) } }
            if (f != null) { if (k.alone) tally(0, Flight.ROUNDS) { k.marks.getOrElse(it) { false } } else for (lane in 0..1) tally(lane, 3) { it < f.score[lane] } }
            if (s == Stage.OVER && motionOn && f?.leader == 0) confetti((SystemClock.elapsedRealtime() - k.overAt) / 1000f)
            truckBand(0f, 15.dp.toPx(), flip = true); truckBand(size.height - 15.dp.toPx(), 15.dp.toPx())
        }

        if (s == Stage.BRIEF && problem == null) HowTo(listOf(if (k.byTouch) "Slide your finger up to fly high, down to fly low." else "Move a little to fly low. Move a lot to fly high.") +
            (if (k.alone) listOf("There are five crossings. The wire moves before each one.", "High, just under the wire, is hard to beat. Touch the wire and you lose that crossing.")
            else listOf("Be higher than ${k.friend}'s kite at each crossing.", "Stay under the wire. Touch it and you lose that crossing.")) + "You get 8 seconds to practise first.",
            "I'm ready", Modifier.align(Alignment.Center).width(440.dp)) { k.ready() }

        if (s != Stage.BRIEF || problem != null) Column(Modifier.align(Alignment.TopCenter).safe().semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
            val title = when {
                problem != null -> "Camera trouble"
                k.away && s != Stage.BRIEF && s != Stage.OVER -> "Come back!"
                s == Stage.RELAX -> "Relax your face"
                s == Stage.STRETCH -> if (k.listening) "Get ready" else "Now! Big as you can"
                s == Stage.OVER -> if (f?.leader == null) "Barabar!" else "Bo kaata!"
                phase == Phase.PECH -> "Hold it! $count"
                phase == Phase.AFTER -> if (f?.shocked?.get(0) == true) "Burnt!" else if (k.alone) "Safe!" else if (f?.winner == null) "Nobody is cut" else "Bo kaata!"
                else -> "Get under the wire"
            }
            Sign(title, size = if (s == Stage.OVER) 50.sp else 38.sp, color = if (phase == Phase.PECH && s == Stage.FLY) Paints.Milk else Paints.Marigold, maxWidth = 440.dp)
            val line = problem ?: when (s) {
                Stage.RELAX -> if (k.openMouth) "Close your mouth first" else "Mouth closed, face still. ${k.left}"
                Stage.STRETCH -> if (k.listening) "${p.asked.say} when you hear the drum" else "${p.asked.say} and hold it. ${k.left}"
                Stage.FLY -> when (phase) { Phase.AFTER -> k.news; Phase.SHOW -> if (f?.round == 1) "Practise now. It counts in $count" else "Crossing ${f?.round} of ${Flight.ROUNDS}. It counts in $count"; else -> "" }
                Stage.OVER -> k.verdict()
                else -> ""
            }
            if (line.isNotEmpty()) Panel(Modifier.padding(top = 2.dp).widthIn(max = 470.dp), band = null, pad = 6.dp) { Txt(line, bold = true, size = 16.sp, align = TextAlign.Center) }
        }
        if (s == Stage.FLY && phase != Phase.AFTER) Box(Modifier.align(Alignment.BottomStart).padding(start = 34.dp, bottom = 24.dp)) {
            Panel(band = null, pad = 5.dp) { Txt(when (advice) { KiteFight.Advice.UP -> "Higher! ${if (k.byTouch) "Slide up" else p.asked.say}"; KiteFight.Advice.GOOD -> "Good. Hold it there"; else -> if (k.byTouch) "Too high! Slide down" else "Too high! Do it less" }, bold = true, size = 15.sp, lines = 1) }
        }
        if (!k.alone) Box(Modifier.align(Alignment.BottomEnd).padding(end = 34.dp, bottom = 24.dp)) { Panel(band = null, pad = 5.dp) { Txt(k.friend, bold = true, size = 15.sp, lines = 1) } }
        Row(Modifier.align(Alignment.BottomCenter).safe(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            when {
                problem != null -> { PlateButton("Try again") { game.tracker.stop(); game.tracker.start(owner, 1) }; PlateButton("Fly by touch", color = Paints.Cobalt, size = 19.sp) { k.begin(true, k.alone) } }
                s == Stage.OVER -> { PlateButton("Done", color = Paints.Vermilion, size = 17.sp, slim = true) { game.go(Screen.ATTRACT) }; PlateButton("Again", color = Paints.Cobalt, size = 17.sp, slim = true) { k.begin(k.byTouch, false) }; PlateButton("Send mine back", size = 21.sp) { k.begin(k.byTouch, true) } }
            }
        }
        SkipCorner(game::skip)
    }
}

@Composable
private fun Send(game: Game) {
    val k = game.kati; val context = LocalContext.current; val flight = k.packed
    LaunchedEffect(Unit) { game.tracker.stop() }
    Backdrop(Paints.Cobalt, lerp(Paints.Cobalt, SKY_BLUE, 0.25f), 0.24f, 0.5f) {
        if (flight != null) Row(Modifier.fillMaxSize().safe(), Arrangement.spacedBy(24.dp), Alignment.CenterVertically) {
            val cells = remember(flight) { Swarm.qr(flight.link()) }
            Canvas(Modifier.fillMaxHeight(0.96f).aspectRatio(1f, matchHeightConstraintsFirst = true).semantics { contentDescription = "Code for your kite" }) { val b = 7.dp.toPx(); drawRect(Paints.Marigold); qr(cells, Rect(b, b, size.width - b, size.height - b)); drawRect(Paints.Ink, style = Stroke(4.dp.toPx())) }
            Column(Modifier.weight(1f), Arrangement.spacedBy(9.dp)) {
                Sign("Your kite is packed", size = 34.sp, maxWidth = 380.dp)
                Panel(Modifier.fillMaxWidth(), band = null, pad = 11.dp) {
                    Txt(if (k.safe == Flight.ROUNDS) "You missed the wire all five times" else "You missed the wire ${k.safe} of ${Flight.ROUNDS} times", bold = true, size = 17.sp)
                    Txt("A friend with FaceOff can scan this without internet. The link opens in a browser.", size = 15.sp)
                }
                NameField(k.me, "Your name on the kite (optional)", 20, Modifier.fillMaxWidth(), onChange = k::me)
                PlateButton("Send the link", size = 22.sp) { Share.send(context, (if (k.me.isEmpty()) "Cut my kite, with your face: " else "${k.me} sent you a kite. Cut it with your face: ") + flight.link(), "Send your kite") }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { PlateButton("Fly again", color = Paints.Peacock, size = 16.sp, slim = true) { k.begin(k.byTouch, true) }; PlateButton("Done", color = Paints.Vermilion, size = 16.sp, slim = true) { game.go(Screen.ATTRACT) } }
            }
        }
    }
}
