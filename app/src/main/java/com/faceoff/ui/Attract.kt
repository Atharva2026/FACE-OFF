package com.faceoff.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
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
import kotlin.math.sin

/** The back of the truck. Two bots race behind the lettering until somebody picks up the phone. */
@Composable
fun AttractScreen(game: Game) {
    val art = LocalArt.current; val painter = remember { RacePainter(art) }
    val clock = rememberClock()
    val demo = remember {
        val h = Course.build(8, 24)
        RaceLog(8, h, listOf(LaneLog("Bot", DefaultSettings, botSignal(3, h)), LaneLog("Bot", DefaultSettings, botSignal(4, h))))
    }
    val scene = remember { demo.view() }
    val length = remember { Course.endOf(demo.hurdles) }
    val swing = rememberSwing()
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val t = (clock.value * 1000).toLong() % length
            // Brows move with each bot's signal, exactly as they do with a player's.
            val now = com.faceoff.game.RaceView(scene.base, scene.lanes.mapIndexed { i, l -> com.faceoff.game.LaneView(l.hurdles, l.jumps, l.outcomes, demo.lanes[i].signal.at(t), l.on) })
            with(painter) { race(now, t, sky = 0.56f, bottom = 15.dp.toPx()) }
            val s = size.height * 0.36f
            val cx = size.width * 0.51f; val base = size.height * 0.36f
            val drop = if (motionOn) bounce(clock.value * 1.5f) else 1f
            val both = art.width("FaceOff", s)
            val face = art.width("Face", s)
            val k = (size.width * 0.57f / both).coerceAtMost(1f)
            with(art) {
                sign("Face", cx - both * k / 2, base - (1 - drop) * size.height * 0.5f, s * k, Paints.Rani, Paints.Cobalt, Align.LEFT, depth = s * 0.12f)
                sign("Off", cx - both * k / 2 + face * k, base - (1 - drop) * size.height * 0.7f, s * k, Paints.Peacock, Paints.Cobalt, Align.LEFT, depth = s * 0.12f)
            }
            truckBand(0f, 15.dp.toPx(), flip = true); truckBand(size.height - 15.dp.toPx(), 15.dp.toPx())
            nimbuMirchi(Offset(size.width - 92.dp.toPx(), 13.dp.toPx()), 1.dp.toPx(), swing.value)
        }
        // The plates sit right of the racers, so hurdles roll out from behind them.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val road = maxHeight * 0.56f
            Panel(Modifier.align(Alignment.TopCenter).offset(y = road - 43.dp), band = null, pad = 7.dp) { Txt("Race with any movement your face can make", bold = true, size = 18.sp) }
            Row(Modifier.align(Alignment.TopEnd).offset(y = road + (maxHeight - 15.dp - road) / 2 - 36.dp).windowInsetsPadding(WindowInsets(right = 30.dp)), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (game.flags[Flag.DUEL]) PlateButton("Face vs face", color = Paints.Rani, size = 21.sp, modifier = Modifier.height(72.dp)) { game.start(Mode.FACES) }
                PlateButton("Face vs bot", color = Paints.Peacock, size = 21.sp, modifier = Modifier.height(72.dp)) { game.start(Mode.SOLO) }
                PlateButton("Touch duel", color = Paints.Cobalt, size = 21.sp, modifier = Modifier.height(72.dp)) { game.start(Mode.TOUCH) }
            }
        }
        Column(Modifier.align(Alignment.TopStart).safe()) {
            PlateButton("Garage", color = Paints.Marigold, ink = Paints.Milk, size = 17.sp, modifier = Modifier.height(52.dp)) { game.go(Screen.GARAGE) }
            if (game.flags[Flag.AWAAZ]) PlateButton("Awaaz", color = Paints.Cobalt, size = 17.sp, modifier = Modifier.padding(top = 6.dp).height(52.dp)) { game.talk() }
            if (game.flags[Flag.TAALA]) PlateButton("Taala", color = Paints.Vermilion, size = 17.sp, modifier = Modifier.padding(top = 6.dp).height(52.dp)) { game.lock() }
        }
        AirplaneChip(Modifier.align(Alignment.BottomEnd).safe())
        SkipCorner(game::skip)
    }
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
