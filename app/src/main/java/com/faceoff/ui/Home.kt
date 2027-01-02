package com.faceoff.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.faceoff.Flag
import com.faceoff.game.Game
import com.faceoff.game.Mode
import kotlin.math.sin

/** Colours of the new shell: dark, calm, with two signal colours. */
internal object Ui {
    val Bg = Color(0xFF0B0D14)
    val Bg2 = Color(0xFF10141F)
    val Surface = Color(0xFF151926)
    val Surface2 = Color(0xFF1E2434)
    val Border = Color(0xFF2A3145)
    val Text = Color(0xFFF4F6FC)
    val Muted = Color(0xFF98A3BA)
    val Lime = Color(0xFFC8FF3D)
    val Cyan = Color(0xFF40D9FF)
    val Coral = Color(0xFFFF6B6B)
    val Violet = Color(0xFF8D7CFF)
    val Ink = Color(0xFF0B0D14)
}

/** The new front door: one clear promise, one primary action, and the arcade one tap away. */
@Composable
fun HomeScreen(game: Game) {
    var arcade by remember { mutableStateOf(false) }
    var racing by remember { mutableStateOf(false) }
    BackHandler(arcade) { arcade = false }
    BackHandler(racing) { racing = false }
    if (arcade) {
        Box(Modifier.fillMaxSize()) {
            AttractScreen(game)
            Row(Modifier.align(Alignment.TopCenter).padding(top = 12.dp)) {
                HomePillButton("← Home", accent = Ui.Cyan) { arcade = false }
            }
        }
        return
    }
    Box(Modifier.fillMaxSize().background(Ui.Bg)) {
        HomeBackdrop()
        Column(Modifier.fillMaxSize().safe().padding(horizontal = 8.dp, vertical = 2.dp)) {
            // Leave the top-right corner free for the presenter's invisible long-press-to-skip corner.
            Row(Modifier.fillMaxWidth().padding(end = 66.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(Ui.Lime), Alignment.Center) {
                    Canvas(Modifier.size(22.dp)) {
                        val w = size.width; val h = size.height
                        drawCircle(Ui.Ink, w * 0.42f, Offset(center.x, h * 0.16f))
                        drawArc(Ui.Ink, 20f, 140f, false, Offset(w * 0.16f, h * 0.18f), androidx.compose.ui.geometry.Size(w * 0.68f, h * 0.68f), style = Stroke(w * 0.13f, cap = StrokeCap.Round))
                        drawCircle(Ui.Ink, w * 0.08f, Offset(w * 0.33f, h * 0.45f)); drawCircle(Ui.Ink, w * 0.08f, Offset(w * 0.67f, h * 0.45f))
                    }
                }
                Txt("FaceOff", Modifier.padding(start = 10.dp), size = 24.sp, color = Ui.Text, bold = true, face = Space)
                Spacer(Modifier.weight(1f))
                HomePill("On-device AI", Ui.Lime)
                Spacer(Modifier.width(8.dp))
                HomePillButton("Garage", Ui.Muted) { game.go(com.faceoff.game.Screen.GARAGE) }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1.08f).fillMaxHeight()) {
                    Txt("UNIVERSAL GESTURE CONTROLLER", color = Ui.Lime, size = 11.sp, bold = true, face = Space)
                    Txt("Play any game.\nHands-free.", Modifier.padding(top = 3.dp), size = 30.sp, color = Ui.Text, bold = true, face = Space, lines = 2)
                    Txt("Your hands and face become swipes, taps and joysticks over any Android game. No game changes, nothing leaves the phone.", Modifier.padding(top = 5.dp), size = 13.sp, color = Ui.Muted, face = Space, lines = 2)
                    Spacer(Modifier.height(8.dp))
                    HomePrimaryButton("Open Controller", Modifier.fillMaxWidth()) { game.window() }
                    Spacer(Modifier.height(7.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        HomeSecondaryButton("Race a friend", accent = Ui.Coral) { racing = true }
                        if (game.flags[Flag.AWAAZ]) HomeSecondaryButton("Awaaz", accent = Ui.Cyan) { game.talk() }
                        HomeSecondaryButton("Arcade", accent = Ui.Violet) { arcade = true }
                    }
                    Spacer(Modifier.weight(1f))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Dot(Ui.Lime); Txt("On-device", Modifier.padding(start = 4.dp, end = 10.dp), size = 11.sp, color = Ui.Muted, face = Space)
                        Dot(Ui.Cyan); Txt("No account", Modifier.padding(start = 4.dp, end = 10.dp), size = 11.sp, color = Ui.Muted, face = Space)
                        Dot(Ui.Violet); Txt("Video never saved", Modifier.padding(start = 4.dp), size = 11.sp, color = Ui.Muted, face = Space)
                    }
                }
                HeroCard(Modifier.weight(0.92f).fillMaxHeight()) { game.window() }
            }
        }
        if (racing) RaceChooser(game) { racing = false }
        SkipCorner(game::skip)
    }
}

@Composable
private fun HomeBackdrop() {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.linearGradient(listOf(Ui.Bg2, Ui.Bg, Color(0xFF0A0C13)), start = androidx.compose.ui.geometry.Offset.Zero, end = androidx.compose.ui.geometry.Offset(size.width, size.height)))
        drawCircle(Brush.radialGradient(listOf(Ui.Lime.copy(alpha = 0.14f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(size.width * 0.13f, size.height * 0.08f), radius = size.width * 0.55f), size.width * 0.55f, androidx.compose.ui.geometry.Offset(size.width * 0.13f, size.height * 0.08f))
        drawCircle(Brush.radialGradient(listOf(Ui.Cyan.copy(alpha = 0.12f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(size.width * 0.88f, size.height * 0.8f), radius = size.width * 0.45f), size.width * 0.45f, androidx.compose.ui.geometry.Offset(size.width * 0.88f, size.height * 0.8f))
        val step = 34.dp.toPx(); var x = step / 2
        while (x < size.width) { var y = step / 2; while (y < size.height) { drawCircle(Ui.Text.copy(alpha = 0.035f), 1.1.dp.toPx(), androidx.compose.ui.geometry.Offset(x, y)); y += step }; x += step }
    }
}

@Composable
private fun HeroCard(modifier: Modifier, onClick: () -> Unit) {
    val clock = rememberClock()
    val shape = RoundedCornerShape(24.dp)
    Column(modifier.clip(shape).background(Ui.Surface.copy(alpha = 0.92f)).border(1.dp, Ui.Border, shape).clickable(role = Role.Button, onClick = onClick).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(Ui.Lime)
            Txt("LIVE PREVIEW", Modifier.padding(start = 6.dp), size = 11.sp, color = Ui.Muted, bold = true, face = Space)
            Spacer(Modifier.weight(1f))
            HomePill("Any offline game", Ui.Cyan)
        }
        Canvas(Modifier.weight(1f).fillMaxWidth().padding(vertical = 4.dp)) {
            val t = clock.value
            val w = size.width; val h = size.height
            // Camera frame
            val frame = androidx.compose.ui.geometry.Rect(w * 0.08f, h * 0.06f, w * 0.92f, h * 0.88f)
            val corner = 15.dp.toPx()
            drawRoundRect(Ui.Border, frame.topLeft, androidx.compose.ui.geometry.Size(frame.width, frame.height), androidx.compose.ui.geometry.CornerRadius(corner))
            for (i in 0..3) {
                val x0 = if (i % 2 == 0) frame.left else frame.right; val y0 = if (i < 2) frame.top else frame.bottom
                val sx = if (i % 2 == 0) 1f else -1f; val sy = if (i < 2) 1f else -1f; val len = 18.dp.toPx()
                drawLine(Ui.Cyan.copy(alpha = 0.8f), androidx.compose.ui.geometry.Offset(x0, y0), androidx.compose.ui.geometry.Offset(x0 + sx * len, y0), 2.4.dp.toPx(), StrokeCap.Round)
                drawLine(Ui.Cyan.copy(alpha = 0.8f), androidx.compose.ui.geometry.Offset(x0, y0), androidx.compose.ui.geometry.Offset(x0, y0 + sy * len), 2.4.dp.toPx(), StrokeCap.Round)
            }
            // Face outline, slightly breathing
            val fc = androidx.compose.ui.geometry.Offset(w * 0.34f, h * 0.4f)
            val fr = minOf(w, h) * 0.13f
            drawOval(Ui.Cyan.copy(alpha = 0.18f), androidx.compose.ui.geometry.Offset(fc.x - fr * 0.75f, fc.y - fr), androidx.compose.ui.geometry.Size(fr * 1.5f, fr * 2f))
            drawOval(Ui.Cyan.copy(alpha = 0.75f), androidx.compose.ui.geometry.Offset(fc.x - fr * 0.75f, fc.y - fr), androidx.compose.ui.geometry.Size(fr * 1.5f, fr * 2f), style = Stroke(2.dp.toPx()))
            val blink = (sin(t * 1.5f) * 0.5f + 0.5f).let { if (it > 0.92f) 0.25f else 1f }
            for (s in listOf(-1, 1)) drawCircle(Ui.Cyan, fr * 0.11f * blink, androidx.compose.ui.geometry.Offset(fc.x + s * fr * 0.3f, fc.y - fr * 0.18f))
            drawArc(Ui.Cyan.copy(alpha = 0.8f), 20f, 140f, false, androidx.compose.ui.geometry.Offset(fc.x - fr * 0.3f, fc.y + fr * 0.12f), androidx.compose.ui.geometry.Size(fr * 0.6f, fr * 0.45f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            // Landmark dots around the face
            val pts = listOf(-0.25f to -0.95f, 0.25f to -0.95f, -0.66f to -0.35f, 0.66f to -0.35f, -0.5f to 0.35f, 0.5f to 0.35f, 0f to 0.6f, 0f to 0.95f, -0.32f to -0.18f, 0.32f to -0.18f)
            for (p in pts) drawCircle(Ui.Cyan.copy(alpha = 0.55f), 2.dp.toPx(), androidx.compose.ui.geometry.Offset(fc.x + p.first * fr, fc.y + p.second * fr))
            // Hand skeleton, waving gently
            val hbase = androidx.compose.ui.geometry.Offset(w * 0.68f + sin(t * 1.1f) * w * 0.015f, h * 0.58f + sin(t * 1.7f) * h * 0.018f)
            val u = minOf(w, h) * 0.11f
            val joints = listOf(
                0f to 0.72f, -0.5f to 0.42f, -0.78f to 0.12f, -0.95f to -0.16f, -1.02f to -0.44f,
                -0.42f to 0.05f, -0.5f to -0.3f, -0.54f to -0.58f, -0.52f to -0.82f,
                -0.12f to -0.05f, -0.12f to -0.44f, -0.1f to -0.76f, -0.06f to -1.02f,
                0.18f to 0.0f, 0.28f to -0.36f, 0.36f to -0.64f, 0.46f to -0.86f,
                0.42f to 0.14f, 0.6f to -0.12f, 0.76f to -0.32f, 0.92f to -0.5f,
            )
            fun at(i: Int) = androidx.compose.ui.geometry.Offset(hbase.x + joints[i].first * u, hbase.y + joints[i].second * u)
            val links = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 0 to 5, 5 to 6, 6 to 7, 7 to 8, 5 to 9, 9 to 10, 10 to 11, 11 to 12, 9 to 13, 13 to 14, 14 to 15, 15 to 16, 13 to 17, 17 to 18, 18 to 19, 19 to 20, 0 to 17)
            for ((a, b) in links) drawLine(Ui.Lime.copy(alpha = 0.8f), at(a), at(b), 3.dp.toPx(), StrokeCap.Round)
            for (i in 0..20) drawCircle(if (i == 4 || i == 8) Ui.Coral else Ui.Lime, if (i == 4 || i == 8) 4.2.dp.toPx() else 2.8.dp.toPx(), at(i))
            // Swipe arrow pulses around the hand
            val step = (t % 2.4f) / 2.4f
            val dirs = listOf(-1f to 0f, 1f to 0f, 0f to -1f, 0f to 1f)
            val dir = dirs[(t / 2.4f).toInt() % dirs.size]
            val a = androidx.compose.ui.geometry.Offset(w * 0.68f + dir.first * w * (0.15f + 0.08f * step), h * 0.53f + dir.second * h * (0.2f + 0.08f * step))
            val alpha = (1f - step).coerceIn(0f, 1f) * 0.9f
            val len = 13.dp.toPx()
            drawLine(Ui.Lime.copy(alpha = alpha), a, androidx.compose.ui.geometry.Offset(a.x - dir.first * len, a.y - dir.second * len), 3.5.dp.toPx(), StrokeCap.Round)
            val perp = androidx.compose.ui.geometry.Offset(-dir.second, dir.first) * (len * 0.55f)
            val tip = a; val back = androidx.compose.ui.geometry.Offset(a.x - dir.first * len, a.y - dir.second * len)
            drawLine(Ui.Lime.copy(alpha = alpha), tip, back + perp, 3.5.dp.toPx(), StrokeCap.Round)
            drawLine(Ui.Lime.copy(alpha = alpha), tip, back - perp, 3.5.dp.toPx(), StrokeCap.Round)
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { HomePill("Hand swipes", Ui.Lime); HomePill("Pinch = tap", Ui.Coral) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { HomePill("Face moves", Ui.Cyan); HomePill("Two-fist sticks", Ui.Violet) }
        }
    }
}

@Composable
private fun HomePill(text: String, color: Color) {
    Txt(text, Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f)).border(1.dp, color.copy(alpha = 0.3f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 3.dp), size = 10.sp, color = color, bold = true, face = Space)
}

@Composable
private fun Dot(color: Color) { Box(Modifier.size(6.dp).clip(CircleShape).background(color)) }

@Composable
private fun HomePrimaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }; val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.975f else 1f, label = "press")
    Row(modifier.height(46.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(RoundedCornerShape(13.dp)).background(Ui.Lime)
        .clickable(source, null, role = Role.Button, onClick = onClick).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(text, Modifier.weight(1f), size = 17.sp, color = Ui.Ink, bold = true, face = Space, lines = 1)
        Box(Modifier.size(26.dp).clip(CircleShape).background(Ui.Ink), Alignment.Center) {
            Canvas(Modifier.size(12.dp)) { drawLine(Ui.Lime, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.2.dp.toPx(), StrokeCap.Round); drawLine(Ui.Lime, Offset(size.width * 0.55f, size.height * 0.15f), Offset(size.width, size.height / 2), 2.2.dp.toPx(), StrokeCap.Round); drawLine(Ui.Lime, Offset(size.width * 0.55f, size.height * 0.85f), Offset(size.width, size.height / 2), 2.2.dp.toPx(), StrokeCap.Round) }
        }
    }
}

@Composable
private fun HomeSecondaryButton(text: String, accent: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }; val pressed by source.collectIsPressedAsState()
    Row(modifier.height(34.dp).graphicsLayer { scaleX = if (pressed) 0.97f else 1f; scaleY = if (pressed) 0.97f else 1f }
        .clip(RoundedCornerShape(10.dp)).background(Ui.Surface2).border(1.dp, Ui.Border, RoundedCornerShape(10.dp)).clickable(source, null, role = Role.Button, onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Dot(accent); Txt(text, Modifier.padding(start = 6.dp), size = 13.sp, color = Ui.Text, bold = true, face = Space, lines = 1)
    }
}

@Composable
private fun HomePillButton(text: String, accent: Color, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Txt(text, Modifier.clip(RoundedCornerShape(50)).background(Ui.Surface.copy(alpha = 0.94f)).border(1.dp, Ui.Border, RoundedCornerShape(50))
        .clickable(source, null, role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp), size = 14.sp, color = accent, bold = true, face = Space)
}

@Composable
private fun RaceChooser(game: Game, close: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Ui.Bg.copy(alpha = 0.78f)).clickable(remember { MutableInteractionSource() }, null, onClick = close), Alignment.Center) {
        Column(Modifier.widthIn(max = 620.dp).clip(RoundedCornerShape(24.dp)).background(Ui.Surface).border(1.dp, Ui.Border, RoundedCornerShape(24.dp))
            .clickable(remember { MutableInteractionSource() }, null) { }.padding(22.dp), Arrangement.spacedBy(12.dp)) {
            Txt("Who is racing?", size = 26.sp, color = Ui.Text, bold = true, face = Space)
            Txt("Each player teaches one face move, then jumps hurdles with it. Touch duel needs no camera.", size = 15.sp, color = Ui.Muted, face = Space)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (game.flags[Flag.DUEL]) HomeSecondaryButton("Face vs face", Ui.Coral, Modifier.weight(1f)) { close(); game.start(Mode.FACES) }
                HomeSecondaryButton("Face vs bot", Ui.Cyan, Modifier.weight(1f)) { close(); game.start(Mode.SOLO) }
                HomeSecondaryButton("Touch duel", Ui.Lime, Modifier.weight(1f)) { close(); game.start(Mode.TOUCH) }
            }
        }
    }
}
