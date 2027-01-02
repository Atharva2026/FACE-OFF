package com.faceoff.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.faceoff.Flag
import com.faceoff.core.Course
import com.faceoff.core.DefaultSettings
import com.faceoff.core.LaneLog
import com.faceoff.core.RaceLog
import com.faceoff.core.botSignal
import com.faceoff.game.Game
import com.faceoff.game.Mode
import com.faceoff.game.Screen
import com.faceoff.game.at
import com.faceoff.game.view
import kotlin.math.cos
import kotlin.math.sin

/** A wall of hand-painted film posters, one for each game. Every poster plays a little of its own film. */
@Composable
fun AttractScreen(game: Game) {
    val art = LocalArt.current; val clock = rememberClock(); val swing = rememberSwing()
    var racing by remember { mutableStateOf(false) }
    BackHandler(racing) { racing = false }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            sunburst(Offset(size.width * 0.5f, size.height * 0.2f), Paints.Marigold, WALL, clock.value * 1.6f)
            val s = size.height * 0.235f; val cx = size.width / 2; val base = size.height * 0.245f
            val drop = if (motionOn) bounce(clock.value * 1.5f) else 1f
            val both = art.width("FaceOff", s); val face = art.width("Face", s)
            with(art) {
                sign("Face", cx - both / 2, base - (1 - drop) * size.height * 0.5f, s, Paints.Rani, Paints.Cobalt, Align.LEFT, depth = s * 0.12f)
                sign("Off", cx - both / 2 + face, base - (1 - drop) * size.height * 0.7f, s, Paints.Peacock, Paints.Cobalt, Align.LEFT, depth = s * 0.12f)
                // What every Indian wall says, and what every Indian wall is covered with anyway
                if (!game.flags[Flag.REAL_GAME]) note("Yahan poster lagana mana hai", size.width - 58.dp.toPx(), size.height - 42.dp.toPx(), 19.dp.toPx(), lerp(Paints.Marigold, Paints.Ink, 0.62f), Align.RIGHT)
            }
            truckBand(0f, 15.dp.toPx(), flip = true); truckBand(size.height - 15.dp.toPx(), 15.dp.toPx())
            nimbuMirchi(Offset(size.width - 92.dp.toPx(), 13.dp.toPx()), 0.8.dp.toPx(), swing.value)
        }
        // The wall is longer than the screen, and the poster cut off at the edge says so.
        LazyRow(Modifier.fillMaxSize().padding(top = 104.dp, bottom = 76.dp), contentPadding = PaddingValues(start = 46.dp, end = 46.dp, top = 8.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val on = game.flags; val each = Modifier.width(188.dp).fillMaxHeight()
            item { RacePoster(each) { racing = true } }
            if (on[Flag.KAUNSA]) item { Poster("Kaunsa Muh?", "Find the secret face", Paints.Cobalt, 1.1f, clock, each, { game.guessing() }) { t -> secretFaces(t) } }
            if (on[Flag.PATANG]) item { Poster("Patang", "Fight kites with your face", Paints.Vermilion, -0.9f, clock, each, { game.kites() }) { t ->
                sky(t); val meet = sin(t * 0.7f)
                drawLine(Paints.Ink, Offset(0f, size.height * 0.2f), Offset(size.width, size.height * 0.2f), 3.dp.toPx())
                for (lane in 0..1) { val k = Offset(size.width * (if (lane == 0) 0.36f + 0.1f * meet else 0.64f - 0.1f * meet), size.height * (0.45f + 0.1f * sin(t * 1.3f + lane * 2.4f))); string(Offset(size.width * lane, size.height), k, t, lane); kite(k, size.height * 0.15f, Paints.lane(lane), sin(t * 1.4f + lane) * 12f, t) }
            } }
            if (on[Flag.KATI]) item { Poster("Kati Patang", "Send a kite, a friend cuts it", Paints.Peacock, 1.2f, clock, each, { game.sendKites() }) { t -> looseKite(t) } }
            if (on[Flag.HASNA]) item { Poster("Hasna Mana Hai", "First to smile loses", Paints.Rani, -1.1f, clock, each, { game.noLaughing() }) { t -> sillyMask(t) } }
            if (on[Flag.SHAKAL]) item { Poster("Wahi Shakal", "Your photos copy your face", Paints.Cobalt, 0.8f, clock, each, { game.sameFaces() }) { t -> drawRect(Color(0xFF0E5A4E)); studioWall(t) } }
            if (on[Flag.TAALA]) item { Poster("Taala", "Copy the face, open the lock", Paints.Vermilion, -1f, clock, each, { game.lock() }) { t ->
                shopShutter(1f); val level = 0.5f + 0.42f * sin(t * 0.9f)
                translate(size.width / 2, size.height * 0.46f) { scaleBy(size.height / 118f) { padlock(level, 0f, ((level - 0.84f) / 0.06f).coerceIn(0f, 1f)) } }
            } }
        }
        Row(Modifier.align(Alignment.BottomStart).safe().padding(start = 18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (game.flags[Flag.AWAAZ]) PlateButton("Awaaz", color = Paints.Peacock, size = 15.sp, slim = true) { game.talk() }
            if (game.flags[Flag.CARD]) PlateButton("Ishara Card", color = Paints.Rani, size = 15.sp, slim = true) { game.cards() }
            if (game.flags[Flag.ROOM]) PlateButton("Bina Taar", color = BRICK, size = 15.sp, slim = true) { game.room() }
            PlateButton("Garage", color = Paints.Cobalt, size = 15.sp, slim = true) { game.go(Screen.GARAGE) }
        }
        AirplaneChip(Modifier.align(Alignment.TopStart).safe().widthIn(max = 176.dp))
        if (game.flags[Flag.REAL_GAME]) KhidkiSign(Modifier.align(Alignment.BottomEnd).safe().padding(end = 14.dp)) { game.window() }
        if (racing) Box(Modifier.fillMaxSize().drawBehind { drawRect(Paints.Ink.copy(alpha = 0.72f)) }.clickable(remember { MutableInteractionSource() }, null) { racing = false }, Alignment.Center) {
            Panel(Modifier.clickable(remember { MutableInteractionSource() }, null) { }, pad = 20.dp) {
                Sign("Who is racing?", size = 36.sp, color = Paints.Rani)
                Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
                    if (game.flags[Flag.DUEL]) PlateButton("Face vs face", color = Paints.Rani, size = 21.sp, modifier = Modifier.height(72.dp)) { game.start(Mode.FACES) }
                    PlateButton("Face vs bot", color = Paints.Peacock, size = 21.sp, modifier = Modifier.height(72.dp)) { game.start(Mode.SOLO) }
                    PlateButton("Touch duel", color = Paints.Cobalt, size = 21.sp, modifier = Modifier.height(72.dp)) { game.start(Mode.TOUCH) }
                }
            }
        }
        SkipCorner(game::skip)
    }
}

private val WALL = Color(0xFFFF9500)
private val BRICK = Color(0xFF7A3B12)

/** The pot, and a face trying one thing after another. */
private fun DrawScope.secretFaces(t: Float) {
    val tries = listOf("Brows up", "Mouth open", "Left wink", "Cheek puff", "Pout", "Smile"); val i = (t / 1.25f).toInt(); val won = i % tries.size == tries.lastIndex; val u = t % 1.25f / 1.25f
    sunburst(Offset(size.width / 2, size.height), Paints.Night, lerp(Paints.Night, Paints.Rani, 0.3f), t * 4f)
    handi(Offset(size.width / 2, size.height * 0.23f), size.height * 0.1f, if (won) u else 0f, sin(t * 1.8f) * 5f)
    val near = if (won) sin(u * 3.14f) else 0.12f * sin(u * 3.14f)
    movedFace(Offset(size.width / 2, size.height * (0.78f - 0.1f * near)), size.height * 0.5f, tries[i % tries.size], t)
}

/** A kite that left one phone and hasn't reached the other. */
private fun DrawScope.looseKite(t: Float) {
    sky(t); val w = size.width; val h = size.height; val x = (t * 0.11f) % 1.4f - 0.2f; val at = Offset(w * x, h * (0.48f - 0.16f * sin(x.coerceIn(0f, 1f) * 3.14f)) + sin(t * 2.2f) * h * 0.03f)
    for (side in 0..1) { val c = Offset(w * (if (side == 0) 0.13f else 0.87f), h * 0.84f); val pw = h * 0.17f; drawRect(Paints.Ink, Offset(c.x - pw / 2, c.y - h * 0.15f), Size(pw, h * 0.3f)); drawRect(Paints.lane(side), Offset(c.x - pw / 2 + 5, c.y - h * 0.15f + 5), Size(pw - 10, h * 0.3f - 10)); drawCircle(Paints.Milk, pw * 0.17f, Offset(c.x, c.y)) }
    val end = Offset(at.x - w * 0.16f, at.y + h * 0.3f + sin(t * 3f) * 8f)
    drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(at.x, at.y); quadraticTo(at.x - w * 0.02f, at.y + h * 0.2f, end.x, end.y) }, Paints.Ink, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
    kite(at, h * 0.17f, Paints.Rani, sin(t * 1.7f) * 20f + 8f, t, tail = false)
}

/** The race poster runs a real race between two bots. */
@Composable
private fun RacePoster(modifier: Modifier, onClick: () -> Unit) {
    val art = LocalArt.current; val painter = remember { RacePainter(art) }; val clock = rememberClock()
    val demo = remember {
        val h = Course.build(8, 24)
        RaceLog(8, h, listOf(LaneLog("Bot", DefaultSettings, botSignal(3, h)), LaneLog("Bot", DefaultSettings, botSignal(4, h))))
    }
    val scene = remember { demo.view() }; val length = remember { Course.endOf(demo.hurdles) }
    Poster("Race", "Any movement is a jump", Paints.Peacock, -1.4f, clock, modifier, onClick) { s ->
        val t = (s * 1000).toLong() % length
        // Brows move with each bot's signal, exactly as they do with a player's.
        val now = com.faceoff.game.RaceView(scene.base, scene.lanes.mapIndexed { i, l -> com.faceoff.game.LaneView(l.hurdles, l.jumps, l.outcomes, demo.lanes[i].signal.at(t), l.on) })
        with(painter) { race(now, t, sky = 0.24f) }
    }
}

/** Paper pasted on a wall, a little crooked. The picture fills the top, the title sits in a painted strip below. */
@Composable
private fun Poster(name: String, line: String, strip: Color, tilt: Float, clock: State<Float>, modifier: Modifier, onClick: () -> Unit, film: DrawScope.(Float) -> Unit) {
    val source = remember { MutableInteractionSource() }; val pressed by source.collectIsPressedAsState(); val focused by source.collectIsFocusedAsState()
    val art = LocalArt.current
    Canvas(modifier.graphicsLayer { rotationZ = tilt; val k = if (pressed) 0.96f else 1f; scaleX = k; scaleY = k }
        .clickable(source, null, role = Role.Button, onClick = onClick).semantics { contentDescription = name; stateDescription = line }) {
        val b = 6.dp.toPx(); val foot = 58.dp.toPx(); val w = size.width - b * 2; val h = size.height - b * 2 - foot
        if (w <= 0f || h <= 0f) return@Canvas                       // no room for a picture
        drawRect(Paints.Ink, Offset(6.dp.toPx(), 7.dp.toPx()), size); drawRect(if (focused) Paints.Marigold else Paints.Milk); drawRect(Paints.Ink, style = Stroke(3.dp.toPx()))
        inset(b, b, b, b + foot) { clipRect { film(clock.value) } }
        drawRect(Paints.Ink, Offset(b, b), Size(w, h), style = Stroke(2.5.dp.toPx()))
        drawRect(strip, Offset(b, b + h), Size(w, foot)); drawRect(Paints.Ink, Offset(b, b + h), Size(w, foot), style = Stroke(2.5.dp.toPx()))
        with(art) {
            val want = 25.dp.toPx(); val px = want * (w * 0.9f / width(name, want)).coerceAtMost(1f)
            sign(name, size.width / 2, b + h + 29.dp.toPx(), px, Paints.Milk, depth = px * 0.07f, shine = false)
            val small = 13.5.dp.toPx(); note(line, size.width / 2, b + h + 48.dp.toPx(), small * (w * 0.94f / width(line, small, body)).coerceAtMost(1f), Paints.Milk, Align.CENTER)
        }
    }
}

/** Trying very hard not to laugh. */
private fun DrawScope.sillyMask(t: Float) {
    val c = Offset(size.width / 2, size.height * 0.56f); val u = size.height / 118f
    sunburst(c, lerp(Paints.Marigold, Paints.Vermilion, 0.2f), Paints.Marigold, t * 9f)
    val burst = ((t % 5f) - 3.9f).coerceIn(0f, 1f).let { if (it in 0.01f..0.99f) 1f else 0f }               // every five seconds it loses
    translate(c.x + sin(t * 40f) * (0.6f + burst * 2f) * u, c.y) {
        scaleBy(u) {
            for (i in 0 until 9) rotate(-72f + i * 18f, Offset(0f, 4f)) { translate(0f, -41f) { drawOval(if (i % 2 == 0) Paints.Vermilion else Paints.Milk, Offset(-6f, -13f), Size(12f, 20f)); drawOval(Paints.Ink, Offset(-6f, -13f), Size(12f, 20f), style = Stroke(1.8f)) } }
            drawOval(Paints.Rani, Offset(-34f, -42f), Size(68f, 90f)); drawOval(Paints.Ink, Offset(-34f, -42f), Size(68f, 90f), style = Stroke(3f))
            for (s in listOf(-1, 1)) {
                val e = Offset(s * 14f, -9f); val a = t * (if (s < 0) 6.5f else -5f)
                drawCircle(Paints.Milk, 11f, e); drawCircle(Paints.Ink, 11f, e, style = Stroke(2.4f)); drawCircle(Paints.Ink, 4.6f, Offset(e.x + cos(a) * 5f, e.y + sin(a) * 5f))
                drawLine(Paints.Ink, Offset(s * 5f, -24f - burst * 5f), Offset(s * 25f, -27f - burst * 3f), 5f, StrokeCap.Round)
            }
            if (burst > 0f) { drawArc(Paints.Ink, 0f, 180f, true, Offset(-17f, 6f), Size(34f, 44f)); drawOval(Paints.Vermilion, Offset(-8f, 19f), Size(16f, 9f)) }
            else drawLine(Paints.Ink, Offset(-10f, 27f), Offset(10f, 27f), 4.5f, StrokeCap.Round)
        }
    }
    with(MaskPainter()) { moustache(Offset(c.x + sin(t * 40f) * 0.6f * u, c.y + 14f * u), u * 0.95f, sin(t * 8f) * 6f) }
}

private fun bounce(t: Float): Float = if (t >= 1.6f) 1f else 1f - kotlin.math.exp(-t * 4.2f) * kotlin.math.cos(t * 7.5f)

/** Only says it when it's true. */
@Composable
private fun AirplaneChip(modifier: Modifier) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { on = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1; kotlinx.coroutines.delay(1500) } }
    if (on) Panel(modifier, band = null, pad = 6.dp) { Txt("Airplane mode is on. Everything still works.", size = 14.sp, bold = true) }
}

/** The lemon and chillies hang from the bumper and swing when the phone is moved. */
@Composable
private fun rememberSwing(): State<Float> {
    val context = LocalContext.current; val angle = remember { mutableFloatStateOf(0f) }
    DisposableEffect(Unit) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        var v = 0f; var last = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val dt = if (last == 0L) 0.016f else ((e.timestamp - last) / 1e9f).coerceIn(0f, 0.05f); last = e.timestamp
                // In landscape the phone's y axis runs along the screen's width.
                val pull = (e.values[1] * 3.2f).coerceIn(-32f, 32f)
                v += ((pull - angle.floatValue) * 42f - v * 2.1f) * dt
                angle.floatValue = (angle.floatValue + v * dt).coerceIn(-70f, 70f)
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
        }
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
        onDispose { sm.unregisterListener(listener) }
    }
    return angle
}

private val CHILLI = path { moveTo(0f, 0f); cubicTo(5f, 2f, 5f, 12f, 1f, 22f); cubicTo(0f, 24f, -2f, 22f, -2f, 19f); cubicTo(-4f, 12f, -5f, 3f, 0f, 0f); close() }

private fun DrawScope.nimbuMirchi(at: Offset, dp: Float, swing: Float) {
    translate(at.x, at.y) {
        scaleBy(dp) {
            rotate(swing, Offset.Zero) {
                drawLine(Paints.Ink, Offset.Zero, Offset(0f, 82f), 2f)
                for (i in 0 until 5) {
                    val y = 22f + i * 7f
                    for (s in listOf(-1, 1)) translate(0f, y) { rotate(s * (58f - i * 4) + swing * 0.3f, Offset.Zero) { drawPath(CHILLI, if (i == 1) Paints.Vermilion else Paints.Parrot); drawPath(CHILLI, Paints.Ink, style = Stroke(1.8f)) } }
                }
                drawOval(Paints.Marigold, Offset(-12f, 66f), Size(24f, 27f)); drawOval(Paints.Ink, Offset(-12f, 66f), Size(24f, 27f), style = Stroke(2.2f))
                drawCircle(Paints.Milk, 2.6f, Offset(-4f, 74f))
            }
        }
    }
}
