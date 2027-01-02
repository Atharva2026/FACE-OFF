package com.faceoff.core

import java.util.Random

/** Faces people can be asked to find. [against] is what must not move with it: shutting both eyes isn't a wink. */
enum class Pulled(val say: String, val signals: List<Int>, val upper: Boolean, val against: List<Int> = emptyList()) {
    BROWS_UP("Eyebrows up", listOf(3, 4, 5), true),
    BROWS_DOWN("An angry frown", listOf(1, 2), true),
    WINK_LEFT("A left wink", listOf(9), true, listOf(10)),
    WINK_RIGHT("A right wink", listOf(10), true, listOf(9)),
    WIDE("Eyes wide open", listOf(21, 22), true),
    OPEN("Mouth open", listOf(25), false),
    SMILE("A big smile", listOf(44, 45), false),
    POUT("Lips pushed out", listOf(38), false),
    LEFT("Mouth to the left", listOf(33), false, listOf(39)),
    RIGHT("Mouth to the right", listOf(39), false, listOf(33)),
    CHEEKS("Cheeks puffed up", listOf(6), false),
    NOSE("Nose wrinkled", listOf(50, 51), true),
    SAD("Mouth corners down", listOf(30, 31), false),
    ROLLED("Lips rolled in", listOf(40, 41), false);

    internal fun of(x: FloatArray): Float = mean(x, signals) - mean(x, against)
    private fun mean(x: FloatArray, of: List<Int>): Float { if (of.isEmpty()) return 0f; var s = 0f; for (i in of) s += x[i]; return s / of.size }
}

/** What one person's face can do, measured while they pull every face they know. Not thread-safe. */
class Repertoire {
    private val rest = FloatArray(Pulled.entries.size); private var n = 0
    private val best = Array(Pulled.entries.size) { FloatArray(3) }               // the three strongest frames of each

    fun relax(x: FloatArray) { n++; for (p in Pulled.entries) rest[p.ordinal] += (p.of(x) - rest[p.ordinal]) / n }
    fun pull(x: FloatArray) {
        for (p in Pulled.entries) { val b = best[p.ordinal]; val v = p.of(x) - rest[p.ordinal]; if (v > b[2]) { b[2] = v; b.sortDescending() } }
    }

    /** One lucky frame isn't a face, so the third strongest counts. */
    private fun reach(p: Pulled) = best[p.ordinal][2]
    fun can(p: Pulled) = reach(p) >= FAINT
    /** Enough different faces for a game. */
    val enough: Boolean get() = Pulled.entries.count(::can) >= 2

    /** 0 is their resting face, 1 is as far as they went themselves. */
    fun close(p: Pulled, x: FloatArray): Float = ((p.of(x) - rest[p.ordinal]) / (if (can(p)) reach(p) else USUAL)).coerceIn(0f, 1f)

    private companion object { const val FAINT = 0.22f; const val USUAL = 0.45f }
}

/** The control nobody is told about: one face, or two at once. */
class SecretFace(val parts: List<Pulled>) {
    fun close(who: Repertoire, x: FloatArray): Float { var s = 0f; for (p in parts) s += who.close(p, x); return s / parts.size }
    val say: String get() = parts.joinToString(" and ") { it.say }.lowercase().replaceFirstChar { it.uppercase() }

    companion object {
        private val SAFE = listOf(Pulled.OPEN, Pulled.SMILE, Pulled.BROWS_UP)

        /** The warm-up: what it asks for, and the faces that answer it. The secret is always one of these, so nobody has to guess a face they never knew they made. */
        val ASKED = listOf("Raise your eyebrows" to listOf(Pulled.BROWS_UP), "Open your mouth wide" to listOf(Pulled.OPEN), "Smile big" to listOf(Pulled.SMILE),
            "Push your lips out" to listOf(Pulled.POUT), "Frown, like you're angry" to listOf(Pulled.BROWS_DOWN), "Wink one eye" to listOf(Pulled.WINK_LEFT, Pulled.WINK_RIGHT))
        private val POOL = ASKED.flatMap { it.second }

        /** Only faces everybody here was asked for and has already pulled. Round 3 wants two at once, one from each half of the face. */
        fun pick(random: Random, who: List<Repertoire>, round: Int, used: Set<Pulled> = emptySet()): SecretFace {
            val can = POOL.filter { p -> who.all { it.can(p) } }.ifEmpty { SAFE }
            val fresh = can.filter { it !in used }.ifEmpty { can }
            fun one(of: List<Pulled>) = of[random.nextInt(of.size)]
            if (round >= 3) { val up = can.filter { it.upper }; val low = can.filter { !it.upper }; if (up.isNotEmpty() && low.isNotEmpty()) return SecretFace(listOf(one(up), one(low))) }
            return SecretFace(listOf(one(fresh)))
        }
    }
}

/** One round of looking for it. Whoever holds the secret face first wins. */
class Hunt(lanes: Int = 2) {
    sealed interface Event { data class Found(val lane: Int) : Event; data object Hint : Event; data object Nobody : Event }
    val held = LongArray(lanes)
    var spent = 0L; private set
    private var hinted = false; private var over = false

    /** [close] is how near each player is, 0 to 1. */
    fun step(dt: Long, close: FloatArray): Event? {
        if (over) return null
        spent += dt
        for (i in held.indices) { val c = close[i]; if (c >= HOLD_AT) held[i] += dt else if (c < DROP_AT) held[i] = 0 }
        val done = held.indices.filter { held[it] >= HOLD_MS }
        if (done.isNotEmpty()) { over = true; return Event.Found(done.maxBy { held[it] * 10 + close[it] }) }
        if (spent >= LIMIT_MS) { over = true; return Event.Nobody }
        if (!hinted && spent >= HINT_MS) { hinted = true; return Event.Hint }
        return null
    }

    companion object { const val HOLD_AT = 0.7f; private const val DROP_AT = 0.55f; const val HOLD_MS = 900L; const val HINT_MS = 18_000L; const val LIMIT_MS = 45_000L }
}
