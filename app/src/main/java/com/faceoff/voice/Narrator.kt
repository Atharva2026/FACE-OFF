package com.faceoff.voice

import android.content.Context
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

/** Only facts from the race log go in, and only numbers that were in them may come out. */
class Facts(val lines: List<String>, val template: String) {
    val text get() = lines.joinToString(" ")
}

class Spoken(val text: String, val fromModel: Boolean)

/**
 * The on-device language model. It lives on one thread of its own, loads in the background and
 * always has a written line ready to take its place.
 */
class Narrator(private val context: Context) {
    enum class State { MISSING, LOADING, READY, FAILED }
    var state by mutableStateOf(State.MISSING); private set
    var modelName by mutableStateOf<String?>(null); private set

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

    suspend fun roast(facts: Facts, enabled: Boolean) = speak(ROAST, facts, enabled, 1500)
    suspend fun coach(facts: Facts, enabled: Boolean) = speak(COACH, facts, enabled, 2500)

    private suspend fun speak(system: String, facts: Facts, enabled: Boolean, budgetMs: Long): Spoken {
        val e = engine
        if (enabled && state == State.READY && e != null) {
            // The call runs on the model's own thread. If it overruns, we stop waiting for it.
            val answer = scope.async { ask(e, system, facts.text, budgetMs) }
            val line = withTimeoutOrNull(budgetMs + 100) { runCatching { answer.await() }.getOrNull() }?.let { LineCheck.accept(it, facts.text) }
            if (line != null) return Spoken(line, true)
        }
        return Spoken(facts.template, false)
    }

    private suspend fun ask(e: Engine, system: String, facts: String, budgetMs: Long): String? {
        val config = ConversationConfig(systemInstruction = Contents.of(system), samplerConfig = SamplerConfig(topK = 40, topP = 0.9, temperature = 0.8))
        return e.createConversation(config).use { chat ->
            val out = StringBuilder()
            val done = withTimeoutOrNull(budgetMs) { chat.sendMessageAsync("$facts /no_think").collect { out.append(it.toString()) }; true }
            if (done == null) { chat.cancelProcess(); null } else out.toString()
        }
    }

    fun release() { scope.launch { runCatching { engine?.close() }; engine = null } }

    private companion object {
        const val TAG = "Narrator"
        const val ROAST = "You are a cheeky Indian cricket-style commentator for a hurdle race between painted vehicles. " +
            "Reply with ONE line, under 14 words, in Hinglish written in Latin letters. Use only the facts given. " +
            "Never joke about looks, faces, bodies or disability."
        const val COACH = "You are a friendly racing coach. Explain in ONE line, under 20 words, in simple Hinglish written in " +
            "Latin letters, why the player lost. Use only the facts given. Never mention looks, faces, bodies or disability."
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
