package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test

/** Khidki's Phone mode: reading and moving around the phone, not playing. */
class PhoneModeTest {
    private val screens = listOf(1080f to 2400f, 2400f to 1080f)
    private val scrolls = listOf(Act.SCROLL_DOWN, Act.SCROLL_UP)
    private val keys = listOf(Act.BACK, Act.HOME, Act.RECENTS)
    private val phone = Controls.phone(ownMove = true)

    /** To read further down, the finger pushes the page up. */
    @Test fun scrollingDownPushesThePageUp() {
        for ((w, h) in screens) {
            touchesFor(Act.SCROLL_DOWN, w, h, null, null).single().run { assertTrue(y1 < y0 - h * 0.3f); assertEquals(x0, x1, 0f) }
            touchesFor(Act.SCROLL_UP, w, h, null, null).single().run { assertTrue(y1 > y0 + h * 0.3f); assertEquals(x0, x1, 0f) }
        }
    }

    /** A flick made for games would throw a page so far that nobody could follow it. */
    @Test fun aScrollIsSlowerThanAGameSwipe() {
        fun speed(a: Act) = touchesFor(a, 1080f, 2400f, null, null).single().run { kotlin.math.abs(y1 - y0) / ms }
        assertTrue(speed(Act.SCROLL_DOWN) < speed(Act.UP) / 1.5f)
    }

    @Test fun aScrollStaysClearOfTheWindowAndTheEdges() {
        for ((w, h) in screens) for (a in scrolls) for (i in 0..9) for (j in 0..9) {
            val x = (w - 330f) * i / 9; val y = (h - 500f) * j / 9
            val t = touchesFor(a, w, h, null, Area(x, y, x + 330f, y + 500f)).single()
            assertFalse("$a starts on the window at $x,$y", t.x0 in x..x + 330f && t.y0 in y..y + 500f)
            for (v in listOf(t.y0, t.y1)) assertTrue("$a y $v of $h", v in h * 0.05f..h * 0.95f)
            assertTrue("$a x ${t.x0} of $w", t.x0 in w * 0.05f..w * 0.95f)
        }
    }

    /** Back, Home and Recents are asked of Android. They are not touches. */
    @Test fun theKeysTouchNothing() { for (a in keys) assertTrue("$a", touchesFor(a, 1080f, 2400f, null, null).isEmpty()) }

    /** One twitch must not go back twice, and a scroll has to finish before the next thing starts. */
    @Test fun phoneModeWaitsLongerBetweenMoves() {
        assertEquals(MoveBoard.GAP_MS, Controls.SWIPES.gapMs); assertEquals(MoveBoard.GAP_MS, Controls.STICKS.gapMs)
        assertTrue(phone.gapMs >= 700)
        for (a in phone.acts) for (t in touchesFor(a, 1080f, 2400f, null, null)) assertTrue("$a", t.startMs + t.ms <= phone.gapMs - 20)
    }

    /** In a game, a stray move that pressed Home would end the round. */
    @Test fun gamesAreNotOfferedThePhonesKeys() {
        for (c in listOf(Controls.SWIPES, Controls.ONE_TAP, Controls.STICKS)) assertTrue(c.acts.none { it in keys || it in scrolls })
        assertTrue(phone.acts.containsAll(keys + scrolls + Act.NONE)); assertTrue(phone.acts.none { it.button > 0 })
    }

    /** Nothing gets pressed by accident until the player asks for taps, and a laugh does nothing. */
    @Test fun itStartsWithoutTapsAndWithoutTheMouth() {
        for (c in listOf(phone, Controls.phone(ownMove = false))) {
            assertTrue(c.map.values.none { it == Act.TAP || it == Act.DOUBLE })
            assertFalse(BodyMove.MOUTH in c.moves); assertFalse(BodyMove.SMILE in c.moves)
            assertEquals(Act.SCROLL_UP, c.map[BodyMove.TILT_LEFT]); assertEquals(Act.SCROLL_DOWN, c.map[BodyMove.TILT_RIGHT]); assertEquals(Act.BACK, c.map[BodyMove.BROWS])
            assertEquals("every key has one move", 1, c.map.values.count { it == Act.HOME })
        }
        assertEquals(Act.HOME, phone.map[BodyMove.TAUGHT]); assertEquals(Act.HOME, Controls.phone(ownMove = false).map[BodyMove.POUT])
    }

    @Test fun phoneModeSurvivesSaving() {
        for (c in listOf(phone, phone.copy(firm = Firm.EASY), phone.set(BodyMove.POUT, Act.RECENTS), phone.steer(body = true))) assertEquals(c, Controls.decode(c.encode()))
        assertTrue(Controls.decode(phone.encode()).phone); assertFalse(Controls.decode(Controls.SWIPES.encode()).phone); assertFalse(Controls.decode(Controls.STICKS.encode()).phone)
    }

    private val r = java.util.Random(3)
    private fun taught(vararg on: Int): GestureLearner {
        fun face(at: Float) = FloatArray(52) { i -> 0.05f + r.nextFloat() * 0.03f + if (i in on) at else 0f }
        return GestureLearner.train(List(60) { face(0f) }, List(60) { face(0.6f) })
    }

    /** Somebody who taught it their eyebrows would go Back and Home with the same move. */
    @Test fun aTaughtEyebrowRaiseIsNotAMoveOfItsOwn() { assertTrue(taught(3, 4, 5).sameAsBrows()); assertFalse(taught(25).sameAsBrows()); assertFalse(taught(9).sameAsBrows()) }
}
