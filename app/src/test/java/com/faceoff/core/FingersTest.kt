package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

/** Android's own rules for joining touches, taken from MotionEventInjector.prepareToContinueOldGesture. */
private class Injector {
    private val open = HashMap<String, Pair<Int, Int>>()
    fun take(pieces: List<Piece>) {
        assertTrue(pieces.isNotEmpty())
        val joined = pieces.filter { !it.fresh }
        if (open.isNotEmpty()) {
            val first = pieces.filter { it.startMs == 0L }
            assertEquals("every finger that is down goes on, and nothing new starts with them", open.keys, first.map { it.key }.toSet())
            for (p in first) { assertFalse(p.fresh); assertEquals(open[p.key], p.x0 to p.y0) }
        } else assertTrue(joined.isEmpty())
        for (p in pieces) { assertTrue(p.ms > 0); assertEquals(Fingers.PIECE_MS, p.startMs + p.ms); assertTrue(p.x0 >= 0 && p.y0 >= 0 && p.x1 >= 0 && p.y1 >= 0); if (p.more) open[p.key] = p.x1 to p.y1 else open.remove(p.key) }
    }
    val down get() = open.keys.toSet()
}

class FingersTest {
    private fun want(k: String, x: Float, y: Float) = Want(k, 300f, 800f, x, y)

    @Test fun aFingerLandsInTheMiddleAndMovesOut() { Fingers().next(listOf(want("L", 340.4f, 760.6f))).single().run { assertTrue(fresh); assertTrue(more); assertEquals(0L, startMs); assertEquals(300 to 800, x0 to y0); assertEquals(340 to 761, x1 to y1) } }
    @Test fun nothingWantedIsNothingSent() { assertTrue(Fingers().next(emptyList()).isEmpty()) }
    @Test fun lettingGoLiftsTheFinger() {
        val f = Fingers(); f.next(listOf(want("L", 340f, 760f)))
        f.next(emptyList()).single().run { assertFalse(more); assertFalse(fresh); assertEquals(340 to 760, x1 to y1) }; assertTrue(f.idle); assertTrue(f.next(emptyList()).isEmpty())
    }
    @Test fun aLostGestureStartsAfresh() { val f = Fingers(); f.next(listOf(want("L", 340f, 760f))); f.dropped(); assertTrue(f.next(listOf(want("L", 340f, 760f))).single().fresh) }

    @Test fun androidAcceptsAnyMixOfFingers() {
        val r = Random(7); val f = Fingers(); val android = Injector()
        repeat(5000) {
            val wants = listOf("L", "R", "1", "2", "3").filter { r.nextFloat() < 0.6f }.map { want(it, r.nextFloat() * 2400 - 50, r.nextFloat() * 1080 - 50) }
            val pieces = f.next(wants); if (pieces.isEmpty()) assertTrue(android.down.isEmpty()) else android.take(pieces)
            assertEquals(wants.map { it.key }.toSet(), android.down)
        }
    }

    @Test fun theWindowGetsOutOfTheWay() {
        val box = Area(0f, 100f, 300f, 450f); val spots = listOf(150f to 300f, 2200f to 900f)
        val (x, y) = clearOf(box, spots, 2400f, 1080f, 20f)!!
        for ((sx, sy) in spots) assertFalse(sx in x - 20..x + 320 && sy in y - 20..y + 370)
        assertTrue(x >= 0 && y >= 0 && x + 300 <= 2400 && y + 350 <= 1080)
        assertNull(clearOf(box, listOf(2200f to 900f), 2400f, 1080f, 20f))
    }

    @Test fun stickControlsSurviveSaving() {
        assertEquals(Controls.STICKS, Controls.decode(Controls.STICKS.encode())); assertTrue(Controls.STICKS.sticks); assertFalse(Controls.decode(Controls.SWIPES.encode()).sticks)
        assertEquals(listOf(Act.NONE, Act.ONE, Act.TWO, Act.THREE), Controls.STICKS.acts); assertTrue(Controls.SWIPES.acts.none { it.button > 0 })
        for (a in Controls.STICKS.acts) assertTrue(touchesFor(a, 2400f, 1080f, null, null).isEmpty())
    }
}
