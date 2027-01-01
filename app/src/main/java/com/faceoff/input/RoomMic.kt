package com.faceoff.input

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.faceoff.core.RoarGate
import kotlin.concurrent.thread
import kotlin.math.log10
import kotlin.math.sqrt

/** Sound level every 20 ms. Measures the hall for 2 s, then waits for a roar. No audio is kept. */
class RoomMic {
    enum class Phase { MEASURING, LISTENING, FIRED, FAILED }

    @Volatile var phase = Phase.MEASURING; private set
    /** 0 = the hall's own noise, 1 = loud enough to fire. */
    @Volatile var level = 0f; private set
    @Volatile private var alive = false
    private var worker: Thread? = null

    /** Needs the microphone permission. [onRoar] runs on the mic thread, once. */
    @SuppressLint("MissingPermission")
    fun start(onRoar: () -> Unit) {
        stop()
        phase = Phase.MEASURING; level = 0f; alive = true
        worker = thread(name = "room-mic") {
            val size = maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), BLOCK * 8)
            var rec: AudioRecord? = null
            try {
                rec = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, size)
                check(rec.state == AudioRecord.STATE_INITIALIZED) { "mic is busy" }
                rec.startRecording()
                listen(rec, onRoar)
            } catch (e: Exception) {
                Log.w("RoomMic", "mic", e)
                if (alive) phase = Phase.FAILED
            } finally {
                runCatching { rec?.stop() }; rec?.release()
            }
        }
    }

    private fun listen(rec: AudioRecord, onRoar: () -> Unit) {
        val buf = ShortArray(BLOCK)
        val ambient = ArrayList<Double>()
        var gate: RoarGate? = null
        var block = 0L; var top = 0.0
        while (alive) {
            val n = rec.read(buf, 0, BLOCK)
            check(n >= 0) { "read $n" }
            if (n == 0) continue
            var sum = 0.0
            for (i in 0 until n) sum += buf[i].toDouble() * buf[i]
            val db = 20 * log10(sqrt(sum / n).coerceAtLeast(1.0))        // floor of 0 dB, so silence is not -infinity
            block++
            if (block <= 10) continue                                    // the first 200 ms can click
            val g = gate
            if (g == null) {
                ambient += db
                if (ambient.size >= 100) { gate = RoarGate(ambient, HOLD_MS).also { Log.i("RoomMic", "room %.0f dB, limit %.0f dB".format(it.mean, maxOf(it.limit, FLOOR_DB))) }; phase = Phase.LISTENING }
            } else {
                val now = ((db - g.mean) / (maxOf(g.limit, FLOOR_DB) - g.mean)).toFloat().coerceIn(0f, 1.3f)
                level += (now - level) * if (now > level) 0.5f else 0.12f
                if (block % 50 == 0L) { Log.i("RoomMic", "loudest in the last second %.0f dB".format(top)); top = 0.0 } else top = maxOf(top, db)
                if (g.push(block * 20, if (db < FLOOR_DB) 0.0 else db)) { phase = Phase.FIRED; level = 1f; onRoar(); return }
            }
        }
    }

    fun stop() { alive = false; worker?.join(300); worker = null }

    private companion object { const val RATE = 16000; const val BLOCK = 320
        /** Long enough that one person talking, who pauses between words, doesn't count as a roar. */
        const val HOLD_MS = 800L
        /** In a very quiet room, ordinary talking is far above the background. A roar must also be loud in itself. */
        const val FLOOR_DB = 62.0 }
}
