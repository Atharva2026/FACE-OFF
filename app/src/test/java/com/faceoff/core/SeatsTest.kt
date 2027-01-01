package com.faceoff.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeatsTest {
    private fun seat(vararg at: Int) = at
    private fun Seats.see(vararg xs: Float) = assign(xs.toList())

    /** Both players sit towards the left of the picture. Two faces in view means two players seated. */
    @Test fun twoFacesAreBothSeatedEvenWhenTheySitOffCentre() {
        assertArrayEquals(seat(0, 1), Seats(2).see(0.10f, 0.42f))
        assertArrayEquals(seat(0, 1), Seats(2).see(0.15f, 0.34f))
        assertArrayEquals(seat(1, 0), Seats(2).see(0.90f, 0.62f))
    }

    /** The right-hand player drops out for two seconds and comes back to the same place. */
    @Test fun aPlayerWhoComesBackGetsTheirSeatAgain() {
        val s = Seats(2); s.see(0.12f, 0.42f)
        repeat(60) { assertArrayEquals(seat(0, -1), s.see(0.12f)) }
        assertArrayEquals(seat(0, 1), s.see(0.12f, 0.42f))
    }

    /** While the right-hand player is out, someone walking past on the left must not take their seat. */
    @Test fun aPasserByOnTheWrongSideIsNotSeated() {
        val s = Seats(2); s.see(0.35f, 0.75f)
        repeat(30) { s.see(0.35f) }
        assertArrayEquals(seat(0, -1), s.see(0.35f, 0.05f))
    }

    @Test fun oneFaceKeepsItsOwnSeat() {
        val s = Seats(2); s.see(0.30f, 0.70f)
        repeat(30) { assertArrayEquals(seat(-1, 0), s.see(0.70f)) }
    }

    @Test fun oneLuckyFrameIsNotAReturn() {
        val r = SteadyReturn(800)
        for (t in 0..700L step 20) assertFalse(r.push(t, true))
        assertFalse(r.push(720, false))
        assertFalse(r.push(900, true)); assertFalse(r.push(1600, true))
        assertTrue(r.push(1700, true))
    }

    @Test fun anOpenMouthIsNotAtRest() {
        assertTrue(mouthShut(FloatArray(52)))
        assertFalse(mouthShut(FloatArray(52).also { it[25] = 0.6f }))
    }
}
