package com.faceoff.extras

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.faceoff.FaceOffApp
import com.faceoff.MainActivity
import com.faceoff.core.Act
import com.faceoff.core.Area
import com.faceoff.core.Setup
import com.faceoff.core.Side
import com.faceoff.core.clearOf
import com.faceoff.game.Khidki.Phase
import com.faceoff.ui.Align
import com.faceoff.ui.Art
import com.faceoff.ui.MaskPainter
import com.faceoff.ui.Paints
import com.faceoff.ui.arrow
import com.faceoff.ui.khidki
import com.faceoff.ui.motionOn
import kotlin.math.abs
import kotlin.math.hypot

/** Something small that floats over other apps, can be dragged, and remembers where it was put, upright and sideways. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
abstract class Floating(private val service: AccessibilityService, private val screen: () -> Pair<Float, Float>, private val key: String, wDp: Float, hDp: Float, private val home: Pair<Float, Float>) : View(service) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val prefs = service.getSharedPreferences("khidki", Context.MODE_PRIVATE)
    protected val dp = service.resources.displayMetrics.density
    private val slop = ViewConfiguration.get(service).scaledTouchSlop
    protected val lp = WindowManager.LayoutParams((wDp * dp).toInt(), (hDp * dp).toInt(), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 30) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    }
    private var downX = 0f; private var downY = 0f; private var atX = 0; private var atY = 0; private var dragging = false
    private val at = IntArray(2)

    /** Where it really is on the screen. */
    val area: Area get() { getLocationOnScreen(at); return Area(at[0].toFloat(), at[1].toFloat(), at[0] + lp.width.toFloat(), at[1] + lp.height.toFloat()) }

    fun attach() { place(); wm.addView(this, lp) }
    fun detach() { runCatching { wm.removeView(this) } }

    /** Steps aside when one of the [spots] is under it. */
    fun keepOff(spots: List<Pair<Float, Float>>) {
        val (w, h) = screen(); val now = area
        clearOf(now, spots, w, h, 12 * dp)?.let { (x, y) -> lp.x += (x - now.left).toInt(); lp.y += (y - now.top).toInt(); update() }
    }

    private fun side() = screen().let { (w, h) -> if (w > h) "wide" else "tall" }
    /** Back to where it was put on a screen this way up. */
    private fun place() {
        val (w, h) = screen(); val s = side()
        lp.x = ((w - lp.width) * prefs.getFloat("$key.$s.x", home.first)).toInt(); lp.y = ((h - lp.height) * prefs.getFloat("$key.$s.y", home.second)).toInt()
    }
    protected fun update() { val (w, h) = screen(); lp.x = lp.x.coerceIn(0, (w - lp.width).toInt().coerceAtLeast(0)); lp.y = lp.y.coerceIn(0, (h - lp.height).toInt().coerceAtLeast(0)); if (isAttachedToWindow) runCatching { wm.updateViewLayout(this, lp) } }

    override fun onConfigurationChanged(c: Configuration?) { super.onConfigurationChanged(c); place(); update() }

    abstract fun tapped(x: Float, y: Float)

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; atX = lp.x; atY = lp.y; dragging = false }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && hypot(e.rawX - downX, e.rawY - downY) > slop) dragging = true
                if (dragging) { lp.x = atX + (e.rawX - downX).toInt(); lp.y = atY + (e.rawY - downY).toInt(); update() }
            }
            MotionEvent.ACTION_UP -> if (dragging) save() else tapped(e.x, e.y)
        }
        return true
    }

    protected fun save() { val (w, h) = screen(); val s = side(); prefs.edit().putFloat("$key.$s.x", lp.x / (w - lp.width).coerceAtLeast(1f)).putFloat("$key.$s.y", lp.y / (h - lp.height).coerceAtLeast(1f)).apply() }

    private val scope = CanvasDrawScope()
    override fun onDraw(c: android.graphics.Canvas) = scope.draw(Density(dp), LayoutDirection.Ltr, Canvas(c), Size(width.toFloat(), height.toFloat())) { paint() }
    abstract fun DrawScope.paint()
}

/** The painted window over somebody else's game. Tap it to shut the shutters, which turns the camera off. */
@SuppressLint("ViewConstructor")
class KhidkiWindow(private val service: AccessibilityService, screen: () -> Pair<Float, Float>) : Floating(service, screen, "window", W, OPEN_H, 0.02f to 0.14f) {
    private val game = (service.application as FaceOffApp).game
    private val art = Art(service); private val masks = MaskPainter()
    private var swing = 0f; private var lastDraw = 0L; private var said = ""

    override fun tapped(x: Float, y: Float) {
        if (y / dp < WINDOW_H) { KhidkiService.instance?.toggle(); return }
        if (x < width / 2f) service.startActivity(Intent(service, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) else KhidkiService.stop(service)
    }

    /** The two buttons are only there while it is shut, so they never cover the game. */
    private fun fit(shut: Boolean) { val want = ((if (shut) SHUT_H else OPEN_H) * dp).toInt(); if (lp.height != want) { lp.height = want; post { update() } } }

    override fun DrawScope.paint() {
        val k = game.khidki; val now = SystemClock.elapsedRealtime(); val phase = k.phase
        val shut = phase == Phase.CLOSED || phase == Phase.TROUBLE
        fit(shut)
        if (keepScreenOn == shut) post { keepScreenOn = !shut }          // nobody is touching the screen, so it would go dark
        val aim = if (shut) 0f else if (phase == Phase.LEARNING) 0.6f else 1f
        val step = (now - lastDraw).coerceIn(0, 50) / 220f; lastDraw = now
        swing = if (!motionOn || abs(aim - swing) <= step) aim else swing + step * (if (aim > swing) 1f else -1f)
        val flash = if (k.lastActAt == 0L) 0f else 1f - (now - k.lastActAt) / FLASH_MS
        val face = k.face; val hand = k.hand; val hands = k.controls.hands
        khidki(Rect(4.dp.toPx(), 2.dp.toPx(), size.width - 4.dp.toPx(), 96.dp.toPx()), swing, k.lastAct, flash) { r ->
            when {
                face != null -> with(masks) { mask(face, r.inflate(r.width * 0.16f), Paints.Rani, flash.coerceIn(0f, 1f)) }
                hands && hand != null && !shut -> handSketch(hand, r.inflate(r.width * 0.06f), flash.coerceIn(0f, 1f))
                else -> with(masks) { emptyMask(r, Paints.Milk) }
            }
        }
        val err = if (shut) null else game.tracker.error
        val base = if (err != null) err else when (phase) {
            Phase.LEARNING -> if (hands) "Show your hand" else "Sit still ${(k.board.restLeftMs + 999) / 1000}"
            Phase.NO_FACE -> if (hands) "Show your hand" else "Come closer"
            Phase.TROUBLE -> k.troubleWhy
            Phase.CLOSED -> "Tap to play"
            Phase.WATCHING -> ""
        }
        val words = when {
            shut || err != null -> base
            k.controls.sticks -> k.handWords(now)
            hands -> k.lastHand?.takeIf { now - k.lastHandAt < 1100 }?.say?.plus("!") ?: base
            else -> base
        }
        if (words.isNotEmpty()) plate(words)
        if (shut) { button(0, "Setup", Paints.Cobalt); button(1, "Stop", Paints.Vermilion) }
        val now2 = "FaceOff window, " + when (phase) {
            Phase.WATCHING -> if (hands) "watching your hand" else "watching"
            Phase.LEARNING -> if (hands) "waiting for your hand" else "learning how you sit"
            Phase.NO_FACE -> if (hands) "no hand in view" else "no face in view"
            Phase.TROUBLE -> k.troubleWhy
            Phase.CLOSED -> "closed"
        }
        if (now2 != said) { said = now2; post { contentDescription = now2 } }
        if (swing != aim || flash > 0f) postInvalidateOnAnimation()
    }

    /** A small copy of the hand the camera sees, with the joints joined up. */
    private fun DrawScope.handSketch(hand: com.faceoff.core.Hand, r: Rect, flash: Float) {
        val pts = hand.points
        if (pts == null || pts.size < 42) {
            drawCircle(Paints.Marigold, r.width * 0.2f, r.center); drawCircle(Paints.Ink, r.width * 0.2f, r.center, style = Stroke(2.dp.toPx())); return
        }
        fun at(i: Int) = Offset(r.left + pts[i * 2].coerceIn(0f, 1f) * r.width, r.top + pts[i * 2 + 1].coerceIn(0f, 1f) * r.height)
        val links = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 0 to 5, 5 to 6, 6 to 7, 7 to 8, 5 to 9, 9 to 10, 10 to 11, 11 to 12, 9 to 13, 13 to 14, 14 to 15, 15 to 16, 13 to 17, 17 to 18, 18 to 19, 19 to 20, 0 to 17)
        for ((a, b) in links) drawLine(if (flash > 0f) Paints.Vermilion else Paints.Rani, at(a), at(b), 2.2.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
        for (i in 0..20) drawCircle(if (i == 4 || i == 8) Paints.Marigold else Paints.Milk, if (i == 4 || i == 8) 3.2.dp.toPx() else 2.1.dp.toPx(), at(i))
        if (hand.pinch < com.faceoff.core.HandMoves.PINCH_OFF) drawCircle(Paints.Marigold.copy(alpha = 0.5f), 6.dp.toPx(), (at(4) + at(8)) / 2f, style = Stroke(2.dp.toPx()))
    }

    private fun DrawScope.plate(words: String) {
        val px = 13.dp.toPx().let { it * ((size.width - 10.dp.toPx()) / art.width(words, it, art.body)).coerceAtMost(1f) }
        val y = 97.dp.toPx(); val w = art.width(words, px, art.body) + 10.dp.toPx(); val x = (size.width - w) / 2
        drawRect(Paints.Milk, Offset(x, y), Size(w, 19.dp.toPx())); drawRect(Paints.Ink, Offset(x, y), Size(w, 19.dp.toPx()), style = Stroke(1.5.dp.toPx()))
        with(art) { note(words, size.width / 2, y + 14.dp.toPx(), px, Paints.Ink, Align.CENTER) }
    }

    private fun DrawScope.button(i: Int, words: String, color: androidx.compose.ui.graphics.Color) {
        val w = size.width / 2 - 3.dp.toPx(); val x = if (i == 0) 1.5.dp.toPx() else size.width - w - 1.5.dp.toPx(); val y = (WINDOW_H + 2).dp.toPx(); val h = 46.dp.toPx(); val r = CornerRadius(6.dp.toPx())
        drawRoundRect(color, Offset(x, y), Size(w, h), r); drawRoundRect(Paints.Ink, Offset(x, y), Size(w, h), r, style = Stroke(2.5.dp.toPx()))
        with(art) { note(words, x + w / 2, y + h / 2 + 5.dp.toPx(), 15.dp.toPx(), Paints.Milk, Align.CENTER) }
    }

    private companion object { const val W = 112f; const val WINDOW_H = 118f; const val OPEN_H = 118f; const val SHUT_H = 168f; const val FLASH_MS = 260f }
}

/** Something that stands on a control of the other game. It can be dragged while the window is shut, and lets touches through while it is open. */
@SuppressLint("ViewConstructor")
abstract class Marker(service: AccessibilityService, screen: () -> Pair<Float, Float>, key: String, sizeDp: Float, home: Pair<Float, Float>) : Floating(service, screen, key, sizeDp, sizeDp, home) {
    protected var loose = false; private set
    val spot: Pair<Float, Float> get() = area.let { (it.left + it.right) / 2 to (it.top + it.bottom) / 2 }
    override fun tapped(x: Float, y: Float) = Unit

    fun touchable(on: Boolean) {
        loose = on
        lp.flags = if (on) lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv() else lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        update(); invalidate()
    }
}

/** Shows where taps land. */
@SuppressLint("ViewConstructor")
class TapMarker(service: AccessibilityService, screen: () -> Pair<Float, Float>) : Marker(service, screen, "marker", 56f, 0.5f to 0.6f) {
    init { contentDescription = "Tap marker. Close the window to drag it." }

    override fun DrawScope.paint() {
        val r = size.minDimension / 2
        drawCircle(Paints.Rani.copy(alpha = if (loose) 0.75f else 0.18f), r * 0.82f); drawCircle(Paints.Ink.copy(alpha = if (loose) 1f else 0.45f), r * 0.86f, style = Stroke(r * 0.1f))
        drawCircle(Paints.Milk.copy(alpha = if (loose) 1f else 0.6f), r * 0.16f)
    }
}

/** Stands on one joystick of the other game. Its edge is as far as the stick goes. Tap it to change the size. */
@SuppressLint("ViewConstructor")
class StickRing(private val service: AccessibilityService, screen: () -> Pair<Float, Float>, val side: Side) :
    Marker(service, screen, "stick.$side", sizeOf(service, side), if (side == Side.LEFT) 0.05f to 0.92f else 0.95f to 0.92f) {
    private val game = (service.application as FaceOffApp).game
    private val art = Art(service)
    val radius: Float get() = lp.width / 2f
    init { contentDescription = (if (side == Side.LEFT) "Left" else "Right") + " stick ring. Close the window to drag it. Tap to change its size." }

    override fun tapped(x: Float, y: Float) {
        val next = SIZES[(SIZES.indexOf(sizeOf(service, side)) + 1) % SIZES.size]
        service.getSharedPreferences("khidki", Context.MODE_PRIVATE).edit().putFloat("stick.$side.size", next).apply()
        val grow = (next * dp).toInt() - lp.width
        lp.width += grow; lp.height += grow; lp.x -= grow / 2; lp.y -= grow / 2
        update(); save(); invalidate()
    }

    override fun DrawScope.paint() {
        val r = size.minDimension / 2; val color = if (side == Side.LEFT) Paints.Marigold else Paints.Rani
        if (loose) {
            drawCircle(color.copy(alpha = 0.5f), r * 0.96f); drawCircle(Paints.Ink, r * 0.96f, style = Stroke(r * 0.07f)); drawCircle(Paints.Milk, r * 0.96f, style = Stroke(r * 0.03f))
            with(art) {
                note(if (side == Side.LEFT) "Left fist" else "Right fist", center.x, center.y + 2.dp.toPx(), 19.dp.toPx(), Paints.Milk, Align.CENTER, Paints.Ink)
                note("Tap to resize", center.x, center.y + 20.dp.toPx(), 14.dp.toPx(), Paints.Milk, Align.CENTER, Paints.Ink)
            }
            return
        }
        val hold = game.khidki.hold(side)
        drawCircle(Paints.Milk.copy(alpha = if (hold == null) 0.35f else 0.7f), r * 0.96f, style = Stroke(r * 0.03f))
        if (hold != null) { val at = center + Offset(hold.first, hold.second) * (r * 0.84f); drawCircle(color.copy(alpha = 0.7f), r * 0.12f, at); drawCircle(Paints.Milk.copy(alpha = 0.8f), r * 0.12f, at, style = Stroke(r * 0.03f)) }
    }

    private companion object {
        val SIZES = Setup.STICK_SIZES.map { it.toFloat() }
        fun sizeOf(c: Context, side: Side) = c.getSharedPreferences("khidki", Context.MODE_PRIVATE).getFloat("stick.$side.size", 140f).let { if (it in SIZES) it else 140f }
    }
}

/** Stands on one button of the other game. The dots say which one it is. */
@SuppressLint("ViewConstructor")
class ButtonMarker(service: AccessibilityService, screen: () -> Pair<Float, Float>, val act: Act) :
    Marker(service, screen, "button.$act", 52f, when (act) { Act.ONE -> 0.9f to 0.3f; Act.TWO -> 0.78f to 0.3f; else -> 0.66f to 0.3f }) {
    init { contentDescription = "${act.label} marker. Close the window to drag it." }
    override fun DrawScope.paint() {
        val a = if (loose) 1f else 0.4f; if (alpha != a) alpha = a
        arrow(act, center, size.minDimension * 0.46f, Paints.Cobalt, 1.dp.toPx())
    }
}
