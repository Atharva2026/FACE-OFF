package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot

class SticksTest {
    private val aspect = 4f / 3f
    private val fist = 0.9f; private val flat = 1.9f
    private var t = 1000L
    private val s = Sticks()

    /** Feeds the same hands for [ms], a picture every 33 ms. */
    private fun show(ms: Long, vararg hands: Hand) { val end = t + ms; while (t < end) { t += 33; s.push(t, aspect, hands.toList()) } }
    private fun left(x: Float = 0.3f, y: Float = 0.5f, open: Float = fist) = Hand(x, y, 0.15f, open)
    private fun right(x: Float = 1.0f, y: Float = 0.5f, open: Float = fist) = Hand(x, y, 0.15f, open)
    private fun hold(side: Side) = s.hold(side, t)

    @Test fun anOpenHandHoldsNothing() { show(500, left(open = flat), right(open = flat)); assertNull(hold(Side.LEFT)); assertNull(hold(Side.RIGHT)); assertTrue(s.sees(Side.LEFT, t)) }

    @Test fun aFistGrabsItsOwnStickInTheMiddle() {
        show(300, left())
        val (x, y) = hold(Side.LEFT)!!; assertEquals(0f, x, 0.01f); assertEquals(0f, y, 0.01f); assertNull(hold(Side.RIGHT))
    }

    @Test fun movingTheFistPushesTheStickTheSameWay() {
        show(300, left(), right()); show(400, left(x = 0.3f + 0.2f), right(y = 0.5f - 0.2f))
        hold(Side.LEFT)!!.let { (x, y) -> assertTrue("$x", x > 0.95f); assertEquals(0f, y, 0.05f) }
        hold(Side.RIGHT)!!.let { (x, y) -> assertTrue("$y", y < -0.95f); assertEquals(0f, x, 0.05f) }
    }

    @Test fun aStickNeverLeavesItsRing() { show(300, left()); for (i in 1..20) { show(33, left(x = 0.3f + i * 0.01f, y = 0.5f + i * 0.01f)); val (x, y) = hold(Side.LEFT)!!; assertTrue(hypot(x, y) <= 1.0001f) } }

    /** After a long push, coming back a little must turn the player round at once. */
    @Test fun turningBackDoesNotNeedTheWholeWayBack() {
        show(300, left()); show(400, left(x = 0.6f)); assertTrue(hold(Side.LEFT)!!.first > 0.95f)
        show(400, left(x = 0.6f - 0.2f)); assertTrue(hold(Side.LEFT)!!.first < -0.3f)
    }

    @Test fun aTremblingFistStaysInTheMiddle() { show(300, left()); for (i in 0..30) { show(33, left(x = 0.3f + if (i % 2 == 0) 0.006f else -0.006f)); assertEquals(0f, hold(Side.LEFT)!!.first, 0.001f) } }

    @Test fun openingTheHandLetsGo() { show(300, left()); show(100, left(open = flat)); assertNull(hold(Side.LEFT)) }
    @Test fun oneBadPictureDoesNotLetGo() { show(300, left()); show(33, left(open = flat)); assertNotNull(hold(Side.LEFT)); show(33); assertNotNull(hold(Side.LEFT)); show(66, left()); assertNotNull(hold(Side.LEFT)) }
    @Test fun aHandThatLeavesLetsGo() { show(300, left(), right()); show(300, right()); assertNull(hold(Side.LEFT)); assertNotNull(hold(Side.RIGHT)) }
    @Test fun aCameraThatStopsLetsGo() { show(300, left()); assertNotNull(hold(Side.LEFT)); assertNull(s.hold(Side.LEFT, t + 1000)) }

    /** A lone fist that crosses the middle is still the same hand. */
    @Test fun aHeldStickStaysWithItsHand() {
        show(300, left(x = 0.55f)); for (i in 0..10) show(33, left(x = 0.55f + i * 0.03f))
        assertNotNull(hold(Side.LEFT)); assertNull(hold(Side.RIGHT))
    }

    @Test fun theSameHandSeenTwiceIsOneHand() { show(300, left(), left(x = 0.31f)); assertNotNull(hold(Side.LEFT)); assertNull(hold(Side.RIGHT)) }

    /** After a real touch, a fist that is still closed must not grab again by itself. */
    @Test fun afterLettingGoTheHandMustOpenFirst() {
        show(300, left()); s.letGo(); show(500, left()); assertNull(hold(Side.LEFT))
        show(100, left(open = flat)); show(300, left()); assertNotNull(hold(Side.LEFT))
    }

    @Test fun aSmallerReachNeedsASmallerMove() {
        val easy = Sticks().apply { reach = Sticks.reachOf(Firm.EASY) }; val firm = Sticks().apply { reach = Sticks.reachOf(Firm.FIRM) }
        fun push(k: Sticks): Float { var at = 0L; repeat(10) { at += 33; k.push(at, aspect, listOf(left())) }; repeat(20) { at += 33; k.push(at, aspect, listOf(left(x = 0.36f))) }; return k.hold(Side.LEFT, at)!!.first }
        assertTrue(push(easy) > push(firm) + 0.2f)
    }

    /** A hand built from bones: [curl] 0 is flat, 1 is a fist. */
    private fun bones(curl: Float): FloatArray {
        val w = FloatArray(63)
        fun put(i: Int, x: Float, y: Float) { w[i * 3] = x; w[i * 3 + 1] = y }
        for (f in 0..3) { val x = -0.03f + f * 0.02f; put(5 + f * 4, x, -0.09f); put(8 + f * 4, x, -0.17f + curl * 0.10f) }
        return w
    }
    @Test fun aFistIsToldFromAFlatHand() {
        val flatImage = FloatArray(42).also { for (i in listOf(5, 9, 13, 17)) { it[i * 2] = 0.5f; it[i * 2 + 1] = 0.3f }; it[0] = 0.5f; it[1] = 0.5f }
        assertTrue(handOf(flatImage, bones(0f), aspect)!!.spread > Sticks.OPEN); assertTrue(handOf(flatImage, bones(1f), aspect)!!.spread < Sticks.SHUT)
        assertEquals(0.2f, handOf(flatImage, bones(1f), aspect)!!.size, 0.01f)
        assertNull(handOf(FloatArray(0), FloatArray(0), aspect)); assertNull(handOf(FloatArray(42), FloatArray(63), aspect))
    }
}
