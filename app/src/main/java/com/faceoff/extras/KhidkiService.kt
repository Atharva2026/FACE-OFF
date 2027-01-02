package com.faceoff.extras

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import com.faceoff.FaceOffApp
import com.faceoff.R
import com.faceoff.core.Act
import com.faceoff.core.BodyMove
import com.faceoff.game.Khidki
import com.faceoff.input.ShoutMic

/** Keeps the front camera running while another game is in front. Started only while FaceOff is on screen. */
class KhidkiService : LifecycleService() {
    private val game get() = (application as FaceOffApp).game
    private val main = Handler(Looper.getMainLooper())
    private val mic = ShoutMic()
    private var hears = false
    private var openedAt = 0L
    private var begun = false

    private val screenOff = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { if (isOpen) close() } }
    private val isOpen get() = game.khidki.phase.let { it != Khidki.Phase.CLOSED && it != Khidki.Phase.TROUBLE }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent == null || intent.action == STOP) { stopSelf(); return START_NOT_STICKY }
        if (begun) return START_NOT_STICKY
        hears = BodyMove.SHOUT in game.khidki.controls.moves && ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val kind = if (Build.VERSION.SDK_INT < 30) 0 else ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or (if (hears) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
        val started = runCatching { ServiceCompat.startForeground(this, 7, notification(), kind) }.onFailure { Log.w(TAG, "foreground", it) }.isSuccess
        val taps = game.khidki.controls.map.values.any { it == Act.TAP || it == Act.DOUBLE }
        if (!started || TapService.instance?.putUp(taps) != true) { stopSelf(); return START_NOT_STICKY }
        begun = true; running = true; instance = this
        game.tracker.stop()
        game.tracker.onFrame = { f ->
            val k = game.khidki
            k.frame(f, if (BodyMove.TAUGHT in k.controls.moves) f.seats.getOrNull(0)?.let { game.players[0].read(f.captureMs, it.shapes) } ?: 0f else 0f)
            TapService.instance?.redraw()
        }
        game.khidki.send = { TapService.instance?.perform(it) }
        ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        game.diary.note(TAG, "window up, controls ${game.khidki.controls.encode()}, shout $hears")
        open()
        return START_NOT_STICKY
    }

    fun toggle() { if (isOpen) close() else open() }

    private fun open() {
        game.khidki.open(); openedAt = SystemClock.elapsedRealtime()
        game.tracker.start(this, 1)
        if (hears) mic.start { at -> game.khidki.shout(at) }
        TapService.instance?.run { markerMoves(false); redraw() }
        main.removeCallbacks(watch); main.postDelayed(watch, 500)
    }

    private fun close(trouble: Boolean = false) {
        main.removeCallbacks(watch); mic.stop()
        game.tracker.stop(); game.khidki.close(trouble)
        TapService.instance?.run { markerMoves(true); redraw() }
    }

    /** Another app may take the camera. Then the shutters close, so that an open window always means it is watching. */
    private val watch: Runnable = object : Runnable {
        override fun run() {
            if (!isOpen) return
            val now = SystemClock.elapsedRealtime()
            if (game.tracker.error != null || now - maxOf(game.khidki.lastFrameAt, openedAt + 3000) > 2000) { game.diary.note(TAG, "no camera: ${game.tracker.error ?: "no pictures"}"); close(trouble = true) }
            else main.postDelayed(this, 500)
        }
    }

    override fun onDestroy() {
        if (begun) {
            close(); runCatching { unregisterReceiver(screenOff) }
            TapService.instance?.takeDown()
            game.khidki.send = null; game.tracker.onFrame = game::onFaces
            instance = null
            running = false                                    // last, because the practice screen takes the camera back on this
        }
        super.onDestroy()
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("real", "Khidki", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 1, Intent(this, KhidkiService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "real").setSmallIcon(R.drawable.ic_brow).setOngoing(true)
            .setContentTitle("FaceOff is playing with your face").setContentText("The camera is on while the window is open. No video is saved.")
            .addAction(Notification.Action.Builder(null, "Stop", stop).build()).build()
    }

    companion object {
        private const val TAG = "Khidki"
        private const val STOP = "stop"
        var running by mutableStateOf(false); private set
        var instance: KhidkiService? = null; private set
        fun start(c: Context) { c.startForegroundService(Intent(c, KhidkiService::class.java)) }
        fun stop(c: Context) { c.stopService(Intent(c, KhidkiService::class.java)) }
    }
}
