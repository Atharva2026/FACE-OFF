package com.faceoff.voice

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/** Sound effects, made from sine waves and noise: a dhol, a truck horn, a bicycle bell. Nothing to license. */
enum class Fx(private val seconds: Float, private val wave: (Float, Random) -> Float) {
    /** Dhol, bass side. */
    DHA(0.5f, { t, r -> tanh(2.2f * (sine(68f + 70f * exp(-t * 28), t) * exp(-t * 9) + noise(r) * 0.25f * exp(-t * 90))) }),
    /** Dhol, treble side. */
    TIN(0.25f, { t, r -> (sine(420f, t) * 0.5f + sine(655f, t) * 0.3f) * exp(-t * 26) + noise(r) * 0.3f * exp(-t * 120) }),
    /** The two-note truck horn. */
    HORN(0.95f, { t, _ ->
        val f = if (t < 0.22f) 392f else if (t < 0.3f) 0f else if (t < 0.52f) 523f else 440f
        val edge = (t * 60).coerceAtMost(1f) * ((0.95f - t) * 14).coerceIn(0f, 1f)
        if (f == 0f) 0f else tanh(2.4f * (sine(f, t) + 0.6f * sine(f * 1.26f, t) + 0.3f * sine(f * 2, t))) * 0.7f * edge
    }),
    HOP(0.28f, { t, _ -> sin(2 * PI.toFloat() * (260f * t + 900f * t * t)) * 0.6f * exp(-t * 9) }),
    LAND(0.2f, { t, r -> sine(92f, t) * exp(-t * 24) * 0.9f + noise(r) * 0.12f * exp(-t * 50) }),
    CRASH(0.8f, { t, r -> tanh(1.8f * (noise(r) * exp(-t * 8) * 0.8f + sine(58f, t) * exp(-t * 7) + sine(1240f, t) * 0.12f * exp(-t * 11) + sine(1730f, t) * 0.1f * exp(-t * 9))) }),
    BELL(0.6f, { t, _ -> (sine(1568f, t) * 0.4f + sine(2637f, t) * 0.25f + sine(3951f, t) * 0.1f) * exp(-t * 7) }),
    TAP(0.07f, { t, _ -> sine(300f, t) * exp(-t * 70) * 0.7f }),
    SHUTTER(0.34f, { t, r -> noise(r) * 0.28f * (if ((t * 46).toInt() % 2 == 0) 1f else 0.35f) * ((0.34f - t) * 8).coerceIn(0f, 1f) }),
    REWIND(0.7f, { t, _ -> sin(2 * PI.toFloat() * (1100f * t - 620f * t * t)) * 0.3f * (0.6f + 0.4f * sine(22f, t)) * ((0.7f - t) * 6).coerceIn(0f, 1f) }),
    /** A kite string giving way. */
    SNAP(0.5f, { t, r -> noise(r) * 0.5f * exp(-t * 60) + sin(2 * PI.toFloat() * (1500f * t - 1300f * t * t)) * 0.45f * exp(-t * 7) }),
    /** Mains hum and sparks. */
    ZAP(0.6f, { t, r -> tanh(3f * (sine(100f, t) + 0.7f * sine(202f, t))) * 0.45f * (if ((t * 70).toInt() * 7 % 5 < 3) 1f else 0.2f) * ((0.6f - t) * 9).coerceIn(0f, 1f) + noise(r) * 0.35f * (if ((t * 53).toInt() * 5 % 7 < 2) 1f else 0.1f) * exp(-t * 4) });

    fun render(): ShortArray {
        val r = Random(ordinal + 1)
        val n = (seconds * Wav.RATE).toInt()
        return ShortArray(n) { i ->
            val t = i.toFloat() / Wav.RATE
            val fade = ((n - i) / 200f).coerceAtMost(1f)
            (wave(t, r) * fade * 26000).coerceIn(-32000f, 32000f).toInt().toShort()
        }
    }
}

private fun sine(f: Float, t: Float) = sin(2 * PI.toFloat() * f * t)
private fun noise(r: Random) = r.nextFloat() * 2 - 1

/** Just enough WAV: 16-bit PCM. */
object Wav {
    const val RATE = 24000

    class Pcm(val rate: Int, val mono: ShortArray)

    fun write(file: File, pcm: ShortArray, rate: Int = RATE) {
        val b = ByteBuffer.allocate(44 + pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + pcm.size * 2).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(pcm.size * 2)
        pcm.forEach { b.putShort(it) }
        val tmp = File(file.path + ".tmp"); tmp.writeBytes(b.array()); tmp.renameTo(file)
    }

    private class Head(val channels: Int, val rate: Int, val bits: Int, val dataAt: Long, val dataSize: Long)

    private fun head(f: RandomAccessFile): Head? {
        fun tag(): String { val b = ByteArray(4); f.readFully(b); return String(b, Charsets.US_ASCII) }
        fun int() = Integer.reverseBytes(f.readInt()).toLong() and 0xffffffffL
        fun short() = java.lang.Short.reverseBytes(f.readShort()).toInt() and 0xffff
        if (f.length() < 44 || tag() != "RIFF") return null
        int(); if (tag() != "WAVE") return null
        var ch = 0; var rate = 0; var bits = 0
        while (f.filePointer + 8 <= f.length()) {
            val id = tag(); val size = int(); val at = f.filePointer
            if (id == "fmt ") { val format = short(); ch = short(); rate = int().toInt(); f.skipBytes(6); bits = short(); if (format != 1 && format != 0xfffe) return null }
            // Speech engines sometimes leave the size empty, so trust the file length instead.
            if (id == "data") return if (ch == 0 || bits != 16 || rate == 0) null
                else Head(ch, rate, bits, at, if (size == 0L || at + size > f.length()) f.length() - at else size)
            f.seek(at + size + (size and 1))
        }
        return null
    }

    fun durationMs(file: File): Long? = runCatching {
        RandomAccessFile(file, "r").use { f -> head(f)?.let { it.dataSize * 1000 / (it.rate * 2L * it.channels) } }
    }.getOrNull()

    fun read(file: File): Pcm? = runCatching {
        RandomAccessFile(file, "r").use { f ->
            val h = head(f) ?: return@use null
            val bytes = ByteArray(h.dataSize.toInt()); f.seek(h.dataAt); f.readFully(bytes)
            val s = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            Pcm(h.rate, ShortArray(s.remaining() / h.channels) { s.get(it * h.channels) })
        }
    }.getOrNull()

    /** Straight-line resampling, which is plenty for speech and thumps. */
    fun resample(p: Pcm, rate: Int): ShortArray {
        if (p.rate == rate || p.mono.isEmpty()) return p.mono
        val n = (p.mono.size.toLong() * rate / p.rate).toInt()
        return ShortArray(n) { i ->
            val x = i.toDouble() * p.rate / rate; val a = x.toInt().coerceAtMost(p.mono.lastIndex); val b = (a + 1).coerceAtMost(p.mono.lastIndex)
            (p.mono[a] + (p.mono[b] - p.mono[a]) * (x - a)).toInt().toShort()
        }
    }
}
