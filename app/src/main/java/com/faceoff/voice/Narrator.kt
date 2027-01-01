package com.faceoff.voice

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.Executors
import kotlin.random.Random

/**
 * The on-device language model. It makes up the loser's excuse and nothing else: every fact on screen comes from
 * the race log, in written lines. It lives on one thread of its own and nobody waits for it.
 */
class Narrator(private val context: Context) {
    enum class State { MISSING, LOADING, READY, FAILED }
    var state by mutableStateOf(State.MISSING); private set
    var modelName by mutableStateOf<String?>(null); private set

    /** How long the last answer took, used or not. */
    var lastMs by mutableStateOf(0L); private set

    private val thread = Executors.newSingleThreadExecutor { Thread(it, "narrator") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + thread)
    private var engine: Engine? = null

    val folder: File? get() = context.getExternalFilesDir("models")

    fun load() {
        if (state == State.LOADING || state == State.READY) return
        val file = listOfNotNull(folder, File(context.filesDir, "models"))
            .flatMap { it.listFiles { f -> f.extension == "litertlm" }.orEmpty().toList() }.minByOrNull { it.length() }
        modelName = file?.name
        if (file == null) { state = State.MISSING; return }
        state = State.LOADING
        scope.launch {
            val ok = listOf(Backend.GPU(), Backend.CPU()).any { backend ->
                try {
                    engine = Engine(EngineConfig(modelPath = file.path, backend = backend, cacheDir = context.cacheDir.path)).also { it.initialize() }
                    true
                } catch (e: Throwable) { Log.w(TAG, "model on ${backend.name}", e); engine = null; false }
            }
            withContext(Dispatchers.Main) { state = if (ok) State.READY else State.FAILED }
        }
    }

    /** A fresh excuse, or null when the model is missing, too slow or not funny. */
    suspend fun excuse(enabled: Boolean): String? {
        val e = engine ?: return null
        if (!enabled || state != State.READY) return null
        val from = SystemClock.elapsedRealtime()
        // The call runs on the model's own thread. If it overruns, we stop waiting for it.
        val answer = scope.async { withTimeoutOrNull(BUDGET_MS) { runCatching { tell(e) }.onFailure { Log.w(TAG, "ask", it) }.getOrNull() } }
        return answer.await().also { lastMs = SystemClock.elapsedRealtime() - from; Log.i(TAG, "${it ?: "nothing"} in $lastMs ms") }
    }

    private suspend fun tell(e: Engine): String? {
        repeat(TRIES) {
            val who = Excuse.WHO.random(); val what = Excuse.WHAT.random()
            val config = ConversationConfig(systemInstruction = Contents.of(Excuse.ASK), samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.8, seed = Random.nextInt(1, 1_000_000)))
            val raw = e.createConversation(config).use { chat ->
                val out = StringBuilder(); var done = false
                try { chat.sendMessageAsync("Words: $who, $what\nExcuse:").collect { m -> out.append(m.toString()) }; done = true } finally { if (!done) chat.cancelProcess() }
                out.toString()
            }
            val line = Excuse.accept(raw, who, what)
            Log.i(TAG, "${if (line == null) "refused" else "kept"}: ${raw.trim()}")
            if (line != null) return line
        }
        return null
    }

    fun release() { scope.launch { runCatching { engine?.close() }; engine = null } }

    private companion object { const val TAG = "Narrator"; const val TRIES = 5; const val BUDGET_MS = 8000L }
}

/**
 * A small model mixes up facts and can't write Hinglish, but it can put a parrot and some samosas in one sentence.
 * Two props are dealt each time, so it never tells the same joke, and the answer has to use both.
 */
object Excuse {
    val WHO = listOf("a goat", "a monkey", "a pigeon", "a parrot", "a peacock", "a wedding band", "a traffic policeman", "the chaiwala", "the neighbour", "a cricket team", "a magician", "the postman")
    val WHAT = listOf("pani puri", "cutting chai", "samosas", "jalebi", "a cricket bat", "mangoes", "an umbrella", "a tiffin box", "vada pav", "a selfie", "my helmet", "a ceiling fan")
    const val ASK = "Write one silly excuse for being late, using both words. Under 9 words. Only the excuse.\n" +
        "Words: a camel, ice cream\nExcuse: a camel stole my ice cream\nWords: my uncle, a ladder\nExcuse: my uncle was stuck on a ladder"

    private val label = Regex("^excuse\\s*:\\s*", RegexOption.IGNORE_CASE)
    private val article = Regex("^(an?|the|my) ")
    /** Words from the examples, and ones that turn a silly line dark. */
    private val off = Regex("\\b(camel|ice cream|uncle|ladder|excuse|late|cook\\w*|dead|die[ds]?|kill\\w*|blood|meat|beef|drunk|beer|gun|bomb|sex\\w*|naked)\\b")

    /** null means: not this one, ask again. */
    fun accept(raw: String, who: String, what: String): String? {
        val first = raw.trim().trim('"', '“', '”').lines().first().trim().replace(label, "").trim(' ', '.', ',', '"', '“', '”')
        val line = LineCheck.accept(first, "") ?: return null
        val l = line.lowercase(); val a = who.replace(article, ""); val b = what.replace(article, "")
        val ok = line.split(' ').size in 4..10 && !off.containsMatchIn(l) && a in l && b.removeSuffix("s") in l &&
            !Regex("$a and (an? |the |my )?$b").containsMatchIn(l)             // just lists them
        return if (ok) line.replaceFirstChar { it.uppercase() } else null
    }
}

/** The gate between the model and the audience. */
object LineCheck {
    private val number = Regex("\\d+")
    private val think = Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL)
    private val banned = listOf("ugly", "fat", "face", "chehra", "shakal", "mota", "moti", "kala", "gora", "andha", "langda", "pagal",
        "disab", "stupid", "idiot", "gadha", "ullu", "kutta", "saala", "bloody")

    fun numbersIn(s: String): List<String> = number.findAll(s).map { it.value }.toList()

    /** null means: don't say it, use the written line. */
    fun accept(raw: String, facts: String): String? {
        val line = raw.replace(think, "").trim().lines().firstOrNull { it.isNotBlank() }?.trim()?.trim('"', '“', '”', '*')?.trim() ?: return null
        val known = numbersIn(facts).toSet()
        return line.takeIf {
            it.length in 4..160 && it.split(Regex("\\s+")).size <= 24 && '<' !in it &&
                numbersIn(it).all(known::contains) && it.lowercase().split(Regex("[^\\p{L}]+")).none { w -> banned.any { b -> w == b || (b.length > 4 && w.startsWith(b)) } }
        }
    }
}
