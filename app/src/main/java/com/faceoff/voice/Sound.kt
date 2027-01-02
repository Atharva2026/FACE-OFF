package com.faceoff.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faceoff.core.Reading
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * All sound. Effects are made in code. Commentary lines are turned into sound files once, in the
 * background, so calls play instantly during a race. Recorded clips in assets/clips replace them.
 */
class Sound(private val context: Context) {
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val pool = SoundPool.Builder().setMaxStreams(8).setAudioAttributes(attrs).build()
    private val main = Handler(Looper.getMainLooper())
    private val dir = File(context.cacheDir, "sound").apply { mkdirs() }

    private class Clip(val soundId: Int, val ms: Long, val file: File)
    private val fx = ConcurrentHashMap<Fx, Int>()
    private val clips = ConcurrentHashMap<String, Clip>()
    private val loaded = ConcurrentHashMap.newKeySet<Int>()

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    /** The voice for Latin letters, and one for Hindi letters when the phone has it. */
    private var usual: Voice? = null; private var hindi: Voice? = null
    private val waiting = ArrayDeque<Line>()

    /** The caption on screen: every spoken line is also written down. */
    var caption by mutableStateOf(""); private set
    var clipsReady by mutableStateOf(0); private set
    @Volatile var voiceOn = true
    /** While the room mic listens, the phone keeps quiet so it can't trigger itself. */
    @Volatile var muted = false
    private var busyUntil = 0L
    private var playing: Call? = null
    private val pending = Reading.Wait()
    /** The last instruction isn't over: still being said, or not up for long enough to read. */
    val talking: Boolean get() = pending.busy(SystemClock.elapsedRealtime())
    private var stream = 0
    private var turn = 0

    init {
        pool.setOnLoadCompleteListener { _, id, status -> if (status == 0) loaded += id }
        thread(name = "sound-setup", priority = Thread.MIN_PRIORITY) {
            for (f in Fx.entries) {
                val file = File(dir, "fx_${f.name}_$FX_VERSION.wav")
                if (!file.exists()) Wav.write(file, f.render())
                fx[f] = pool.load(file.path, 1)
            }
            val recorded = runCatching { context.assets.list("clips") }.getOrNull().orEmpty().toSet()
            for (l in LINES) if ("${l.id}.wav" in recorded) {
                val file = File(dir, "rec_${l.id}.wav")
                context.assets.open("clips/${l.id}.wav").use { i -> file.outputStream().use { i.copyTo(it) } }
                addClip(l.id, file)
            }
            main.post { startTts() }
        }
    }

    private fun startTts() {
        tts = TextToSpeech(context) { status ->
            if (status != TextToSpeech.SUCCESS) { Log.w(TAG, "no speech engine"); return@TextToSpeech }
            val t = tts ?: return@TextToSpeech
            // The lines are Hinglish in Latin letters, which an Indian English voice reads best.
            val pick = listOf(Locale("en", "IN"), Locale("hi", "IN"), Locale.ENGLISH).firstOrNull {
                runCatching { t.setLanguage(it) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false)
            } ?: return@TextToSpeech
            runCatching {
                t.voices?.filter { it.locale.language == pick.language && it.locale.country == pick.country && !it.isNetworkConnectionRequired }
                    ?.maxByOrNull { it.quality }?.let { t.voice = it }
            }
            usual = runCatching { t.voice }.getOrNull()
            hindi = runCatching { t.voices?.filter { it.locale.language == "hi" && !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }?.maxByOrNull { it.quality } }.getOrNull()
            t.setSpeechRate(1.12f); t.setPitch(1.05f)
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit
                override fun onDone(id: String?) { main.post { finished(id) } }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { main.post { failed(id) } }
                override fun onError(id: String?, code: Int) { main.post { failed(id) } }
            })
            ttsReady = true
            val key = (t.voice?.name ?: pick.toString()).filter { it.isLetterOrDigit() }
            voiceKey = key
            for (l in LINES) if (!clips.containsKey(l.id)) {
                val f = ttsFile(l)
                if (f.length() > 1000) addClip(l.id, f) else waiting += l
            }
            next()
        }
    }

    private var voiceKey = ""
    private fun ttsFile(l: Line) = File(dir, "tts_${voiceKey}_${l.id}_${l.text.hashCode()}.wav")

    private fun next() {
        val l = waiting.removeFirstOrNull() ?: return
        val part = File(ttsFile(l).path + ".part")
        tune(l.text)                                        // a Hindi phrase may have left its own voice on
        if (tts?.synthesizeToFile(l.text, Bundle(), part, "make:${l.id}") != TextToSpeech.SUCCESS) next()
    }

    private fun failed(id: String?) { if (id?.startsWith(SAY) == true) finished(id) else next() }

    private fun finished(id: String?) {
        if (id?.startsWith(SAY) == true) id.removePrefix(SAY).toIntOrNull()?.let(pending::said)
        if (id?.startsWith("make:") != true) return
        LINES.firstOrNull { it.id == id.removePrefix("make:") }?.let { l ->
            val f = ttsFile(l)
            if (File(f.path + ".part").renameTo(f)) addClip(l.id, f)
        }
        next()
    }

    private fun addClip(id: String, file: File) {
        val ms = Wav.durationMs(file) ?: return
        clips[id] = Clip(pool.load(file.path, 1), ms, file)
        main.post { clipsReady = clips.size }
    }

    fun play(f: Fx, volume: Float = 1f, rate: Float = 1f) {
        if (muted) return
        val id = fx[f] ?: return
        if (id in loaded) pool.play(id, volume, volume, 1, 0, rate)
    }

    /** Says a line for this call, or drops it if something as important is already being said. Returns the line used. */
    fun call(call: Call): Line? {
        val now = SystemClock.elapsedRealtime()
        if (now < busyUntil && (playing?.priority ?: -1) >= call.priority) return null
        val options = LINES.filter { it.call == call }
        val line = options[(turn++ * 7 + call.ordinal) % options.size]
        pool.stop(stream); tts?.stop()
        caption = line.text
        val clip = clips[line.id]
        if (voiceOn && !muted && clip != null && clip.soundId in loaded) {
            stream = pool.play(clip.soundId, 1f, 1f, 2, 0, 1f)
            busyUntil = now + clip.ms
        } else busyUntil = now + 1100
        playing = call
        return line
    }

    private fun inHindi(text: String) = text.any { Character.UnicodeBlock.of(it) == Character.UnicodeBlock.DEVANAGARI }
    /** False when it is written in Hindi letters and no voice on this phone reads them. */
    fun canSay(text: String) = !inHindi(text) || hindi != null
    /** The Indian English voice says nothing at all for Hindi letters. */
    private fun tune(text: String) { val want = (if (inHindi(text)) hindi else null) ?: usual ?: return; runCatching { if (tts?.voice != want) tts?.voice = want } }

    /** For lines that can't be prepared, such as instructions. Between races only. [hold]: games wait until it is over. */
    fun say(text: String, hold: Boolean = true) {
        caption = text
        pool.stop(stream); playing = null; busyUntil = 0
        val aloud = voiceOn && !muted && ttsReady
        val id = if (hold) pending.start(text, SystemClock.elapsedRealtime(), aloud) else { pending.stop(); 0 }
        if (aloud) tune(text)
        if (aloud && tts?.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), "$SAY$id") != TextToSpeech.SUCCESS) pending.said(id)
    }

    /** Said after whatever is being said now. */
    fun add(text: String) {
        caption = text
        if (voiceOn && !muted && ttsReady) tune(text)
        if (voiceOn && !muted && ttsReady) tts?.speak(text, TextToSpeech.QUEUE_ADD, Bundle(), "add")
    }

    fun hush() { pending.stop(); pool.stop(stream); tts?.stop(); busyUntil = 0; playing = null; caption = "" }

    /** Sound files for the highlight reel's audio track. */
    fun fileFor(f: Fx) = File(dir, "fx_${f.name}_$FX_VERSION.wav").takeIf { it.exists() }
    fun fileFor(line: Line) = clips[line.id]?.file

    fun release() { pool.release(); tts?.shutdown(); tts = null }

    private companion object { const val TAG = "Sound"; const val SAY = "say:"; const val FX_VERSION = 3 }
}
