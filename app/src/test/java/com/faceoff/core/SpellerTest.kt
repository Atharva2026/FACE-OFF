package com.faceoff.core

import com.faceoff.core.Speller.Key
import com.faceoff.core.Speller.Out
import org.junit.Assert.*
import org.junit.Test

class SpellerTest {
    private val s = Speller()
    /** Types the way a player does: the row first, then the key in it. */
    private fun press(k: Key): Out? { val r = s.rows.indexOfFirst { k in it }; assertTrue("$k is not on the board", r >= 0); assertNull(s.pick(r)); return s.pick(s.rows[r].indexOf(k)) }
    private fun type(word: String) { for (c in word) press(if (c == ' ') Key.Space else Key.Letter(c)) }

    @Test fun firstTheRowThenTheLetter() {
        val r = s.rows.indexOfFirst { Key.Letter('p') in it }
        assertEquals(s.rows.size, s.count); s.pick(r)
        assertEquals(r, s.row); assertEquals(s.rows[r].size, s.count); assertEquals("", s.text)
        s.pick(s.rows[r].indexOf(Key.Letter('p')))
        assertEquals("p", s.text); assertNull(s.row)
    }

    @Test fun everyLetterIsThereOnce() = assertEquals(('a'..'z').toList(), s.rows.flatten().filterIsInstance<Key.Letter>().map { it.c }.filter { it.isLetter() })

    /** Words that start with what is typed save most of the letters. */
    @Test fun aGuessFinishesTheWord() {
        type("wat"); press(Key.Word("water")); assertEquals("water ", s.text)
        type("no"); press(Key.Word("now")); assertEquals("water now ", s.text)
    }

    @Test fun guessesNeverRepeatOrOfferWhatIsAlreadyTyped() {
        for (t in listOf("", "h", "he", "help", "pa", "i need ")) {
            val one = Speller(); for (c in t) one.tap(if (c == ' ') Key.Space else Key.Letter(c))
            val g = one.rows.flatten().filterIsInstance<Key.Word>().map { it.word }
            assertEquals("$t: $g", g.distinct(), g); assertTrue("$t: $g", g.size <= 4 && g.none { it == t.trim().substringAfterLast(' ') })
            val last = t.substringAfterLast(' '); assertTrue("$t: $g", g.all { it.startsWith(last, ignoreCase = true) })
        }
    }

    /** A name somebody saved is a better guess than any word of ours. */
    @Test fun ownPhrasesAreGuessedFirst() {
        val mine = Speller { listOf("Call Sunita") }; mine.tap(Key.Letter('s')); mine.tap(Key.Letter('u'))
        assertEquals(Key.Word("Sunita"), mine.rows.flatten().first { it is Key.Word })
    }

    @Test fun deleteTakesOneLetterAndThenTheSpace() {
        type("go "); press(Key.Delete); assertEquals("go", s.text); press(Key.Delete); assertEquals("g", s.text)
    }

    @Test fun twoSpacesAreOne() { type("go"); s.tap(Key.Space); s.tap(Key.Space); assertEquals("go ", s.text); val e = Speller(); e.tap(Key.Space); assertEquals("", e.text) }

    @Test fun sayingItKeepsItUntilTheNextLetter() {
        type("yes"); assertEquals(Out.SAY, press(Key.Say)); assertEquals("yes", s.text)
        assertEquals(Out.SAY, press(Key.Say))
        type("n"); assertEquals("n", s.text)
    }
    @Test fun afterSayingItAMistakeCanStillBeMended() { type("yes"); press(Key.Say); press(Key.Delete); assertEquals("ye", s.text); type("p"); assertEquals("yep", s.text) }

    /** With nothing typed there is nothing to say, so the lights don't waste a turn on it. */
    @Test fun anEmptyBoardOnlyOffersWhatMakesSense() {
        val all = s.rows.flatten(); assertTrue(Key.Leave in all)
        for (k in listOf(Key.Say, Key.Space, Key.Delete, Key.Keep)) assertFalse("$k", k in all)
        type("a"); assertTrue(s.rows.flatten().containsAll(listOf(Key.Say, Key.Space, Key.Delete, Key.Keep, Key.Leave)))
    }

    @Test fun leavingAndKeepingAreForTheBoardToDo() { assertEquals(Out.LEAVE, press(Key.Leave)); type("hi"); assertEquals(Out.KEEP, press(Key.Keep)); assertEquals("hi", s.text) }

    /** The wrong row lit up. Waiting brings the rows back. */
    @Test fun theWrongRowCanBeLeft() { s.pick(1); s.up(); assertNull(s.row); assertEquals("", s.text); assertEquals(s.rows.size, s.count) }

    /** A tap needs no row, and it must not leave a row half chosen. */
    @Test fun aTapWorksAtOnce() { s.pick(1); s.tap(Key.Letter('z')); assertEquals("z", s.text); assertNull(s.row) }

    @Test fun itStopsAtSixtyLetters() { repeat(80) { s.tap(Key.Letter('a')) }; assertEquals(Speller.LONGEST, s.text.length); s.tap(Key.Word("aaaa")); assertTrue(s.text.length <= Speller.LONGEST) }

    @Test fun itReadsLikeASentence() { assertEquals("I am here", Speller.sentence("i am here ")); assertEquals("Can i".replace(" i", " I"), Speller.sentence("can i")); assertEquals("It is", Speller.sentence("it is")); assertEquals("", Speller.sentence(" ")) }
    @Test fun aLateOldPickIsIgnored() { assertNull(s.pick(99)); assertNull(s.row); assertEquals("", s.text) }
}
