package com.faceoff.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.faceoff.Flag
import com.faceoff.core.MissKind
import com.faceoff.core.Score
import com.faceoff.core.TUNE_COLUMNS
import com.faceoff.core.verdictLine
import com.faceoff.game.Game
import com.faceoff.game.LaneView
import com.faceoff.game.RaceView
import com.faceoff.game.Screen
import com.faceoff.game.VEHICLES
import com.faceoff.game.at
import com.faceoff.game.view
import com.faceoff.voice.Fx

/** Quarter speed over the hurdle you hit, with your ghost clearing it and your own curve underneath. Drag to scrub. */
@Composable
fun RewindScreen(game: Game) {
    val art = LocalArt.current; val painter = remember { RacePainter(art) }; val curves = remember { CurvePainter(art) }
    val lane = game.rewindLane
    val r = game.rewinds[lane] ?: return
    val log = game.rounds.lastOrNull()?.log ?: return
    val scene = remember(r) { log.view(lane) }
    val ghost = remember(r) { if (r.ghostJump != null) log.view(lane, r.tuned).lanes[0] else null }
    var t by remember(r) { mutableFloatStateOf(r.to.toFloat()) }
    var held by remember(r) { mutableStateOf(false) }

    LaunchedEffect(r) {
        game.sound.play(Fx.REWIND)
        var last = 0L; var back = motionOn; var crashed = false
        if (!back) t = r.from.toFloat()
        while (true) withFrameNanos { f ->
            val dt = if (last == 0L) 0f else (f - last) / 1e6f; last = f
            if (held) { back = false; return@withFrameNanos }
            if (back) { t -= dt * (r.to - r.from) / 650f; if (t <= r.from) { t = r.from.toFloat(); back = false } }
            else if (t < r.to) {
                t = minOf(t + dt * 0.25f, r.to.toFloat())
                if (!crashed && t > r.contact + 50) { crashed = true; game.sound.play(Fx.CRASH, 0.7f, 0.6f) }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Canvas(Modifier.fillMaxWidth().weight(0.38f).semantics { contentDescription = "Slow motion replay" }) {
                drawContext.canvas.save(); drawContext.canvas.clipRect(0f, 0f, size.width, size.height)
                val l = scene.lanes[0]; val ms = t.toLong()
                val now = RaceView(scene.base, listOf(LaneView(l.hurdles, l.jumps, l.outcomes, log.lanes[lane].signal.at(ms), l.on)))
                with(painter) { race(now, ms, sky = 0.42f, ghost = ghost, vehicles = listOf(lane)) }
                drawContext.canvas.restore()
            }
            Canvas(Modifier.fillMaxWidth().weight(0.62f).pointerInput(r) {
                awaitEachGesture {
                    val d = awaitFirstDown(); held = true
                    fun to(x: Float) { val pad = 44.dp.toPx(); t = (r.from + (x - pad) / (size.width - pad * 2) * (r.to - r.from)).coerceIn(r.from.toFloat(), r.to.toFloat()) }
                    to(d.position.x)
                    while (true) { val c = awaitPointerEvent().changes.firstOrNull() ?: break; if (!c.pressed) break; to(c.position.x); c.consume() }
                    held = false
                }
            }.semantics { contentDescription = "Your movement, drawn as a curve. " + r.verdictLine() }) {
                drawRect(Paints.Milk); truckBand(-2f, 12.dp.toPx(), flip = true)
                with(curves) { curve(log.lanes[lane].signal, r, t.toLong(), Offset(44.dp.toPx(), 15.dp.toPx()), Size(size.width - 88.dp.toPx(), size.height - 76.dp.toPx()), 13.5f.dp.toPx()) }
            }
        }
        Row(Modifier.align(Alignment.TopCenter).padding(top = 8.dp), Arrangement.spacedBy(10.dp)) {
            if (game.rewinds.size > 1) for (i in game.people) if (game.rewinds[i] != null)
                PlateButton(VEHICLES[i], color = if (i == lane) Paints.lane(i) else lerp(Paints.lane(i), Paints.Ink, 0.55f), size = 16.sp, slim = true) { game.rewindLane = i }
        }
        Row(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets(left = 40.dp, right = 40.dp, bottom = 8.dp)).fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Txt(r.verdictLine(), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, size = 18.sp, bold = true, color = if (r.kind <= MissKind.SETTING_DEAF) Color(0xFFB81F10) else Paints.Ink)
            if (game.flags[Flag.TUNE]) PlateButton("Find a better setting", size = 19.sp, slim = true) { game.openTune(lane) }
            else PlateButton("See the results", size = 19.sp, slim = true) { game.go(Screen.RESULTS) }
        }
        SkipCorner(game::skip)
    }
}

private val LEAD_WORDS = mapOf(0 to "Wait for it", 40 to "40 ms early", 80 to "80 ms early", 120 to "120 ms early")

/** Every setting the phone just tried on your race, as a wall of painted tiles. */
@Composable
fun TuneScreen(game: Game) {
    val v = game.tuneView
    Backdrop(Paints.Cobalt, lerp(Paints.Cobalt, Paints.Ink, 0.22f), 0.35f) {
        if (v == null) { Sign("Trying every setting", Modifier.align(Alignment.Center), color = Paints.Milk); return@Backdrop }
        val art = LocalArt.current
        val flip = remember(v) { androidx.compose.animation.core.Animatable(if (motionOn) 0f else 1f) }
        LaunchedEffect(v) { game.sound.play(Fx.SHUTTER, 0.5f); flip.animateTo(1f, androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.LinearEasing)); game.sound.play(Fx.BELL) }
        Row(Modifier.fillMaxSize().safe(), Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Sign("${v.cells.size} settings, one race", size = 30.sp, color = Paints.Milk)
                Txt("Each tile replays your own movement. The number is how many jumps went wrong." + if (v.pick.score.cost > v.cells.minOf { it.score.cost }) " Settings that clear fewer hurdles are skipped." else "", color = Paints.Milk, size = 15.sp, bold = true)
                val best = v.cells.minOf { it.score.cost }; val worst = v.cells.maxOf { it.score.cost }.coerceAtLeast(best + 1)
                Canvas(Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp).semantics { contentDescription = "Best setting: threshold ${v.pick.settings.on}, early-fire ${v.pick.settings.leadMs} milliseconds, ${v.pick.score.cost} jumps wrong" }) {
                    val left = 82.dp.toPx(); val foot = 24.dp.toPx()
                    val w = (size.width - left) / TUNE_COLUMNS; val h = ((size.height - foot) / v.rows.size).coerceAtMost(w * 1.9f)
                    val gap = 2.5.dp.toPx()
                    for ((n, c) in v.cells.withIndex()) {
                        val col = n % TUNE_COLUMNS; val row = n / TUNE_COLUMNS
                        val p = ((flip.value * 1.5f - col / TUNE_COLUMNS.toFloat()) * 3f).coerceIn(0f, 1f)
                        if (p == 0f) continue
                        val k = (c.score.cost - best).toFloat() / (worst - best)
                        val paint = if (k < 0.5f) lerp(Paints.Parrot, Paints.Marigold, k * 2) else lerp(Paints.Marigold, Paints.Vermilion, k * 2 - 1)
                        val x = left + col * w; val y = row * h; val th = (h - gap * 2) * p
                        drawRect(paint, Offset(x + gap, y + h / 2 - th / 2), Size(w - gap * 2, th)); drawRect(Paints.Ink, Offset(x + gap, y + h / 2 - th / 2), Size(w - gap * 2, th), style = Stroke(1.6.dp.toPx()))
                        if (p == 1f) with(art) { note("${c.score.cost}", x + w / 2, y + h / 2 + w * 0.2f, w * 0.54f, Paints.Ink, Align.CENTER) }
                    }
                    for ((i, lead) in v.rows.withIndex()) with(art) { note(LEAD_WORDS[lead] ?: "", left - 8.dp.toPx(), i * h + h / 2 + 5.dp.toPx(), 13.dp.toPx(), Paints.Milk, Align.RIGHT) }
                    val y = v.rows.size * h + 17.dp.toPx()
                    with(art) { note("Light touch", left, y, 13.dp.toPx(), Paints.Milk); note("Full movement", size.width, y, 13.dp.toPx(), Paints.Milk, Align.RIGHT) }
                    fun ring(on: Float, lead: Int, mine: Boolean) {
                        val row = v.rows.indexOf(lead); if (row < 0) return
                        val x = left + ((on * 100).let { Math.round(it) } - 15) / 5f * w
                        val at = Offset(x, row * h); val s = Size(w, h)
                        drawRect(Paints.Ink, at, s, style = Stroke(7.dp.toPx())); drawRect(Paints.Milk, at, s, style = Stroke(3.5.dp.toPx(), pathEffect = if (mine) PathEffect.dashPathEffect(floatArrayOf(14f, 11f)) else null))
                        if (!mine) lotus(Offset(x + w, row * h), w * 0.42f)
                    }
                    if (flip.value == 1f) { ring(v.current.on, v.current.leadMs, true); ring(v.pick.settings.on, v.pick.settings.leadMs, false) }
                }
            }
            val better = v.pick.score.cost < v.now.cost && v.pick.score.cleared >= v.now.cleared && v.pick.score.cleared > 0
            Panel(Modifier.width(276.dp).align(Alignment.CenterVertically), band = Paints.lane(v.lane), pad = 11.dp) {
                Sign(if (better) "This one fits" else if (v.pick.score.cleared == 0) "No setting helps" else "Yours is best", size = 26.sp, color = Paints.lane(v.lane), maxWidth = 246.dp)
                Txt("${VEHICLES[v.lane]}, out of ${v.now.cleared + v.now.late + v.now.noJump} hurdles", size = 14.sp)
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) { Spacer(Modifier.weight(1f)); Txt("Yours", Modifier.width(60.dp), bold = true, size = 15.sp, align = androidx.compose.ui.text.style.TextAlign.End); Txt("New", Modifier.width(54.dp), bold = true, size = 15.sp, align = androidx.compose.ui.text.style.TextAlign.End) }
                fun Score.rows() = listOf("Cleared" to cleared, "Late" to late, "No jump" to noJump, "Accidental" to accidental)
                v.now.rows().zip(v.pick.score.rows()).forEach { (a, b) ->
                    Row(Modifier.fillMaxWidth()) { Txt(a.first, Modifier.weight(1f), size = 16.sp); Txt("${a.second}", Modifier.width(60.dp), size = 16.sp, align = androidx.compose.ui.text.style.TextAlign.End); Txt("${b.second}", Modifier.width(54.dp), size = 16.sp, bold = true, align = androidx.compose.ui.text.style.TextAlign.End) }
                }
                Spacer(Modifier.height(6.dp))
                if (better) { PlateButton("Try this setting", Modifier.fillMaxWidth(), size = 21.sp) { game.decide(true) }; TextButton("Keep mine", Modifier.fillMaxWidth()) { game.decide(false) } }
                else PlateButton("Rematch", Modifier.fillMaxWidth(), size = 21.sp) { game.decide(false) }
            }
        }
        SkipCorner(game::skip)
    }
}
