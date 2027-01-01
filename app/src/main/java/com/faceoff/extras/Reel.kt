package com.faceoff.extras

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.FileProvider
import com.faceoff.core.*
import com.faceoff.game.Round
import com.faceoff.game.VEHICLES
import com.faceoff.game.named
import com.faceoff.game.view
import com.faceoff.ui.Art
import com.faceoff.ui.CurvePainter
import com.faceoff.ui.Paints
import com.faceoff.ui.RacePainter
import com.faceoff.ui.sunburst
import com.faceoff.ui.truckBand
import com.faceoff.voice.Call
import com.faceoff.voice.Fx
import com.faceoff.voice.LINES
import com.faceoff.voice.Sound
import com.faceoff.voice.Wav
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.math.min

/** What is on screen during each part of the 12 seconds. Race times, never frame counts. */
class ReelPlan(val round: Round) {
    val log = round.log
    /** The miss to show: one the setting caused, if there is one. */
    val miss: Rewind? = log.lanes.indices.filter { round.kinds[it] != com.faceoff.game.InputKind.BOT }
        .mapNotNull { bestRewind(log, it) }.minByOrNull { it.kind.ordinal }
    private val key = miss?.contact ?: contactOf(log.hurdles.last())
    private val last = contactOf(log.hurdles.last())

    val buildFrom = key - 3000
    fun buildAt(s: Float) = buildFrom + ((s - TITLE) * 1000).toLong()
    val slowFrom = key - 900
    fun slowAt(s: Float) = slowFrom + ((s - BUILD_END) / (SLOW_END - BUILD_END) * 1500).toLong()
    fun finalAt(s: Float) = last - 1500 + ((s - SLOW_END) * 1000).toLong()

    /** Race time to reel seconds, for the sound effects. */
    fun cues(): List<Pair<Float, Fx>> {
        val events = simulate(log)
        fun fx(e: Event) = when (e) { is Jump -> Fx.HOP; is Clear -> Fx.BELL; is Crash -> Fx.CRASH }
        val build = events.mapNotNull { e -> val s = TITLE + (e.t - buildFrom) / 1000f; if (s in TITLE..BUILD_END) s to fx(e) else null }
        val final = events.mapNotNull { e -> val s = SLOW_END + (e.t - last + 1500) / 1000f; if (s in SLOW_END..FINAL_END) s to fx(e) else null }
        return listOf(0f to Fx.HORN, BUILD_END to Fx.REWIND, FINAL_END to Fx.DHA) + build + final
    }

    companion object {
        const val TITLE = 1.4f; const val BUILD_END = 5.2f; const val SLOW_END = 8.8f; const val FINAL_END = 11f; const val LENGTH = 12f
        const val W = 1080; const val H = 1920; const val FPS = 30
    }
}

/** Redraws the race from its log into an MP4. It never records the screen, and no face is in it. */
class Reel(private val context: Context, private val sound: Sound) {
    private val art = Art(context)
    private val painter = RacePainter(art)
    private val curve = CurvePainter(art)

    suspend fun make(round: Round, onProgress: (Float) -> Unit): File = withContext(Dispatchers.Default) {
        val dir = File(context.cacheDir, "reels").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val out = File(dir, "faceoff-${System.currentTimeMillis()}.mp4")
        val plan = ReelPlan(round)
        try { encode(plan, out, onProgress); out } catch (e: Throwable) { out.delete(); throw e }
    }

    private suspend fun encode(plan: ReelPlan, out: File, onProgress: (Float) -> Unit) {
        val audio = encodeAudio(mix(plan))
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, ReelPlan.W, ReelPlan.H).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 10_000_000); setInteger(MediaFormat.KEY_FRAME_RATE, ReelPlan.FPS); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxing = false
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = codec.createInputSurface()
            codec.start()
            var videoTrack = -1; var written = 0
            val info = MediaCodec.BufferInfo()
            /** Each frame's time is its number, so a slow phone still makes a smooth video. */
            fun drain(waitUs: Long, untilEnd: Boolean) {
                while (true) {
                    val i = codec.dequeueOutputBuffer(info, waitUs)
                    when {
                        i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            videoTrack = muxer.addTrack(codec.outputFormat)
                            val audioTrack = muxer.addTrack(audio.format)
                            muxer.start(); muxing = true
                            audio.packets.forEach { p -> muxer.writeSampleData(audioTrack, p.data, MediaCodec.BufferInfo().apply { set(0, p.data.remaining(), p.timeUs, 0) }) }
                        }
                        i >= 0 -> {
                            val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                            if (!config && info.size > 0) {
                                info.presentationTimeUs = written++ * 1_000_000L / ReelPlan.FPS
                                muxer.writeSampleData(videoTrack, codec.getOutputBuffer(i)!!, info)
                            }
                            codec.releaseOutputBuffer(i, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                        }
                        !untilEnd -> return
                    }
                }
            }
            val frames = (ReelPlan.LENGTH * ReelPlan.FPS).toInt()
            val scope = CanvasDrawScope()
            for (n in 0 until frames) {
                coroutineContext.ensureActive()
                val c = surface.lockHardwareCanvas()
                try { scope.draw(Density(1f), LayoutDirection.Ltr, Canvas(c), Size(ReelPlan.W.toFloat(), ReelPlan.H.toFloat())) { frame(plan, n / ReelPlan.FPS.toFloat()) } }
                finally { surface.unlockCanvasAndPost(c) }
                drain(0, false)
                onProgress((n + 1f) / frames)
            }
            codec.signalEndOfInputStream()
            drain(20_000, true)
            codec.stop(); surface.release()
            check(written > 0) { "the encoder gave no frames" }
        } finally {
            runCatching { codec.release() }
            runCatching { if (muxing) muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    // ---- pictures ----

    fun DrawScope.frame(plan: ReelPlan, s: Float) {
        val w = size.width
        when {
            s < ReelPlan.TITLE -> title(plan, s)
            s < ReelPlan.BUILD_END -> {
                with(painter) { race(plan.log.view(), plan.buildAt(s), sky = 0.24f, bottom = 300f) }
                plate("${VEHICLES[0]} against ${if (plan.round.kinds[1] == com.faceoff.game.InputKind.BOT) "the bot" else VEHICLES[1]}")
            }
            s < ReelPlan.SLOW_END -> {
                val m = plan.miss; val t = plan.slowAt(s)
                if (m == null) { with(painter) { race(plan.log.view(), t, sky = 0.24f, bottom = 300f) }; plate("Not one hurdle down") }
                else {
                    val ghost = if (m.ghostJump != null) plan.log.view(m.lane, m.tuned).lanes[0] else null
                    drawContext.canvas.save(); drawContext.canvas.clipRect(0f, 0f, w, 1000f)
                    drawInto(Size(w, 1000f)) { with(painter) { race(plan.log.view(m.lane), t, sky = 0.4f, ghost = ghost, vehicles = listOf(m.lane)) } }
                    drawContext.canvas.restore()
                    drawRect(Paints.Milk, Offset(0f, 1000f), Size(w, 620f))
                    with(curve) { curve(plan.log.lanes[m.lane].signal, m, t, Offset(40f, 1030f), Size(w - 80f, 560f), 34f) }
                    plate(m.verdictLine())
                    with(art) { sign("Slow motion", w / 2, 150f, 88f, Paints.Milk) }
                }
            }
            s < ReelPlan.FINAL_END -> { with(painter) { race(plan.log.view(), plan.finalAt(s), sky = 0.24f, bottom = 300f) }; plate("Last hurdle") }
            else -> end(plan, s)
        }
        truckBand(0f, 46f, flip = true); truckBand(size.height - 46f, 46f)
    }

    private fun DrawScope.drawInto(area: Size, block: DrawScope.() -> Unit) {
        val old = drawContext.size; drawContext.size = area
        try { block() } finally { drawContext.size = old }
    }

    private fun DrawScope.plate(text: String) {
        drawRect(Paints.Vermilion, Offset(0f, size.height - 300f), Size(size.width, 300f))
        truckBand(size.height - 320f, 40f, Paints.Cobalt, Paints.Marigold)
        // Long sentences wrap at a full stop, or near the middle.
        val stop = text.indexOf(". ")
        val lines = if (stop > 0) listOf(text.take(stop + 1), text.drop(stop + 2)) else listOf(text)
        with(art) {
            var px = 62f
            while (px > 30f && lines.any { width(it, px, body) > size.width - 90f }) px -= 2f
            lines.forEachIndexed { i, l -> note(l, size.width / 2, size.height - 160f + (i - (lines.size - 1) / 2f) * px * 1.25f + px * 0.3f, px, Paints.Milk, com.faceoff.ui.Align.CENTER) }
        }
    }

    private fun DrawScope.title(plan: ReelPlan, s: Float) {
        sunburst(Offset(size.width / 2, size.height * 0.42f), Paints.Marigold, androidx.compose.ui.graphics.Color(0xFFFF9500), s * 14)
        val pop = 1 - kotlin.math.exp(-s * 8)
        with(art) {
            sign("Face", size.width / 2, size.height * 0.40f, 330f * pop + 1, Paints.Rani); sign("Off", size.width / 2, size.height * 0.56f, 330f * pop + 1, Paints.Peacock)
            note("${plan.round.scores[0].cleared} – ${plan.round.scores[1].cleared}", size.width / 2, size.height * 0.68f, 110f, Paints.Ink, com.faceoff.ui.Align.CENTER)
        }
    }

    private fun DrawScope.end(plan: ReelPlan, s: Float) {
        sunburst(Offset(size.width / 2, size.height * 0.45f), Paints.Rani, androidx.compose.ui.graphics.Color(0xFFF0337F), s * 14)
        val w = plan.round.winner
        with(art) {
            val title = if (w == null) "A draw!" else "${plan.round.named(w).removePrefix("The ").replaceFirstChar { it.uppercase() }} wins!"
            sign(title, size.width / 2, size.height * 0.45f, minOf(150f, 150f * size.width * 0.84f / width(title, 150f)), Paints.Marigold)
            sign("FaceOff", size.width / 2, size.height * 0.58f, 120f, Paints.Milk)
            note("The game learns you", size.width / 2, size.height * 0.64f, 60f, Paints.Milk, com.faceoff.ui.Align.CENTER)
        }
    }

    // ---- sound ----

    private fun mix(plan: ReelPlan): ShortArray {
        val bus = FloatArray((ReelPlan.LENGTH * RATE).toInt())
        fun put(file: File?, at: Float, gain: Float) {
            val pcm = file?.let { Wav.read(it) }?.let { Wav.resample(it, RATE) } ?: return
            val from = (at * RATE).toInt()
            for (i in pcm.indices) { val k = from + i; if (k in bus.indices) bus[k] += pcm[i] * gain }
        }
        for ((at, f) in plan.cues()) put(sound.fileFor(f), at, 0.55f)
        // A dhol under the action
        var beat = ReelPlan.TITLE; var n = 0
        while (beat < ReelPlan.BUILD_END) { put(sound.fileFor(if (n % 4 == 0 || n % 4 == 3) Fx.DHA else Fx.TIN), beat, 0.28f); beat += 0.22f; n++ }
        beat = ReelPlan.SLOW_END
        while (beat < ReelPlan.FINAL_END) { put(sound.fileFor(if (n % 4 == 0 || n % 4 == 3) Fx.DHA else Fx.TIN), beat, 0.28f); beat += 0.22f; n++ }
        fun line(c: Call, i: Int) = LINES.filter { it.call == c }.let { it[i % it.size] }
        if (plan.miss != null) put(sound.fileFor(line(Call.CRASH, plan.log.seed)), 4.7f, 1f)
        put(sound.fileFor(line(Call.FINISH, plan.log.seed)), 10.4f, 1f)
        // Turn the whole mix down if its loudest moment would clip.
        val gain = minOf(1f, 26000f / (bus.maxOfOrNull { kotlin.math.abs(it) } ?: 0f).coerceAtLeast(1f))
        return ShortArray(bus.size) { (bus[it] * gain).toInt().toShort() }
    }

    private class Packet(val data: java.nio.ByteBuffer, val timeUs: Long)
    private class Audio(val format: MediaFormat, val packets: List<Packet>)

    private fun encodeAudio(pcm: ShortArray): Audio {
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            codec.configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC); setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val packets = ArrayList<Packet>()
            var format: MediaFormat? = null; var at = 0; var fed = false
            val info = MediaCodec.BufferInfo()
            while (true) {
                if (!fed) {
                    val i = codec.dequeueInputBuffer(5_000)
                    if (i >= 0) {
                        val buf = codec.getInputBuffer(i)!!.order(java.nio.ByteOrder.nativeOrder())
                        val n = min(buf.remaining() / 2, pcm.size - at)
                        buf.asShortBuffer().put(pcm, at, n)
                        fed = at + n >= pcm.size
                        codec.queueInputBuffer(i, 0, n * 2, at * 1_000_000L / RATE, if (fed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        at += n
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 5_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) format = codec.outputFormat
                else if (o >= 0) {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val src = codec.getOutputBuffer(o)!!; src.position(info.offset); src.limit(info.offset + info.size)
                        packets += Packet(java.nio.ByteBuffer.allocateDirect(info.size).apply { put(src); flip() }, info.presentationTimeUs)
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            codec.stop()
            return Audio(checkNotNull(format), packets)
        } finally { codec.release() }
    }

    // ---- sharing ----

    fun share(from: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        from.startActivity(Intent.createChooser(send, "Share the reel"))
    }

    /** Android 10 and up can save without asking for storage access. */
    suspend fun saveToGallery(file: File): Boolean = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < 29) return@withContext false
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, file.name); put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/FaceOff"); put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext false
        runCatching {
            resolver.openOutputStream(uri)!!.use { o -> file.inputStream().use { it.copyTo(o) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        }.onFailure { resolver.delete(uri, null, null) }.isSuccess
    }

    private companion object { const val RATE = 44100 }
}
