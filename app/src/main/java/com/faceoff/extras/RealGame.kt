package com.faceoff.extras

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import com.faceoff.FaceOffApp
import com.faceoff.R
import com.faceoff.core.Detector
import com.faceoff.core.Sample

/**
 * Real-game mode. An accessibility service taps one spot on the screen each time the player makes
 * their movement, so a person who can't tap can still play a one-tap game. It reads nothing from the screen.
 */
class TapService : AccessibilityService() {
    private var target: TargetView? = null
    private val main = Handler(Looper.getMainLooper())

    override fun onServiceConnected() { instance = this; connected = true }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
    override fun onUnbind(intent: Intent?): Boolean { hideTarget(); instance = null; connected = false; return super.onUnbind(intent) }

    fun tap() = main.post {
        val v = target ?: return@post
        // The marker steps aside for the tap, or it would tap itself.
        v.flash(); v.touchable(false)
        main.postDelayed({
            val stroke = GestureDescription.StrokeDescription(Path().apply { moveTo(v.spotX, v.spotY) }, 0, 40)
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
            main.postDelayed({ v.touchable(true) }, 120)
        }, 16)
    }

    fun showTarget() { main.post { if (target == null) target = runCatching { TargetView(this).also { it.attach() } }.onFailure { Log.w("TapService", "marker", it) }.getOrNull() } }
    fun hideTarget() { main.post { target?.detach(); target = null } }

    /** A painted marker the player drags to where the taps should land. */
    @SuppressLint("ViewConstructor", "ClickableViewAccessibility")
    private class TargetView(private val service: AccessibilityService) : View(service) {
        private val wm = service.getSystemService(WindowManager::class.java)
        private val d = service.resources.displayMetrics
        private val size = (64 * d.density).toInt()
        private val lp = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT)
            .apply { gravity = Gravity.TOP or Gravity.START; x = (d.widthPixels - size) / 2; y = (d.heightPixels * 0.6f).toInt() }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var flashUntil = 0L
        private var dx = 0f; private var dy = 0f
        val spotX: Float get() { val at = IntArray(2); getLocationOnScreen(at); return at[0] + width / 2f }
        val spotY: Float get() { val at = IntArray(2); getLocationOnScreen(at); return at[1] + height / 2f }

        init { contentDescription = "FaceOff tap marker. Drag it to where taps should land." }
        fun attach() = wm.addView(this, lp)
        fun detach() { runCatching { wm.removeView(this) } }
        fun flash() { flashUntil = SystemClock.uptimeMillis() + 160; invalidate(); postInvalidateDelayed(170) }
        fun touchable(on: Boolean) {
            lp.flags = if (on) lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv() else lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            runCatching { wm.updateViewLayout(this, lp) }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { dx = lp.x - e.rawX; dy = lp.y - e.rawY }
                MotionEvent.ACTION_MOVE -> { lp.x = (e.rawX + dx).toInt(); lp.y = (e.rawY + dy).toInt(); runCatching { wm.updateViewLayout(this, lp) } }
            }
            return true
        }

        override fun onDraw(c: Canvas) {
            val r = width / 2f; val hot = SystemClock.uptimeMillis() < flashUntil
            fun ring(color: Int, k: Float, fill: Boolean) { paint.color = color; paint.style = if (fill) Paint.Style.FILL else Paint.Style.STROKE; paint.strokeWidth = r * 0.16f; c.drawCircle(r, r, r * k, paint) }
            ring(if (hot) 0xFFFFB20F.toInt() else 0x66E5156B, 0.8f, true); ring(0xFF26104A.toInt(), 0.86f, false); ring(0xFFFFF4D6.toInt(), 0.2f, true); ring(0xFF26104A.toInt(), 0.24f, false)
        }
    }

    companion object {
        var instance: TapService? = null; private set
        var connected by mutableStateOf(false); private set
    }
}

/** Keeps the front camera running while another app is in front. Started only while FaceOff is on screen. */
class RealGameService : LifecycleService() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent == null || intent.action == STOP) { stopSelf(); return START_NOT_STICKY }
        val started = runCatching {
            ServiceCompat.startForeground(this, 7, notification(), if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0)
        }.onFailure { Log.w("RealGame", "foreground", it) }.isSuccess
        if (!started) { stopSelf(); return START_NOT_STICKY }

        val game = (application as FaceOffApp).game
        val player = game.players[0]
        val detector = Detector(player.settings)
        game.tracker.stop()
        game.tracker.onFrame = { f ->
            f.seats[0]?.let { face -> detector.push(Sample(f.captureMs, player.read(f.captureMs, face.shapes)))?.let { TapService.instance?.tap() } }
        }
        game.tracker.start(this, 1)
        TapService.instance?.showTarget()
        running = true
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        TapService.instance?.hideTarget()
        (application as FaceOffApp).game.run { tracker.stop(); tracker.onFrame = ::onFaces }
        super.onDestroy()
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("real", "Real-game mode", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 1, Intent(this, RealGameService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "real").setSmallIcon(R.drawable.ic_brow).setOngoing(true)
            .setContentTitle("FaceOff is watching for your movement").setContentText("The camera is on. No video is saved.")
            .addAction(Notification.Action.Builder(null, "Stop", stop).build()).build()
    }

    companion object {
        private const val STOP = "stop"
        var running by mutableStateOf(false); private set
        fun start(c: Context) { c.startForegroundService(Intent(c, RealGameService::class.java)) }
        fun stop(c: Context) { c.stopService(Intent(c, RealGameService::class.java)) }
    }
}
