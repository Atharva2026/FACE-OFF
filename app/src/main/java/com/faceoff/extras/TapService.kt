package com.faceoff.extras

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faceoff.FaceOffApp
import com.faceoff.core.Act
import com.faceoff.core.touchesFor

/**
 * The finger of Khidki. It swipes and taps in the game that is open, and keeps the floating window on top of it.
 * It reads nothing from the screen. Its class name must not change: Android would forget that it was switched on.
 */
class TapService : AccessibilityService() {
    private var window: KhidkiWindow? = null
    private var marker: TapMarker? = null
    private val main = Handler(Looper.getMainLooper())
    private val diary get() = (application as FaceOffApp).game.diary

    override fun onServiceConnected() { instance = this; connected = true }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
    override fun onUnbind(intent: Intent?): Boolean { KhidkiService.stop(this); takeDown(); instance = null; connected = false; return super.onUnbind(intent) }

    /** Safe from any thread. */
    fun perform(act: Act) = main.post {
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

    /** The whole screen in pixels, the way it is turned now. */
    private fun screen(): Pair<Float, Float> {
        val wm = getSystemService(WindowManager::class.java)
        if (Build.VERSION.SDK_INT >= 30) return wm.maximumWindowMetrics.bounds.let { it.width().toFloat() to it.height().toFloat() }
        @Suppress("DEPRECATION") return DisplayMetrics().also { wm.defaultDisplay.getRealMetrics(it) }.let { it.widthPixels.toFloat() to it.heightPixels.toFloat() }
    }

    /** Main thread. False when Android won't let the window on. */
    fun putUp(taps: Boolean): Boolean {
        takeDown()
        if (taps) marker = runCatching { TapMarker(this, ::screen).also { it.attach() } }.onFailure { Log.w("TapService", "marker", it) }.getOrNull()
        window = runCatching { KhidkiWindow(this, ::screen).also { it.attach() } }.onFailure { Log.w("TapService", "window", it) }.getOrNull()
        return window != null
    }

    fun takeDown() { window?.detach(); marker?.detach(); window = null; marker = null }
    /** Something changed. Safe from any thread. */
    fun redraw() { window?.postInvalidate() }
    /** The marker can only be dragged while the window is shut. Otherwise it would swallow the taps. */
    fun markerMoves(on: Boolean) { marker?.touchable(on) }

    companion object {
        @Volatile var instance: TapService? = null; private set
        var connected by mutableStateOf(false); private set
    }
}
