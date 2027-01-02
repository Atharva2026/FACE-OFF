package com.faceoff.extras

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.faceoff.core.Fingers
import com.faceoff.core.Want

/**
 * Keeps fingers down in another game for as long as they are wanted. Android only takes finished touches, so it sends
 * short pieces, each one joined to the last. Main thread only.
 *
 * A real finger on the screen makes Android drop all of it. Then [broken] is called, and everything starts again from nothing.
 */
class HeldTouches(private val service: AccessibilityService, private val wants: () -> List<Want>, private val broken: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val fingers = Fingers()
    private val strokes = HashMap<String, StrokeDescription>()
    private var on = false; private var flying = false; private var round = 0
    private val next = Runnable { turn() }
    private val late = Runnable { lost(round, "no answer") }

    fun start() { on = true; if (!flying) { main.removeCallbacks(next); main.post(next) } }
    /** Lifts every finger with the next piece. */
    fun stop() { on = false; if (!flying) { main.removeCallbacks(next); main.post(next) } }

    private fun turn() {
        val plan = fingers.next(if (on) wants() else emptyList())
        if (plan.isEmpty()) { if (on) main.postDelayed(next, IDLE_MS); return }
        val mine = ++round; flying = true
        val sent = runCatching {
            val gesture = GestureDescription.Builder()
            for (p in plan) {
                val path = Path().apply { moveTo(p.x0.toFloat(), p.y0.toFloat()); if (p.x1 != p.x0 || p.y1 != p.y0) lineTo(p.x1.toFloat(), p.y1.toFloat()) }
                val s = if (p.fresh) StrokeDescription(path, p.startMs, p.ms, p.more) else strokes.getValue(p.key).continueStroke(path, p.startMs, p.ms, p.more)
                if (p.more) strokes[p.key] = s else strokes.remove(p.key)
                gesture.addStroke(s)
            }
            service.dispatchGesture(gesture.build(), object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(g: GestureDescription?) { if (mine != round) return; main.removeCallbacks(late); flying = false; turn() }
                override fun onCancelled(g: GestureDescription?) = lost(mine, "cancelled")
            }, main)
        }.onFailure { Log.w(TAG, "piece", it) }.getOrDefault(false)
        if (sent) main.postDelayed(late, LATE_MS) else lost(mine, "refused")
    }

    private fun lost(which: Int, why: String) {
        if (which != round) return
        Log.i(TAG, "hold lost: $why")
        main.removeCallbacks(late); main.removeCallbacks(next)
        round++; flying = false; strokes.clear(); fingers.dropped(); broken()
        if (on) main.postDelayed(next, AGAIN_MS)
    }

    private companion object { const val TAG = "HeldTouches"; const val IDLE_MS = 12L; const val AGAIN_MS = 250L; const val LATE_MS = 1000L }
}
