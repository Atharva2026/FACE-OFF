package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test

class TouchesTest {
    private val screens = listOf(1080f to 2400f, 2400f to 1080f)
    private val swipes = listOf(Act.LEFT, Act.RIGHT, Act.UP, Act.DOWN)
    private fun each(f: (Act, Float, Float, Area) -> Unit) {
        for ((w, h) in screens) for (a in swipes) for (i in 0..9) for (j in 0..9) { val x = (w - 330f) * i / 9; val y = (h - 500f) * j / 9; f(a, w, h, Area(x, y, x + 330f, y + 500f)) }
    }

    @Test fun swipesGoTheRightWay() {
        for ((w, h) in screens) {
            fun one(a: Act) = touchesFor(a, w, h, null, null).single()
            one(Act.LEFT).run { assertTrue(x1 < x0 - 200); assertEquals(y0, y1, 0f) }; one(Act.RIGHT).run { assertTrue(x1 > x0 + 200); assertEquals(y0, y1, 0f) }
            one(Act.UP).run { assertTrue(y1 < y0 - 200); assertEquals(x0, x1, 0f) }; one(Act.DOWN).run { assertTrue(y1 > y0 + 200); assertEquals(x0, x1, 0f) }
        }
        assertTrue(touchesFor(Act.NONE, 1080f, 2400f, null, null).isEmpty())
    }

    /** A swipe that starts on the floating window would go to the window, not to the game. */
    @Test fun nothingStartsUnderTheWindow() = each { a, w, h, box ->
        for (act in listOf(a, Act.TAP, Act.DOUBLE)) for (t in touchesFor(act, w, h, null, box)) assertFalse("$act ${t.x0},${t.y0}", t.x0 in box.left..box.right && t.y0 in box.top..box.bottom)
    }

    /** Close to an edge, Android would take the swipe for itself. */
    @Test fun swipesStayAwayFromTheEdges() = each { a, w, h, box ->
        for (t in touchesFor(a, w, h, null, box)) { for (x in listOf(t.x0, t.x1)) assertTrue("$a x $x of $w", x in w * 0.05f..w * 0.95f); for (y in listOf(t.y0, t.y1)) assertTrue("$a y $y of $h", y in h * 0.05f..h * 0.95f) }
    }

    /** A new gesture cancels one that is still going. Phone mode has its own gap, in PhoneModeTest. */
    @Test fun aGestureEndsBeforeTheNextCanStart() { for (a in Controls.SWIPES.acts) for (t in touchesFor(a, 1080f, 2400f, null, null)) assertTrue("$a", t.startMs + t.ms <= MoveBoard.GAP_MS - 20) }

    @Test fun tapsLandOnTheMarker() {
        touchesFor(Act.TAP, 1080f, 2400f, 300f to 900f, null).single().run { assertEquals(300f, x0, 0f); assertEquals(900f, y1, 0f) }
        assertEquals(2, touchesFor(Act.DOUBLE, 1080f, 2400f, null, null).size)
    }

    /** With the window left on top of the marker, a tap there would only shut the window. */
    @Test fun aMarkerUnderTheWindowStillWorks() {
        val box = Area(200f, 800f, 530f, 1300f)
        touchesFor(Act.TAP, 1080f, 2400f, 300f to 900f, box).single().run { assertFalse(x0 in box.left..box.right && y0 in box.top..box.bottom) }
    }

    @Test fun controlsSurviveSaving() {
        for (c in listOf(Controls.SWIPES, Controls.ONE_TAP, Controls.SWIPES.steer(body = true).copy(firm = Firm.EASY))) assertEquals(c, Controls.decode(c.encode()))
        assertEquals(Controls.SWIPES, Controls.decode("rubbish")); assertEquals(Controls.SWIPES, Controls.decode(null))
        assertEquals(Act.LEFT, Controls.SWIPES.steer(body = true).map[BodyMove.LEAN_LEFT]); assertNull(Controls.SWIPES.steer(body = true).map[BodyMove.TILT_LEFT])
    }
}
