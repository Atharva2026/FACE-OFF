package com.faceoff.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import com.faceoff.core.Course
import com.faceoff.core.contactOf
import com.faceoff.game.LaneView
import com.faceoff.game.RaceView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * Draws a race at any moment in time. It knows nothing about frames or players, so the live race, the
 * rewind and the highlight reel all draw the same picture from the same numbers.
 */
class RacePainter(private val art: Art) {

    /** Height of a hop, 0..1. Quick up, a long hang, quick down. */
    private fun hop(jumps: List<Long>, t: Long): Float = jumps.maxOfOrNull { j ->
        val p = (t - j).toFloat() / Course.AIR_MS
        if (p <= 0f || p >= 1f) 0f else 1f - abs(2 * p - 1).pow(4)
    } ?: 0f

    private fun tilt(jumps: List<Long>, t: Long): Float {
        val j = jumps.lastOrNull { t - it in 1 until Course.AIR_MS } ?: return 0f
        val p = (t - j).toFloat() / Course.AIR_MS
        return -16f * cos(p * PI.toFloat())
    }

    private fun landing(jumps: List<Long>, t: Long): Float {
        val j = jumps.lastOrNull { t >= it + Course.AIR_MS } ?: return 0f
        val p = (t - j - Course.AIR_MS) / 180f
        return if (p in 0f..1f) sin(p * PI.toFloat()) else 0f
    }

    /** ms since the last crash became visible, or -1. */
    private fun crashAge(view: RaceView, lane: LaneView, t: Long): Pair<Int, Long> {
        for (i in view.base.indices.reversed()) {
            val at = contactOf(view.base[i]) + CRASH_DELAY
            if (t >= at && lane.outcomes.getOrNull(i) == false) return i to t - at
        }
        return -1 to -1
    }

    /**
     * @param ghost drawn see-through over lane 0, hopping when the tuned setting would have.
     * @param sky share of the height given to the sky.
     */
    fun DrawScope.race(view: RaceView, t: Long, sky: Float = 0.3f, ghost: LaneView? = null, vehicles: List<Int> = listOf(0, 1), bottom: Float = 0f, empty: Boolean = false) {
        val skyH = size.height * sky
        scenery(t, skyH)
        val band = (size.height - skyH - bottom) / view.lanes.size
        for ((i, lane) in view.lanes.withIndex()) lane(view, lane, t, skyH + band * i, band, vehicles[i], if (i == 0) ghost else null, empty)
    }

    private fun DrawScope.scenery(t: Long, h: Float) {
        val skyArea = Size(size.width, h + 4)
        drawRect(Paints.Marigold, Offset.Zero, skyArea)
        drawContext.canvas.save()
        drawContext.canvas.clipRect(0f, 0f, size.width, h + 2)
        val sun = Offset(size.width * 0.72f, h * 0.95f)
        translate(sun.x, sun.y) {
            scaleBy(size.width / 100f) { for (i in 0 until 20) rotate(i * 18f + t * 0.0016f, Offset.Zero) { drawPath(RAY, RAY_COLOR) } }
        }
        drawCircle(Paints.Ink, h * 0.47f, sun); drawCircle(Paints.Vermilion, h * 0.44f, sun); drawCircle(Color(0xFFFF6A2B), h * 0.33f, sun)
        tiled(HILLS, 400f, h, h * 0.0075f, t * 0.008f, Paints.Cobalt)
        tiled(TOWN, 420f, h, h * 0.0085f, t * 0.028f, Paints.Night)
        drawContext.canvas.restore()
    }

    /** Repeats a strip of scenery drawn in units with its ground at y = 0. */
    private fun DrawScope.tiled(p: Path, width: Float, ground: Float, k: Float, shift: Float, color: Color) {
        val w = width * k
        var x = -(shift * k).mod(w)                     // before the start, time is negative
        while (x < size.width) {
            translate(x, ground) { scaleBy(k) { drawPath(p, color); drawPath(p, Paints.Ink, style = Stroke(1.6f)) } }
            x += w
        }
    }

    private fun DrawScope.lane(view: RaceView, lane: LaneView, t: Long, top: Float, band: Float, vehicle: Int, ghost: LaneView?, empty: Boolean) {
        val color = Paints.lane(vehicle)
        val ground = top + band * 0.8f
        val k = minOf(band * 0.60f / 72f, size.width * 0.30f / 100f)
        val nose = size.width * 0.16f + 50 * k
        val speed = (size.width - nose) / (Course.VISIBLE_MS + Course.CONTACT_MS)        // px per ms
        fun xOf(at: Long) = nose + (at - t) * speed

        // Road
        drawRect(Paints.laneDark(vehicle), Offset(0f, top), Size(size.width, band))
        drawRect(Color(0x22FFFFFF), Offset(0f, top), Size(size.width, band * 0.2f))
        val kerb = band * 0.07f
        stripes(Offset(0f, top + band - kerb), Size(size.width, kerb), Paints.Milk, Paints.Ink, kerb * 1.6f, -t * speed)
        val dash = band * 0.55f
        var x = -((t * speed) % (dash * 2)) - dash * 2
        while (x < size.width) { drawRect(Paints.Marigold, Offset(x, top + band * 0.5f), Size(dash, band * 0.022f)); x += dash * 2 }

        // The jump zone: leave the ground while your front wheel is on the paint.
        for (h in lane.hurdles) {
            val a = xOf(h.appears); val b = xOf(h.deadline)
            if (b < -20 || a > size.width) continue
            val inside = t in h.appears..h.deadline
            val y = ground - band * 0.02f
            stripes(Offset(a, y), Size(b - a, band * 0.11f), if (inside) Paints.Milk else color, if (inside) Paints.Marigold else Paints.Marigold.copy(alpha = 0.55f), band * 0.09f)
            drawRect(Paints.Ink, Offset(a, y), Size(b - a, band * 0.11f), style = Stroke(band * 0.018f))
        }

        if (empty) return
        val (crashIndex, age) = crashAge(view, lane, t)
        // Hurdles behind the vehicle
        for (i in view.base.indices) {
            val hx = xOf(contactOf(view.base[i])) + 8 * k
            if (hx < -60 * k || hx > size.width + 30 * k) continue
            val smashed = lane.outcomes.getOrNull(i) == false && t >= contactOf(view.base[i]) + CRASH_DELAY
            translate(hx, ground) { scaleBy(k) { hurdle(if (smashed) t - contactOf(view.base[i]) - CRASH_DELAY else -1) } }
        }

        val hopH = band * 0.62f
        val y = hop(lane.jumps, t)
        val wreck = if (age in 0..CRASH_MS) age.toFloat() / CRASH_MS else -1f
        val shove = if (wreck >= 0) -sin(wreck * PI.toFloat()) * 26 * k else 0f
        // Shadow on the road
        drawOval(Color(0x66170833), Offset(nose - 92 * k + shove, ground - 3 * k), Size(84 * k * (1 - y * 0.35f), 8 * k * (1 - y * 0.4f)))
        if (ghost != null) {
            val g = hop(ghost.jumps, t)
            layer(Rect(nose - 120 * k, ground - hopH - 100 * k, nose + 40 * k, ground + 10 * k), 0.55f) {
                translate(nose - 50 * k, ground - g * hopH) { rotate(tilt(ghost.jumps, t), Offset.Zero) { scaleBy(k) { vehicle(vehicle, t, 1f, 0f, true) } } }
            }
        }
        translate(nose - 50 * k + shove, ground - y * hopH - (if (wreck >= 0) abs(sin(wreck * PI.toFloat() * 2)) * 10 * k else 0f)) {
            val spin = tilt(lane.jumps, t) + if (wreck >= 0) 24f * sin(wreck * PI.toFloat() * 3) * (1 - wreck) else 0f
            rotate(spin, Offset(0f, -20 * k)) {
                drawContext.canvas.save()
                val squash = landing(lane.jumps, t) * 0.14f
                drawContext.canvas.scale(k * (1 + squash), k * (1 - squash))
                vehicle(vehicle, t, lane.level, if (wreck >= 0) 1f else 0f, false)
                drawContext.canvas.restore()
            }
        }

        // Petals for a clear, a bang for a crash
        for (i in view.base.indices) {
            val since = t - contactOf(view.base[i]) - CRASH_DELAY
            if (lane.outcomes.getOrNull(i) == true && since in 0..900) petals(Offset(nose - 30 * k, ground - 55 * k), since / 900f, k, i)
        }
        if (crashIndex >= 0 && age in 0..1100) bang(Offset(nose + 34 * k, ground - 52 * k), age / 1100f, k, BANGS[crashIndex % BANGS.size])
    }

    private fun DrawScope.layer(bounds: Rect, alpha: Float, block: DrawScope.() -> Unit) {
        layerPaint.alpha = alpha
        drawContext.canvas.saveLayer(bounds, layerPaint)
        block()
        drawContext.canvas.restore()
    }
    private val layerPaint = Paint()

    private fun DrawScope.hurdle(smashedFor: Long) {
        if (smashedFor < 0) {
            drawLine(Paints.Ink, Offset(-7f, 1f), Offset(-7f, -30f), 6.5f, StrokeCap.Round); drawLine(Paints.Milk, Offset(-7f, 0f), Offset(-7f, -30f), 3f, StrokeCap.Round)
            drawLine(Paints.Ink, Offset(7f, 5f), Offset(7f, -26f), 6.5f, StrokeCap.Round); drawLine(Paints.Milk, Offset(7f, 4f), Offset(7f, -26f), 3f, StrokeCap.Round)
            plank(); translate(0f, 13f) { plank() }
        } else {
            val p = (smashedFor / 900f).coerceAtMost(1f)
            for (s in listOf(-1, 1)) translate(s * 46f * p, -70f * p * (1 - p) * 2.4f) { rotate(s * 400f * p, Offset(0f, -26f)) { scaleBy(0.75f) { plank() } } }
        }
    }

    private fun DrawScope.plank() {
        drawPath(PLANK, Paints.Milk); drawPath(PLANK_STRIPES, Paints.Vermilion)
        drawPath(PLANK, Paints.Ink, style = Stroke(2.6f, join = StrokeJoin.Round))
    }

    private fun DrawScope.petals(at: Offset, p: Float, k: Float, seed: Int) {
        for (i in 0 until 14) {
            val a = (i * 137.5f + seed * 40f) * PI.toFloat() / 180
            val r = (30 + (i * 37 % 40)) * k * (1 - (1 - p) * (1 - p))
            val at2 = Offset(at.x + cos(a) * r - p * 60 * k, at.y + sin(a) * r * 0.8f + 46 * k * p * p)
            drawCircle(if (i % 3 == 0) Paints.Vermilion else Paints.Marigold, (4.2f - 3f * p) * k, at2, alpha = (1 - p * p).coerceIn(0f, 1f))
        }
    }

    private fun DrawScope.bang(at: Offset, p: Float, k: Float, word: String) {
        val pop = (1 - exp(-p * 14)) * (1 + 0.25f * exp(-p * 9) * sin(p * 30))
        val fade = ((1 - p) * 5).coerceIn(0f, 1f)
        layer(Rect(at.x - 70 * k, at.y - 60 * k, at.x + 90 * k, at.y + 50 * k), fade) {
            translate(at.x, at.y) {
                scaleBy(k * pop.coerceAtLeast(0.01f)) {
                    drawPath(STAR, Paints.Marigold); drawPath(STAR, Paints.Ink, style = Stroke(3f, join = StrokeJoin.Round))
                    with(art) { sign(word, 0f, 5f, 17f, Paints.Vermilion, align = Align.CENTER, depth = 1.5f) }
                }
            }
        }
    }

    /**
     * The racers, 100 units long, standing on y = 0, facing right.
     * @param brow the player's live signal: the vehicle raises its brow when they do.
     */
    fun DrawScope.vehicle(which: Int, t: Long, brow: Float, hurt: Float, ghost: Boolean) {
        val bounce = if (ghost) 0f else sin(t * 0.021f) * 0.7f
        if (which == 0) rickshaw(t, brow, hurt, bounce) else scooter(t, brow, hurt, bounce)
    }

    private val outline = Stroke(2.8f, join = StrokeJoin.Round, cap = StrokeCap.Round)

    private fun DrawScope.wheel(c: Offset, r: Float, t: Long) {
        drawCircle(Paints.Ink, r + 1.2f, c); drawCircle(Paints.Milk, r * 0.58f, c)
        rotate(t * 0.55f % 360, c) { for (i in 0 until 3) rotate(i * 60f, c) { drawLine(Paints.Vermilion, Offset(c.x - r * 0.52f, c.y), Offset(c.x + r * 0.52f, c.y), 1.7f) } }
        drawCircle(Paints.Marigold, r * 0.22f, c)
    }

    /** One eye with a brow. It is the whole character. */
    private fun DrawScope.eye(c: Offset, r: Float, brow: Float, hurt: Float) {
        val open = 1f + 0.18f * brow.coerceIn(0f, 1.2f)
        drawOval(Paints.Milk, Offset(c.x - r, c.y - r * open), Size(r * 2, r * 2 * open))
        drawOval(Paints.Ink, Offset(c.x - r, c.y - r * open), Size(r * 2, r * 2 * open), style = Stroke(2f))
        if (hurt > 0) {
            val d = r * 0.5f
            drawLine(Paints.Ink, Offset(c.x - d, c.y - d), Offset(c.x + d, c.y + d), 2.4f, StrokeCap.Round); drawLine(Paints.Ink, Offset(c.x + d, c.y - d), Offset(c.x - d, c.y + d), 2.4f, StrokeCap.Round)
        } else {
            drawCircle(Paints.Ink, r * 0.5f, Offset(c.x + r * 0.28f, c.y)); drawCircle(Paints.Milk, r * 0.17f, Offset(c.x + r * 0.42f, c.y - r * 0.2f))
        }
        val lift = 2f + 7f * brow.coerceIn(0f, 1.2f)
        val p = BROW; p.rewind()
        p.moveTo(c.x - r * 1.05f, c.y - r * open - lift + 2.5f); p.quadraticTo(c.x + r * 0.1f, c.y - r * open - lift - 4.5f, c.x + r * 1.15f, c.y - r * open - lift + 1f)
        drawPath(p, Paints.Ink, style = Stroke(3.6f, cap = StrokeCap.Round))
    }
    private val BROW = Path()

    private fun DrawScope.rickshaw(t: Long, brow: Float, hurt: Float, bounce: Float) {
        translate(0f, bounce) {
            drawPath(R_ROOF, Paints.Marigold); drawPath(R_DOOR, Paints.Ink); drawPath(R_SCREEN, Paints.Peacock)
            drawPath(R_ROOF, Paints.Ink, style = outline); drawPath(R_SCREEN, Paints.Ink, style = outline)
            eye(Offset(11f, -48f), 7.5f, brow, hurt)
            drawPath(R_BODY, Paints.Rani); drawPath(R_SKIRT, Paints.Cobalt); drawPath(R_BODY, Paints.Ink, style = outline)
            for (i in 0 until 10) { val c = Offset(-41f + i * 7f, -36.5f); drawCircle(if (i % 2 == 0) Paints.Milk else Paints.Vermilion, 3.4f, c); drawCircle(Paints.Ink, 3.4f, c, style = Stroke(1.3f)) }
            lotus(Offset(-20f, -23f), 8.5f, Paints.Milk, Paints.Marigold)
            drawCircle(Paints.Marigold, 3.2f, Offset(2f, -25f)); drawCircle(Paints.Parrot, 3.2f, Offset(11f, -25f))
            drawCircle(Paints.Milk, 4.4f, Offset(39.5f, -24f)); drawCircle(Paints.Ink, 4.4f, Offset(39.5f, -24f), style = Stroke(2f))
            tassel(Offset(-45f, -58f), t, Paints.Vermilion); tassel(Offset(-45f, -48f), t + 300, Paints.Parrot)
        }
        wheel(Offset(-27f, -9f), 9f, t); wheel(Offset(30f, -8f), 8f, t)
        drawPath(R_GUARD, Paints.Ink, style = Stroke(3.4f, cap = StrokeCap.Round))
    }

    private fun DrawScope.scooter(t: Long, brow: Float, hurt: Float, bounce: Float) {
        wheel(Offset(-27f, -10f), 10f, t); wheel(Offset(31f, -10f), 10f, t)
        translate(0f, bounce) {
            drawRoundRect(Paints.Vermilion, Offset(-49f, -65f), Size(20f, 19f), CornerRadius(3f)); drawRoundRect(Paints.Ink, Offset(-49f, -65f), Size(20f, 19f), CornerRadius(3f), style = outline)
            lotus(Offset(-39f, -55.5f), 6.5f, Paints.Marigold, Paints.Milk, petals = 6)
            drawPath(S_BODY, Paints.Peacock); drawPath(S_PANEL, Paints.Marigold); drawPath(S_PANEL, Paints.Ink, style = Stroke(1.8f)); drawPath(S_BODY, Paints.Ink, style = outline)
            drawRoundRect(Paints.Rani, Offset(-31f, -49f), Size(33f, 8f), CornerRadius(4f)); drawRoundRect(Paints.Ink, Offset(-31f, -49f), Size(33f, 8f), CornerRadius(4f), style = outline)
            lotus(Offset(-26f, -28f), 8f, Paints.Rani, Paints.Milk)
            drawLine(Paints.Ink, Offset(27f, -52f), Offset(20f, -66f), 4f, StrokeCap.Round); drawLine(Paints.Ink, Offset(20f, -66f), Offset(11f, -64f), 5f, StrokeCap.Round)
            drawLine(Paints.Ink, Offset(20f, -66f), Offset(17f, -77f), 1.8f); drawCircle(Paints.Marigold, 4f, Offset(17f, -79f)); drawCircle(Paints.Ink, 4f, Offset(17f, -79f), style = Stroke(1.8f))
            eye(Offset(31f, -60f), 8.5f, brow, hurt)
            for (i in 0 until 5) { val p = i / 4f; val c = Offset(21f + 15f * p, -46f + 9f * sin(p * PI.toFloat())); drawCircle(Paints.Marigold, 2.7f, c); drawCircle(Paints.Ink, 2.7f, c, style = Stroke(1f)) }
            tassel(Offset(-48f, -45f), t, Paints.Rani)
        }
    }

    private fun DrawScope.tassel(at: Offset, t: Long, color: Color) {
        val a = 24f + 12f * sin(t * 0.012f)
        rotate(a, at) { drawLine(Paints.Ink, at, Offset(at.x, at.y + 9f), 4.4f, StrokeCap.Round); drawLine(color, at, Offset(at.x, at.y + 9f), 2.2f, StrokeCap.Round) }
    }

    /** A petrol tanker, for the last hurdle. 150 units long, facing left. */
    fun DrawScope.truck(t: Long) {
        drawPath(T_LOAD, Paints.Vermilion); drawPath(T_LOAD, Paints.Ink, style = outline)
        truckBand(-76f, 9f, Paints.Cobalt, Paints.Marigold, from = -32f, to = 72f); truckBand(-31f, 9f, Paints.Cobalt, Paints.Marigold, flip = true, from = -32f, to = 72f)
        with(art) { sign("HORN OK", 20f, -50f, 15f, Paints.Marigold, depth = 1.4f); sign("PLEASE", 20f, -36f, 12f, Paints.Milk, depth = 1.2f) }
        drawPath(T_CAB, Paints.Marigold); drawPath(T_GLASS, Paints.Peacock); drawPath(T_GLASS, Paints.Ink, style = outline); drawPath(T_CAB, Paints.Ink, style = outline)
        lotus(Offset(-50f, -27f), 9f)
        for (x in listOf(-52f, 20f, 50f)) wheel(Offset(x, -11f), 11f, -t)
    }

    companion object {
        const val CRASH_DELAY = 50L
        private const val CRASH_MS = 800L
        private val RAY_COLOR = Color(0xFFFF9500)
        private val BANGS = listOf("Dhadaam!", "Arre!", "Dhishum!", "Oho!", "Dhoom!")

        private val RAY = path { moveTo(0f, 0f); lineTo(120f, -9.5f); lineTo(120f, 9.5f); close() }
        private val HILLS = path {
            moveTo(0f, 2f); lineTo(0f, -22f); quadraticTo(40f, -62f, 90f, -30f); quadraticTo(140f, -78f, 200f, -34f); quadraticTo(250f, -58f, 300f, -26f); quadraticTo(350f, -50f, 400f, -22f); lineTo(400f, 2f); close()
        }
        private val TOWN = path {
            moveTo(0f, 2f); lineTo(0f, -6f); lineTo(18f, -6f)
            lineTo(18f, -22f); lineTo(24f, -22f); quadraticTo(22f, -34f, 36f, -42f); lineTo(37f, -50f); lineTo(38f, -42f); quadraticTo(52f, -34f, 50f, -22f); lineTo(56f, -22f); lineTo(56f, -6f)     // dome
            lineTo(90f, -6f); lineTo(92f, -30f); quadraticTo(80f, -38f, 74f, -30f); quadraticTo(80f, -44f, 93f, -37f); quadraticTo(92f, -50f, 80f, -50f); quadraticTo(95f, -56f, 98f, -38f)          // palm
            quadraticTo(108f, -50f, 117f, -38f); quadraticTo(106f, -41f, 98f, -33f); lineTo(97f, -6f)
            lineTo(140f, -6f); lineTo(140f, -24f); lineTo(134f, -24f); lineTo(140f, -31f); lineTo(196f, -31f); lineTo(202f, -24f); lineTo(196f, -24f); lineTo(196f, -6f)                            // dhaba
            lineTo(236f, -6f); lineTo(238f, -44f); lineTo(232f, -44f); lineTo(232f, -54f); lineTo(252f, -54f); lineTo(252f, -44f); lineTo(246f, -44f); lineTo(248f, -6f)                            // water tank
            lineTo(286f, -6f); lineTo(288f, -24f); quadraticTo(276f, -32f, 270f, -24f); quadraticTo(277f, -38f, 289f, -30f); quadraticTo(298f, -42f, 306f, -30f); quadraticTo(298f, -33f, 293f, -26f); lineTo(293f, -6f)
            lineTo(330f, -6f); lineTo(330f, -18f); lineTo(346f, -18f); lineTo(346f, -28f); lineTo(372f, -28f); lineTo(372f, -14f); lineTo(392f, -14f); lineTo(392f, -6f); lineTo(420f, -6f); lineTo(420f, 2f); close()
        }
        private val PLANK = path { moveTo(-13f, -31f); lineTo(13f, -25f); lineTo(13f, -15f); lineTo(-13f, -21f); close() }
        private val PLANK_STRIPES = path {
            for (i in 0 until 3) { val x = -12f + i * 9f; val d = (x + 13f) * 6f / 26f; moveTo(x, -21f + d); lineTo(x + 4f, -30.5f + d); lineTo(x + 8f, -29.5f + d); lineTo(x + 4f, -20f + d); close() }
        }
        private val STAR = path {
            for (i in 0 until 24) { val a = i * PI.toFloat() / 12; val r = if (i % 2 == 0) 1f else 0.72f; val x = cos(a) * 62f * r; val y = sin(a) * 34f * r; if (i == 0) moveTo(x, y) else lineTo(x, y) }
            close()
        }

        private val R_ROOF = path { moveTo(-46f, -36f); lineTo(-45f, -60f); quadraticTo(-44f, -72f, -32f, -72f); lineTo(4f, -72f); quadraticTo(17f, -72f, 21f, -61f); lineTo(30f, -36f); close() }
        private val R_DOOR = path { moveTo(-37f, -36f); lineTo(-37f, -56f); quadraticTo(-37f, -61f, -32f, -61f); lineTo(-14f, -61f); quadraticTo(-9f, -61f, -9f, -56f); lineTo(-9f, -36f); close() }
        private val R_SCREEN = path { moveTo(-3f, -36f); lineTo(-3f, -62f); lineTo(12f, -62f); lineTo(23f, -36f); close() }
        private val R_BODY = path { moveTo(-46f, -37f); lineTo(24f, -37f); quadraticTo(42f, -34f, 45f, -18f); quadraticTo(45f, -11f, 38f, -11f); lineTo(-42f, -11f); quadraticTo(-47f, -11f, -47f, -18f); close() }
        private val R_SKIRT = path { moveTo(-47f, -16f); lineTo(45f, -16f); quadraticTo(44f, -11f, 38f, -11f); lineTo(-42f, -11f); quadraticTo(-47f, -11f, -47f, -16f); close() }
        private val R_GUARD = path { moveTo(18f, -11f); quadraticTo(30f, -23f, 42f, -11f) }

        private val S_BODY = path {
            moveTo(-47f, -18f); quadraticTo(-47f, -42f, -24f, -42f); lineTo(0f, -42f); quadraticTo(3f, -30f, 2f, -19f); lineTo(15f, -19f); lineTo(22f, -50f); quadraticTo(26f, -58f, 33f, -51f)
            lineTo(41f, -24f); quadraticTo(42f, -18f, 36f, -18f); lineTo(28f, -18f); lineTo(22f, -12f); lineTo(-10f, -12f); lineTo(-14f, -18f); close()
        }
        private val S_PANEL = path { moveTo(-41f, -20f); quadraticTo(-41f, -36f, -26f, -37f); lineTo(-6f, -37f); quadraticTo(-5f, -28f, -8f, -20f); close() }

        private val T_LOAD = path { moveTo(-34f, -18f); lineTo(-34f, -80f); lineTo(74f, -80f); lineTo(74f, -18f); close() }
        private val T_CAB = path { moveTo(-34f, -14f); lineTo(-34f, -70f); lineTo(-52f, -70f); quadraticTo(-60f, -70f, -63f, -60f); lineTo(-68f, -40f); quadraticTo(-72f, -38f, -72f, -32f); lineTo(-72f, -14f); close() }
        private val T_GLASS = path { moveTo(-41f, -42f); lineTo(-41f, -62f); lineTo(-51f, -62f); quadraticTo(-55f, -62f, -57f, -56f); lineTo(-61f, -42f); close() }
    }
}
