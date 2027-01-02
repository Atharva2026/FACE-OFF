package com.faceoff.ui

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.faceoff.R

val LocalArt = staticCompositionLocalOf<Art> { error("no art") }

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun baloo(w: Int) = Font(R.font.baloo2, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
val Baloo = FontFamily(baloo(500), baloo(700), baloo(800))

/** Clean display face used by the new home and controller shell. */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun space(w: Int) = Font(R.font.spacegrotesk, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
val Space = FontFamily(space(400), space(500), space(600), space(700))

/** Respects the phone's "remove animations" setting. */
val motionOn: Boolean get() = ValueAnimator.areAnimatorsEnabled()

@Composable
fun Txt(text: String, modifier: Modifier = Modifier, size: TextUnit = 17.sp, color: Color = Paints.Ink, bold: Boolean = false, align: TextAlign = TextAlign.Start, lines: Int = Int.MAX_VALUE, face: FontFamily = Baloo) {
    BasicText(text, modifier, TextStyle(color = color, fontSize = size, fontFamily = face, fontWeight = if (bold) (if (face == Space) FontWeight(700) else FontWeight(800)) else FontWeight(500),
        textAlign = align, lineHeight = size * 1.24f), maxLines = lines)
}

/** Painted lettering as a layout element. Screen readers read it as a heading. */
@Composable
fun Sign(text: String, modifier: Modifier = Modifier, size: TextUnit = 40.sp, color: Color = Paints.Marigold, shadow: Color = Paints.Ink, maxWidth: Dp = Dp.Infinity) {
    val art = LocalArt.current; val d = LocalDensity.current
    val px = with(d) {
        val want = size.toPx(); val limit = maxWidth.toPx()
        val w = art.width(text, want) + want * 0.3f
        if (w > limit) want * limit / w else want
    }
    val w = art.width(text, px) + px * 0.3f
    Canvas(modifier.size(with(d) { w.toDp() }, with(d) { (px * 1.22f).toDp() }).semantics { contentDescription = text; heading() }) {
        with(art) { sign(text, px * 0.1f, px * 0.92f, px, color, shadow, Align.LEFT) }
    }
}

/** A painted plate that sinks when pressed. */
@Composable
fun PlateButton(text: String, modifier: Modifier = Modifier, color: Color = Paints.Rani, ink: Color = Paints.Milk, size: TextUnit = 22.sp, enabled: Boolean = true, slim: Boolean = false, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState(); val focused by source.collectIsFocusedAsState()
    val art = LocalArt.current; val d = LocalDensity.current
    val px = with(d) { size.toPx() }
    val w = with(d) { art.width(text, px).toDp() } + if (slim) 25.dp else 40.dp
    val paint = if (enabled) color else lerp(color, Color(0xFF8D84A0), 0.75f)
    Box(modifier.defaultMinSize(minWidth = w, minHeight = if (slim) 48.dp else 58.dp)
        .clickable(source, null, enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = text }
        .drawBehind {
            val depth = 7.dp.toPx(); val sink = if (pressed) depth * 0.8f else 0f
            val r = CornerRadius(12.dp.toPx()); val face = Size(this.size.width - 2.dp.toPx(), this.size.height - depth)
            drawRoundRect(Paints.Ink, Offset(0f, depth), face, r)
            drawRoundRect(paint, Offset(0f, sink), face, r)
            drawRoundRect(Paints.Ink, Offset(0f, sink), face, r, style = Stroke(3.dp.toPx()))
            val i = 5.5.dp.toPx()
            drawRoundRect(if (focused) Paints.Marigold else ink.copy(alpha = 0.55f), Offset(i, sink + i), Size(face.width - i * 2, face.height - i * 2), CornerRadius(8.dp.toPx()), style = Stroke(if (focused) 4.dp.toPx() else 1.5.dp.toPx()))
            with(art) { sign(text, face.width / 2, sink + face.height / 2 + px * 0.33f, px, ink, depth = px * 0.07f, shine = false) }
        })
}

/** A quieter choice: plain words, underlined with a brush stroke. */
@Composable
fun TextButton(text: String, modifier: Modifier = Modifier, color: Color = Paints.Ink, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }; val focused by source.collectIsFocusedAsState()
    Box(modifier.defaultMinSize(minHeight = 48.dp).clickable(source, null, role = Role.Button, onClick = onClick).padding(horizontal = 10.dp), Alignment.Center) {
        Txt(text, Modifier.drawBehind { drawLine(color, Offset(0f, size.height * 0.94f), Offset(size.width, size.height * 0.9f), if (focused) 9f else 5f, androidx.compose.ui.graphics.StrokeCap.Round) }, bold = true, color = color)
    }
}

/** A tailgate panel: flat enamel, ink edge, painted teeth along the top. */
@Composable
fun Panel(modifier: Modifier = Modifier, color: Color = Paints.Milk, band: Color? = Paints.Vermilion, pad: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.drawBehind {
        drawRect(Paints.Ink, Offset(5.dp.toPx(), 6.dp.toPx()), size)
        drawRect(color)
        if (band != null) truckBand(0f, 13.dp.toPx(), band, flip = true)
        drawRect(Paints.Ink, style = Stroke(3.5.dp.toPx()))
    }.padding(start = pad, end = pad, top = if (band != null) pad + 11.dp else pad, bottom = pad), content = content)
}

/** The switch is a truck headlamp: dipped or lit. */
@Composable
fun HeadlampSwitch(title: String, detail: String, on: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(modifier.toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(46.dp)) {
            val c = Offset(size.width * 0.45f, center.y); val r = size.height * 0.3f
            if (on) for (i in -2..2) rotateAt(i * 17f, c) { drawLine(Paints.Marigold, Offset(c.x + r * 1.35f, c.y), Offset(c.x + r * 1.95f, c.y), 3.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round) }
            drawCircle(Paints.Ink, r * 1.16f, c); drawCircle(if (on) Paints.Marigold else Color(0xFF8D84A0), r * 0.94f, c); drawCircle(if (on) Paints.Milk else Color(0xFFB9B2C6), r * 0.5f, c)
        }
        Column(Modifier.padding(start = 8.dp).weight(1f)) { Txt(title, bold = true, size = 17.sp); Txt(detail, size = 14.sp) }
        Txt(if (on) "On" else "Off", Modifier.padding(start = 8.dp).clearAndSetSemantics { }, bold = true, color = if (on) Color(0xFF2C7A22) else Paints.Ink)
    }
}

private inline fun androidx.compose.ui.graphics.drawscope.DrawScope.rotateAt(deg: Float, at: Offset, block: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit) {
    drawContext.canvas.save(); drawContext.transform.rotate(deg, at); block(); drawContext.canvas.restore()
}

/** Invisible. A long press moves the demo on. */
@Composable
fun BoxScope.SkipCorner(onSkip: () -> Unit) {
    val act by rememberUpdatedState(onSkip)
    Box(Modifier.align(Alignment.TopEnd).size(76.dp, 64.dp).clearAndSetSemantics { }.pointerInput(Unit) { detectTapGestures(onLongPress = { act() }) })
}

/** Sunburst backdrop with the painted bands every panel screen shares. */
@Composable
fun Backdrop(a: Color, b: Color, cx: Float = 0.5f, cy: Float = 0.55f, content: @Composable BoxScope.() -> Unit) {
    val turn = rememberClock()
    Box(Modifier.fillMaxSize().drawBehind {
        sunburst(Offset(size.width * cx, size.height * cy), a, b, turn.value * 2.2f)
        truckBand(0f, 15.dp.toPx(), flip = true); truckBand(size.height - 15.dp.toPx(), 15.dp.toPx())
    }, content = content)
}

/** Seconds since this appeared. Read it while drawing, so only the drawing repeats. */
@Composable
fun rememberClock(): State<Float> {
    val s = remember { mutableFloatStateOf(0f) }
    if (motionOn) LaunchedEffect(Unit) { var t0 = 0L; while (true) withFrameNanos { if (t0 == 0L) t0 = it; s.floatValue = (it - t0) / 1e9f } }
    return s
}

/** Keeps content clear of the camera hole and the painted bands. */
@Composable
fun Modifier.safe(): Modifier = this.windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets(left = 26.dp, right = 26.dp))).padding(top = 22.dp, bottom = 22.dp)

/** The rules on one card, a line for each. It stays until somebody taps, so nobody has to read fast. */
@Composable
fun HowTo(lines: List<String>, go: String, modifier: Modifier = Modifier, onGo: () -> Unit) {
    Panel(modifier.semantics { liveRegion = LiveRegionMode.Polite }, pad = 13.dp) {
        Sign("How to play", size = 28.sp, color = Paints.Rani)
        for (l in lines) Txt(l, Modifier.padding(top = 3.dp), bold = true, size = 16.sp)
        PlateButton(go, Modifier.padding(top = 8.dp).align(Alignment.CenterHorizontally), size = 22.sp, onClick = onGo)
    }
}
