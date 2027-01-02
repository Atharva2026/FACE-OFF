package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test

class HandMovesTest {
    private val aspect = 4f / 3f
    private var t = 1000L
    private val m = HandMoves()
    private val seen = ArrayList<HandMove>()

    private fun hand(x: Float, y: Float = 0.5f, pinch: Float = 1f, spread: Float = 1.9f, size: Float = 0.15f) = Hand(x, y, size, spread, pinch)
    private fun frame(vararg hands: Hand) { t += 33; m.push(t, aspect, hands.toList())?.let { seen += it } }
    private fun hold(ms: Long, vararg hands: Hand) { val end = t + ms; while (t < end) frame(*hands) }
    private fun glide(ms: Long, fromX: Float, fromY: Float, toX: Float, toY: Float, pinch: Float = 1f) {
        val steps = (ms / 33).toInt().coerceAtLeast(1)
        for (i in 1..steps) { val u = i.toFloat() / steps; frame(hand(fromX + (toX - fromX) * u, fromY + (toY - fromY) * u, pinch = pinch)) }
    }
    private fun swipeRight() { frame(hand(0.4f)); glide(130, 0.4f, 0.5f, 0.85f, 0.5f) }

    @Test fun aSwipeRightIsOneMove() {
        swipeRight(); assertEquals(listOf(HandMove.SWIPE_RIGHT), seen)
        hold(500, hand(0.85f)); assertEquals(1, seen.size)             // a hand held still doesn't keep firing
    }

    @Test fun everyDirectionWorks() {
        fun one(tx: Float, ty: Float, want: HandMove) { m.reset(); seen.clear(); t += 1000; frame(hand(0.5f, 0.5f)); glide(130, 0.5f, 0.5f, tx, ty); assertEquals(listOf(want), seen) }
        one(0.1f, 0.5f, HandMove.SWIPE_LEFT); one(0.9f, 0.5f, HandMove.SWIPE_RIGHT)
        one(0.5f, 0.1f, HandMove.SWIPE_UP); one(0.5f, 0.9f, HandMove.SWIPE_DOWN)
    }

    @Test fun aTremblingHandDoesNothing() {
        frame(hand(0.5f))
        repeat(120) { frame(hand(0.5f + if (it % 2 == 0) 0.01f else -0.01f, 0.5f + if (it % 3 == 0) 0.008f else 0f)) }
        assertTrue(seen.isEmpty())
    }

    @Test fun aSlowDriftDoesNotAddUpToASwipe() {
        // A tired arm moving across most of the picture over three seconds is not a swipe.
        frame(hand(0.3f))
        for (i in 1..90) frame(hand(0.3f + i * 0.0055f))
        assertTrue(seen.isEmpty())
    }

    @Test fun twoSwipesNeedARestBetween() {
        swipeRight(); hold(300, hand(0.85f)); glide(130, 0.85f, 0.5f, 0.45f, 0.5f)
        assertEquals(listOf(HandMove.SWIPE_RIGHT, HandMove.SWIPE_LEFT), seen)
    }

    @Test fun aHandThatLeavesAndComesBackNearDoesNotSwipeByAccident() {
        frame(hand(0.3f)); hold(100, hand(0.3f))
        repeat(12) { frame() }                    // no hand for ~400 ms
        frame(hand(0.9f)); hold(200, hand(0.9f))  // appears somewhere else: this is a new rest, not a swipe
        assertTrue(seen.isEmpty())
    }

    @Test fun aPinchTapsOnceAndMustOpenFirst() {
        frame(hand(0.5f, pinch = 0.2f)); frame(hand(0.5f, pinch = 0.2f))
        assertEquals(listOf(HandMove.PINCH), seen)
        hold(400, hand(0.5f, pinch = 0.2f)); assertEquals(1, seen.size)
        hold(100, hand(0.5f, pinch = 1f)); hold(200, hand(0.5f, pinch = 1f))
        frame(hand(0.5f, pinch = 0.2f)); frame(hand(0.5f, pinch = 0.2f))
        assertEquals(2, seen.size)
    }

    @Test fun aPinchDoesNotSwipeAndAClosedFistDoesNotPinch() {
        frame(hand(0.4f, spread = 0.9f, pinch = 0.1f)); hold(100, hand(0.4f, spread = 0.9f, pinch = 0.1f))
        assertTrue(seen.isEmpty())
        m.reset(); seen.clear(); t += 1000
        frame(hand(0.4f, pinch = 0.2f)); frame(hand(0.4f, pinch = 0.2f)); seen.clear()
        glide(130, 0.4f, 0.5f, 0.85f, 0.5f, pinch = 0.2f)
        assertTrue(seen.isEmpty())
    }

    @Test fun theBiggerHandIsTheOneThatCounts() {
        val small = hand(0.3f, size = 0.08f); val big = hand(0.7f, size = 0.2f)
        frame(small, big)
        for (i in 1..5) frame(hand(0.3f + i * 0.1f, size = 0.08f), big)   // the small hand moves, the big one stays
        assertTrue(seen.isEmpty())
    }

    @Test fun easyNeedsASmallerSwipe() {
        fun least(reach: Float): Float {
            for (d in 3..20) {
                val h = HandMoves().apply { this.reach = reach }
                var time = 1000L
                time += 33; h.push(time, aspect, listOf(hand(0.2f)))
                var fired = false
                for (i in 1..5) {
                    time += 33
                    if (h.push(time, aspect, listOf(hand(0.2f + d * 0.01f * i / 5f))) != null) { fired = true; break }
                }
                if (fired) return d * 0.01f
            }
            return 1f
        }
        assertTrue(least(HandMoves.reachOf(Firm.EASY)) < least(HandMoves.reachOf(Firm.FIRM)))
    }
}
