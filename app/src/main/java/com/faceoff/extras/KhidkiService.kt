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
    private var lastTick = 0L
    private var graceUntil = 0L
    private var retried = false
    private var begun = false

    private val screenOff = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { if (isOpen) close() } }
    private val isOpen get() = game.khidki.phase.let { it != Khidki.Phase.CLOSED && it != Khidki.Phase.TROUBLE }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent == null || intent.action == STOP) { stopSelf(); return START_NOT_STICKY }
        // Opened again from the setup screen, perhaps for another kind of game: then it needs other markers.
        if (begun && isOpen) close()
        hears = BodyMove.SHOUT in game.khidki.controls.moves && ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val kind = if (Build.VERSION.SDK_INT < 30) 0 else ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or (if (hears) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
        val started = runCatching { ServiceCompat.startForeground(this, 7, notification(), kind) }.onFailure { Log.w(TAG, "foreground", it) }.isSuccess
        if (!started || TapService.instance?.putUp(game.khidki.controls) != true) { stopSelf(); return START_NOT_STICKY }
        if (begun) { ready(); return START_NOT_STICKY }
        begun = true; running = true; instance = this
        game.tracker.stop()
        game.tracker.onFrame = { f ->
            val k = game.khidki
            k.frame(f, if (BodyMove.TAUGHT in k.controls.moves) f.seats.getOrNull(0)?.let { game.players[0].read(f.captureMs, it.shapes) } ?: 0f else 0f)
            TapService.instance?.redraw()
        }
        game.tracker.onHands = { f -> game.khidki.hands(f); TapService.instance?.redraw() }
        game.khidki.send = { TapService.instance?.perform(it) }
        ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        game.diary.note(TAG, "window up, controls ${game.khidki.controls.encode()}, shout $hears")
        ready()
        return START_NOT_STICKY
    }

    /** Joysticks differ from game to game, so there the window starts shut and the rings can be put in place first. */
    private fun ready() { if (game.khidki.controls.sticks) close() else open() }

    fun toggle() { if (isOpen) close() else open() }

    private fun open() {
        game.khidki.open(); openedAt = SystemClock.elapsedRealtime()
        lastTick = 0L; graceUntil = 0L; retried = false
        game.tracker.start(this, 1, hands = game.khidki.needsHands, face = game.khidki.needsFace)
        if (hears) mic.start { at -> game.khidki.shout(at) }
        TapService.instance?.run { playing(true); redraw() }
        main.removeCallbacks(watch); main.postDelayed(watch, 500)
    }

    private fun close(trouble: Boolean = false, why: String = "Camera is busy") {
        main.removeCallbacks(watch); mic.stop()
        game.tracker.stop(); game.khidki.close(trouble, why)
        TapService.instance?.run { playing(false); redraw() }
    }

    /**
     * Another app may take the camera. The tracker tries to get it back by itself, so the window only closes when
     * pictures stay away for several seconds, or the camera can't be used at all. Where possible it says why.
     */
    private val watch: Runnable = object : Runnable {
        override fun run() {
            if (!isOpen) return
            val now = SystemClock.elapsedRealtime()
            // A long gap between ticks means the phone froze FaceOff while the game was in front. Do not count that
            // as the camera being silent; give it a fresh start and bind it again in case it was taken while asleep.
            if (lastTick != 0L && now - lastTick > 1500L) {
                graceUntil = now + OPEN_GRACE_MS
                retried = false
                game.diary.note(TAG, "woke after ${now - lastTick} ms; camera again")
                game.tracker.rebind()
            }
            lastTick = now
            val dead = !game.tracker.running && game.tracker.error != null
            val quietSince = maxOf(game.khidki.lastFrameAt, openedAt + OPEN_GRACE_MS, graceUntil)
            val silent = now - quietSince > STALE_MS
            if (silent && !dead && !retried && game.tracker.error == null) {
                // Once before giving up, take the camera down and bind it again: some phones lose it quietly.
                retried = true
                graceUntil = now + STALE_MS
                game.diary.note(TAG, "no pictures for ${now - quietSince} ms; binding camera again")
                game.tracker.rebind()
                main.postDelayed(this, 500)
                return
            }
            if (dead || silent) {
                val why = game.tracker.error ?: "Camera is busy"
                game.diary.note(TAG, "window closed: $why")
                close(trouble = true, why = why)
            } else main.postDelayed(this, 500)
        }
    }

    override fun onDestroy() {
        if (begun) {
            close(); runCatching { unregisterReceiver(screenOff) }
            TapService.instance?.takeDown()
            game.khidki.send = null; game.tracker.onFrame = game::onFaces; game.tracker.onHands = { game.khidki.hands(it) }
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
            .setContentTitle("FaceOff is following your face and hands").setContentText("The camera is on while the window is open. No video is saved.")
            .addAction(Notification.Action.Builder(null, "Stop", stop).build()).build()
    }

    companion object {
        private const val TAG = "Khidki"
        private const val STOP = "stop"
        /** Time for the camera and model to start before missing pictures count as trouble. */
        const val OPEN_GRACE_MS = 5000L
        /** Pictures can be missing this long while the tracker retries the camera. */
        const val STALE_MS = 4000L
        var running by mutableStateOf(false); private set
        var instance: KhidkiService? = null; private set
        fun start(c: Context) { c.startForegroundService(Intent(c, KhidkiService::class.java)) }
        fun stop(c: Context) { c.stopService(Intent(c, KhidkiService::class.java)) }
    }
}
