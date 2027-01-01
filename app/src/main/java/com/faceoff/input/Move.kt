package com.faceoff.input

/** What the lesson asks a player to do. They can change it, or do something of their own. */
enum class Move(val say: String, val short: String, val signals: List<Int>) {
    BROWS("Raise your eyebrows", "Brows up", listOf(3, 4, 5)),
    MOUTH("Open your mouth wide", "Mouth open", listOf(25)),
    POUT("Push your lips out", "Pout", listOf(32, 38)),
    OWN("Do your own movement", "", emptyList());

    val next get() = entries[(ordinal + 1) % entries.size]

    /** A live level before anything is learned, so the bar answers to this movement from the start. */
    fun rough(shapes: FloatArray): Float = signals.maxOfOrNull { ((shapes[it] - 0.1f) / 0.4f).coerceIn(0f, 1f) } ?: 0f

    companion object {
        /** The words that tell a player what to do, from a saved movement's name. */
        fun cue(movement: String): String = entries.firstOrNull { it.short == movement && it != OWN }?.say ?: movement
    }
}
