package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test

class PhrasesTest {
    private val four = Phrases.START

    @Test fun aNewPhraseGoesLast() = assertEquals(four + "I need water", Phrases.add(four, "  I need   water\n"))
    @Test fun nothingAndRepeatsAreNotAdded() { assertEquals(four, Phrases.add(four, "   ")); assertEquals(four, Phrases.add(four, "HELP")) }
    @Test fun thereIsRoomForEight() { var l = four; for (i in 1..9) l = Phrases.add(l, "Phrase $i"); assertEquals(8, l.size) }

    @Test fun aPhraseCanBeChanged() = assertEquals(listOf("Paani", "Call Maa", "Yes", "No"), Phrases.change(four, 1, "Call Maa"))
    /** An emptied field is a slip, not a wish to lose the phrase. */
    @Test fun changingItToNothingOrToAnotherPhraseDoesNothing() { assertEquals(four, Phrases.change(four, 1, " ")); assertEquals(four, Phrases.change(four, 1, "yes")) }
    @Test fun onlyItsCapitalsMayChange() = assertEquals("HELP", Phrases.change(four, 1, "HELP")[1])

    /** The lights need at least one word to stop on. */
    @Test fun theLastOneStays() { var l = four; repeat(6) { l = Phrases.remove(l, 0) }; assertEquals(listOf("No"), l) }

    @Test fun theySurviveSaving() {
        val l = listOf("मुझे पानी चाहिए", "Yes; no, maybe = fine", "No")
        assertEquals(l, Phrases.load(Phrases.save(l)))
        assertEquals(four, Phrases.load(null)); assertEquals(four, Phrases.load("")); assertEquals(four, Phrases.load("\n \n"))
    }

    @Test fun aLongPhraseIsCutBetweenLetters() {
        assertEquals(Phrases.LONGEST, Phrases.tidy("a".repeat(300)).length)
        val smiles = Phrases.tidy("\uD83D\uDE00".repeat(100)); assertEquals(Phrases.LONGEST, smiles.codePointCount(0, smiles.length)); assertFalse(smiles.last().isHighSurrogate())
    }

    /** A long phrase on one line would be too small to read on its plate. */
    @Test fun longPhrasesBreakIntoEvenLines() {
        assertEquals(listOf("Please call", "my mother"), Phrases.lines("Please call my mother", 2))
        assertEquals(listOf("Help"), Phrases.lines("Help", 3))
        for (n in 1..3) assertEquals("I would like to go outside now", Phrases.lines("I would like to go outside now", n).joinToString(" "))
        assertEquals(3, Phrases.lines("I would like to go outside now", 3).size)
    }
}
