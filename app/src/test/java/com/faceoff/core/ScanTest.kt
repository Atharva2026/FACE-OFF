package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test

class ScanTest {
    private fun scan() = WordScan(4, stepMs = 1500).apply { restart(1000) }

    @Test fun eachWordTakesItsTurnAndThenStartsAgain() {
        val s = scan()
        assertEquals(listOf(0, 0, 1, 2, 3, 0), listOf(1000L, 2499L, 2500L, 4000L, 5500L, 7000L).map(s::at))
    }

    @Test fun aMovementPicksTheLitWord() = assertEquals(2, scan().pick(4800))

    /** Nobody can react to a light in under a quarter of a second, so an early movement was meant for the word before. */
    @Test fun aMovementJustAfterTheLightMovesOnMeansTheLastWord() {
        assertEquals(1, scan().pick(4100))
        assertEquals(3, scan().pick(7100))          // also when the lights wrap round
        assertEquals(2, scan().pick(4000 + WordScan.REACTION_MS))
    }

    /** There is no word before the first one on the first pass. */
    @Test fun aMovementRightAtTheStartIsIgnored() = assertNull(scan().pick(1100))

    @Test fun nothingCanBePickedWhileTheWordIsSpoken() {
        val s = scan(); assertEquals(2, s.pick(4800))
        assertNull(s.pick(5600)); assertEquals(2, s.at(5600))
        s.restart(6800)
        assertEquals(0, s.at(6800)); assertEquals(0, s.pick(7400))
    }

    @Test fun theLightsWaitWhileTheFaceIsAway() {
        val s = scan(); s.pause(2000); assertEquals(0, s.at(9000)); assertNull(s.pick(9000))
        s.resume(9000)
        assertEquals(0, s.at(9400)); assertEquals(1, s.at(9500))
    }

    @Test fun changingTheSpeedKeepsTheLitWord() {
        val s = scan(); assertEquals(2, s.at(4500)); s.speed(2200, 4500)
        assertEquals(2, s.at(4500)); assertEquals(2, s.at(6199)); assertEquals(3, s.at(6200))
    }

    /** So the board can give up on a row nobody wants. */
    @Test fun itCountsHowOftenTheLightsWentRound() { val s = scan(); assertEquals(listOf(0, 0, 1, 2), listOf(1000L, 6999L, 7000L, 13_000L).map(s::rounds)) }

    /** A new set of lights gets a moment to be read before the first one starts to run. */
    @Test fun theFirstLightCanWait() {
        val s = WordScan(4, 1500); s.restart(1600)
        assertEquals(0, s.at(1000)); assertEquals(0f, s.progress(1000), 0f); assertEquals(0, s.rounds(1000)); assertNull(s.pick(1500))
        assertEquals(0, s.at(3099)); assertEquals(1, s.at(3100))
    }
}
