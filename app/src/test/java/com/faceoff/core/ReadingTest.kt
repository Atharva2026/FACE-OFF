package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test

class ReadingTest {
    private val two = "Left player: raise your eyebrows. Right player: open your mouth wide. As far as you can when you hear the drum, and hold it."

    @Test fun noWordsNeedNoTime() { assertEquals(0L, Reading.ms("")); assertEquals(0L, Reading.ms("  ")) }
    @Test fun moreWordsGetMoreTime() { assertTrue(Reading.ms("Relax your face. Mouth closed.") > Reading.ms("Relax")) }
    @Test fun aShortLineStillStaysLongEnoughToNotice() = assertTrue(Reading.ms("Relax") >= 1000)
    @Test fun eachSentenceGetsABreath() { assertTrue(Reading.ms("Raise it. Hold it.") > Reading.ms("Raise it hold it")) }

    /** The old kite warm-up gave both players 3.5 seconds for this, all in one. */
    @Test fun twoPlayersGetTimeForBothLines() = assertTrue(Reading.ms(two) > 7000)
    /** Three words a second is a brisk speaker. Nobody should need to be faster. */
    @Test fun neverFasterThanBriskSpeech() { for (t in listOf(two, "Now say your name", "Relax your face. Mouth closed.")) assertTrue(t, Reading.ms(t) >= t.split(" ").size * 1000L / 3) }

    /** The web page has the same rule, checked against the same number. */
    @Test fun sameAsTheWebPage() = assertEquals(700L + 5 * 380 + 250, Reading.ms("Relax your face. Mouth closed."))

    @Test fun theClockWaitsForTheWholeLine() {
        val w = Reading.Wait(); assertFalse(w.busy(0))
        w.start("Relax your face. Mouth closed.", 1000, aloud = false); val ms = Reading.ms("Relax your face. Mouth closed.")
        assertTrue(w.busy(1000)); assertTrue(w.busy(1000 + ms - 1)); assertFalse(w.busy(1000 + ms))
    }
    @Test fun aSlowVoiceIsWaitedFor() {
        val w = Reading.Wait(); val ms = Reading.ms("Hold it"); val id = w.start("Hold it", 0, aloud = true)
        assertTrue("still talking", w.busy(ms + 200)); w.said(id); assertFalse(w.busy(ms + 200))
    }
    @Test fun aVoiceThatNeverFinishesDoesNotStopTheGame() { val w = Reading.Wait(); w.start("Hold it", 0, aloud = true); assertFalse(w.busy(Reading.ms("Hold it") * 2 + 1)) }
    @Test fun theEndOfAnOlderLineDoesNotCutTheNewOne() {
        val w = Reading.Wait(); val old = w.start("Hold it", 0, aloud = true); w.start("Hold it", 100, aloud = true); w.said(old)
        assertTrue(w.busy(100 + Reading.ms("Hold it") + 100))
    }
    @Test fun leavingAScreenDropsTheWait() { val w = Reading.Wait(); w.start("Hold it", 0, aloud = true); w.stop(); assertFalse(w.busy(1)) }
}
