package com.faceoff.input

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Log
import com.faceoff.core.ShoutGate
import kotlin.concurrent.thread
import kotlin.math.log10
import kotlin.math.sqrt

/** Listens for shouts while another game is open. Only loudness is measured. No sound is kept. */
class ShoutMic {
    @Volatile private var alive = false
    private var worker: Thread? = null

    /** Needs the microphone permission. [onShout] runs on the microphone's thread, with the time it was heard. */
    @SuppressLint("MissingPermission")
    fun start(onShout: (Long) -> Unit) {
        stop(); alive = true
        worker = thread(name = "shout-mic") {
            var rec: AudioRecord? = null
            try {
                val size = maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), BLOCK * 8)
                rec = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
                check(rec.state == AudioRecord.STATE_INITIALIZED) { "mic is busy" }
                rec.startRecording()
                val buf = ShortArray(BLOCK); val gate = ShoutGate(); var block = 0L
                while (alive) {
                    val n = rec.read(buf, 0, BLOCK)
                    check(n >= 0) { "read $n" }
                    if (n == 0 || ++block <= 10) continue                  // the first 200 ms can click
                    var sum = 0.0
                    for (i in 0 until n) sum += buf[i].toDouble() * buf[i]
                    if (gate.push(block * 20, 20 * log10(sqrt(sum / n).coerceAtLeast(1.0)))) onShout(SystemClock.elapsedRealtime())
                }
            } catch (e: Exception) { Log.w("ShoutMic", "mic", e) }
            finally { runCatching { rec?.stop() }; rec?.release() }
        }
    }

    fun stop() { alive = false; worker?.join(300); worker = null }

    private companion object { const val RATE = 16000; const val BLOCK = 320 }
}
