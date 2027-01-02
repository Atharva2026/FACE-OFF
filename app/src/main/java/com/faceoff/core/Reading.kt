package com.faceoff.core

/** How long people need for an instruction before anything is asked of them. */
object Reading {
    private const val START = 700L; private const val WORD = 380L; private const val BREATH = 250L

    /** Long enough to hear the words spoken, and so long enough to read them. */
    fun ms(text: String): Long {
        val words = text.split(Regex("\\s+")).count { it.isNotEmpty() }
        if (words == 0) return 0
        return START + words * WORD + Regex("[.!?:]\\s").findAll(text).count() * BREATH
    }

    /** Holds a game's clock until the line is over: spoken to the end, and up for long enough to read. */
    class Wait {
        private var id = 0; private var from = 0L; private var need = 0L; private var voice = false
        /** Returns the line's number, to hand back to [said]. */
        @Synchronized fun start(text: String, now: Long, aloud: Boolean): Int { from = now; need = ms(text); voice = aloud; return ++id }
        /** The voice came to the end of this line. */
        @Synchronized fun said(line: Int) { if (line == id) voice = false }
        @Synchronized fun stop() { need = 0; voice = false }
        /** A speech engine that never reports back holds nobody for longer than twice the reading time. */
        @Synchronized fun busy(now: Long): Boolean = (now - from).let { it < need || voice && it < need * 2 }
    }
}
