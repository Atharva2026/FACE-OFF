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
import com.faceoff.core.Area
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
            MotionEvent.ACTION_UP -> if (dragging) { val (w, h) = screen(); val s = side(); prefs.edit().putFloat("$key.$s.x", lp.x / (w - lp.width).coerceAtLeast(1f)).putFloat("$key.$s.y", lp.y / (h - lp.height).coerceAtLeast(1f)).apply() } else { tapped(e.x, e.y) }
        }
        return true
    }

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
        val face = k.face
        khidki(Rect(4.dp.toPx(), 2.dp.toPx(), size.width - 4.dp.toPx(), 96.dp.toPx()), swing, k.lastAct, flash) { r -> if (face != null) with(masks) { mask(face, r.inflate(r.width * 0.16f), Paints.Rani, flash.coerceIn(0f, 1f)) } else with(masks) { emptyMask(r, Paints.Milk) } }
        val words = when (phase) { Phase.LEARNING -> "Sit normally ${(k.board.restLeftMs + 999) / 1000}"; Phase.NO_FACE -> "Come closer"; Phase.TROUBLE -> "Camera is busy"; Phase.CLOSED -> "Camera off"; Phase.WATCHING -> "" }
        if (words.isNotEmpty()) plate(words)
        if (shut) { button(0, "Setup", Paints.Cobalt); button(1, "Stop", Paints.Vermilion) }
        val now2 = "FaceOff window, " + when (phase) { Phase.WATCHING -> "watching"; Phase.LEARNING -> "learning how you sit"; Phase.NO_FACE -> "no face in view"; Phase.TROUBLE -> "camera is busy"; Phase.CLOSED -> "closed" }
        if (now2 != said) { said = now2; post { contentDescription = now2 } }
        if (swing != aim || flash > 0f) postInvalidateOnAnimation()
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

/** Shows where taps land. */
@SuppressLint("ViewConstructor")
class TapMarker(service: AccessibilityService, screen: () -> Pair<Float, Float>) : Floating(service, screen, "marker", 56f, 56f, 0.5f to 0.6f) {
    init { contentDescription = "Tap marker. Close the window to drag it." }
    private var loose = false
    val spot: Pair<Float, Float> get() = area.let { (it.left + it.right) / 2 to (it.top + it.bottom) / 2 }
    override fun tapped(x: Float, y: Float) = Unit

    fun touchable(on: Boolean) {
        loose = on
        lp.flags = if (on) lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv() else lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        update(); invalidate()
    }

    override fun DrawScope.paint() {
        val r = size.minDimension / 2
        drawCircle(Paints.Rani.copy(alpha = if (loose) 0.75f else 0.18f), r * 0.82f); drawCircle(Paints.Ink.copy(alpha = if (loose) 1f else 0.45f), r * 0.86f, style = Stroke(r * 0.1f))
        drawCircle(Paints.Milk.copy(alpha = if (loose) 1f else 0.6f), r * 0.16f)
    }
}
