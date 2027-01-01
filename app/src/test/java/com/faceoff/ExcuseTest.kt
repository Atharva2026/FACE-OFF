package com.faceoff

import com.faceoff.voice.Excuse
import org.junit.Assert.*
import org.junit.Test

class ExcuseTest {
    private fun tidy(raw: String, a: String = "a parrot", b: String = "samosas") = Excuse.accept(raw, a, b)

    @Test fun keepsTheJokeAndDropsTheLabel() {
        assertEquals("A parrot stole my samosas", tidy("Excuse: a parrot stole my samosas."))
        assertEquals("A parrot stole my samosas", tidy("\"a parrot stole my samosas\"\nExcuse: again"))
        assertEquals("The neighbour took my selfie", tidy("excuse: the neighbour took my selfie", "the neighbour", "a selfie"))
    }

    /** All but the last two are real answers from the model that nobody would laugh at. */
    @Test fun refusesAnswersThatMissTheJoke() {
        for ((raw, a, b) in listOf(
            Triple("Excuse: a pigeon cut my hair for me.", "a pigeon", "a selfie"),
            Triple("excuse: a magician and a selfie made me late, and a ladder.", "a magician", "a selfie"),
            Triple("Excuse: the chaiwala and vada pav stole the food.", "the chaiwala", "vada pav"),
            Triple("Excuse: my uncle was a cricket team and an umbrella at the same time.", "a cricket team", "an umbrella"),
            Triple("a parrot", "a parrot", "samosas"), Triple("", "a parrot", "samosas"))) assertNull(raw, Excuse.accept(raw, a, b))
    }

    @Test fun refusesNumbersAndRudeWords() {
        for (raw in listOf("a parrot stole my 7 samosas", "a stupid parrot stole my samosas", "a parrot cooked the dead samosas")) assertNull(raw, tidy(raw))
    }

    /** Every pair of props has to be able to make a line that passes. */
    @Test fun thePropsNeverClashWithTheChecks() {
        for (a in Excuse.WHO) for (b in Excuse.WHAT) assertNotNull("$a $b", Excuse.accept("$a took $b", a, b))
    }
}
