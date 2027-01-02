package com.faceoff.extras

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faceoff.FaceOffApp
import com.faceoff.core.Act
import com.faceoff.core.Controls
import com.faceoff.core.Side
import com.faceoff.core.Want
import com.faceoff.core.touchesFor

/**
 * The finger of Khidki. It swipes, scrolls, taps and holds joysticks in the app that is open, presses Back, Home and Recents, and keeps the floating window on top.
 * It reads nothing from the screen. Its class name must not change: Android would forget that it was switched on.
 */
class TapService : AccessibilityService() {
    private var window: KhidkiWindow? = null
    private var marker: TapMarker? = null
    @Volatile private var rings = emptyList<StickRing>(); private var buttons = emptyList<ButtonMarker>()
    private val pressedTill = LongArray(4)
    private val main = Handler(Looper.getMainLooper())
    private val khidki get() = (application as FaceOffApp).game.khidki
    private val diary get() = (application as FaceOffApp).game.diary
    private val held = HeldTouches(this, ::wants) { khidki.letGo(); diary.note("Khidki", "Android let go of the sticks") }

    override fun onServiceConnected() { instance = this; connected = true }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
    override fun onUnbind(intent: Intent?): Boolean { KhidkiService.stop(this); takeDown(); instance = null; connected = false; return super.onUnbind(intent) }

    /** Safe from any thread. */
    fun perform(act: Act) = main.post {
        // A tap of its own would make Android let go of the joysticks, so buttons join the touch that is already going on.
        if (act.button > 0) { pressedTill[act.button] = SystemClock.uptimeMillis() + PRESS_MS; return@post }
        if (act.key) {
            val done = performGlobalAction(when (act) { Act.BACK -> GLOBAL_ACTION_BACK; Act.HOME -> GLOBAL_ACTION_HOME; else -> GLOBAL_ACTION_RECENTS })
            if (!done) diary.note("Khidki", "Android refused $act")
            return@post
        }
        val (w, h) = screen()
        val gesture = GestureDescription.Builder()
        val touches = touchesFor(act, w, h, marker?.spot, window?.area)
        if (touches.isEmpty()) return@post
        for (t in touches) gesture.addStroke(GestureDescription.StrokeDescription(Path().apply { moveTo(t.x0, t.y0); if (t.x1 != t.x0 || t.y1 != t.y0) lineTo(t.x1, t.y1) }, t.startMs, t.ms))
        val sent = dispatchGesture(gesture.build(), object : GestureResultCallback() {
            override fun onCancelled(g: GestureDescription?) { diary.note("Khidki", "$act was cancelled") }
        }, null)
        if (!sent) diary.note("Khidki", "Android refused $act")
    }

    /** Every finger that should be down in a joystick game now. */
    private fun wants(): List<Want> {
        val (w, h) = screen(); val now = SystemClock.uptimeMillis()
        fun at(key: String, c: Pair<Float, Float>, dx: Float, dy: Float) = Want(key, c.first, c.second, (c.first + dx).coerceIn(1f, w - 2), (c.second + dy).coerceIn(1f, h - 2))
        return rings.mapNotNull { r -> khidki.hold(r.side)?.let { (x, y) -> at(r.side.name, r.spot, x * r.radius, y * r.radius) } } +
            buttons.filter { now < pressedTill[it.act.button] }.map { at(it.act.name, it.spot, 0f, 0f) }
    }

    /** The whole screen in pixels, the way it is turned now. */
    private fun screen(): Pair<Float, Float> {
        val wm = getSystemService(WindowManager::class.java)
        if (Build.VERSION.SDK_INT >= 30) return wm.maximumWindowMetrics.bounds.let { it.width().toFloat() to it.height().toFloat() }
        @Suppress("DEPRECATION") return DisplayMetrics().also { wm.defaultDisplay.getRealMetrics(it) }.let { it.widthPixels.toFloat() to it.heightPixels.toFloat() }
    }

    /** Main thread. False when Android won't let the window on. */
    fun putUp(c: Controls): Boolean {
        takeDown()
        fun <T : Floating> up(make: () -> T): T? = runCatching { make().also { it.attach() } }.onFailure { Log.w("TapService", "putting up", it) }.getOrNull()
        if (c.map.values.any { it == Act.TAP || it == Act.DOUBLE }) marker = up { TapMarker(this, ::screen) }
        if (c.sticks) {
            rings = Side.entries.mapNotNull { s -> up { StickRing(this, ::screen, s) } }
            buttons = c.map.values.filter { it.button > 0 }.distinct().mapNotNull { a -> up { ButtonMarker(this, ::screen, a) } }
        }
        window = up { KhidkiWindow(this, ::screen) }
        return window != null
    }

    private val markers: List<Marker> get() = listOfNotNull(marker) + rings + buttons
    fun takeDown() { held.stop(); window?.detach(); markers.forEach { it.detach() }; window = null; marker = null; rings = emptyList(); buttons = emptyList() }
    /** Something changed. Safe from any thread. */
    fun redraw() { window?.postInvalidate(); rings.forEach { it.postInvalidate() } }
    /** Markers can only be dragged while the window is shut. Otherwise they would swallow the touches. Main thread. */
    fun playing(on: Boolean) {
        markers.forEach { it.touchable(!on) }
        if (rings.isEmpty()) return
        pressedTill.fill(0)
        // A finger that comes down on the window would press the window.
        if (on) { window?.keepOff(markers.map { it.spot }); held.start() } else held.stop()
    }

    companion object {
        /** Long enough for a game that looks at the screen thirty times a second. */
        private const val PRESS_MS = 80L
        @Volatile var instance: TapService? = null; private set
        var connected by mutableStateOf(false); private set
    }
}
