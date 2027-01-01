package com.faceoff.core

import com.faceoff.core.KiteFight.Event
import com.faceoff.core.KiteFight.Phase
import org.junit.Assert.*
import org.junit.Test

class KiteTest {
    /** Plays until [stop], with each player's level taken from the fight itself. */
    private fun play(f: KiteFight, a: (KiteFight) -> Float, b: (KiteFight) -> Float, stop: (Event) -> Boolean = { it == Event.Over }): List<Event> {
        val seen = ArrayList<Event>()
        repeat(100_000) { val e = f.step(16, floatArrayOf(a(f), b(f))); if (e != null) { seen += e; if (stop(e)) return seen } }
        error("never ended")
    }
    private val first: (Event) -> Boolean = { it is Event.Shock || it is Event.Cut || it == Event.Level }

    @Test fun theHigherKiteCuts() {
        val f = KiteFight(1)
        assertEquals(Event.Cut(0), play(f, { it.wire - 0.05f }, { it.wire - 0.2f }, first).last())
        assertArrayEquals(intArrayOf(1, 0), f.score)
    }

    @Test fun touchingTheWireLosesEvenFromAbove() {
        val f = KiteFight(1)
        assertEquals(Event.Shock(listOf(0)), play(f, { it.wire + 0.1f }, { 0.1f }, first).last())
        assertArrayEquals(intArrayOf(0, 1), f.score)
    }

    @Test fun twoBurntKitesScoreNothing() {
        val f = KiteFight(1)
        assertEquals(Event.Shock(listOf(0, 1)), play(f, { 1.2f }, { 1.2f }, first).last())
        assertArrayEquals(intArrayOf(0, 0), f.score)
    }

    @Test fun sameHeightIsADraw() = assertEquals(Event.Level, play(KiteFight(3), { 0.3f }, { 0.305f }, first).last())

    /** The wire is only live while the strings cross, so there is time to come down. */
    @Test fun theWireIsSafeWhileItMoves() {
        val f = KiteFight(5)
        val seen = play(f, { if (it.phase == Phase.SHOW) 1.2f else 0.3f }, { 0.1f }, first)
        assertEquals(listOf(Event.Cross, Event.Cut(0)), seen)
    }

    /** After "all the way up", people need time to come down before the first wire is live. */
    @Test fun theFirstWaitIsLonger() {
        val at = ArrayList<Long>(); val f = KiteFight(4); var t = 0L
        while (at.size < 2) { t += 16; when (f.step(16, floatArrayOf(0.2f, 0.1f))) { Event.Cross -> at += t; Event.Next -> t = 0; else -> Unit } }
        assertTrue("$at", at[0] in 8000..8100); assertTrue("$at", at[1] in 3200..3300)
    }

    @Test fun theAdviceMatchesTheRules() {
        val f = KiteFight(1); play(f, { it.wire - 0.08f }, { it.wire + 0.02f }) { it == Event.Cross }
        assertEquals(KiteFight.Advice.GOOD, f.advice(0)); assertEquals(KiteFight.Advice.DOWN, f.advice(1)); f.height[0] = 0.1f; assertEquals(KiteFight.Advice.UP, f.advice(0))
    }

    @Test fun firstToThreeEndsIt() {
        val f = KiteFight(2); play(f, { it.wire - 0.05f }, { 0.1f })
        assertArrayEquals(intArrayOf(3, 0), f.score); assertEquals(0, f.leader); assertEquals(3, f.round)
    }

    @Test fun itAlwaysEnds() { val f = KiteFight(2); play(f, { 0f }, { 0f }); assertEquals(7, f.round); assertNull(f.leader) }

    @Test fun theWireStaysReachableAndMoves() {
        for (seed in 0 until 200) { val f = KiteFight(seed); var last = -1f
            play(f, { 0f }, { 0f }) { e -> if (e == Event.Cross) { assertTrue(f.wire in KiteFight.LOW..KiteFight.HIGH); assertTrue(kotlin.math.abs(f.wire - last) >= 0.1f); last = f.wire }; e == Event.Over } }
    }

    /** The phone should be beatable, and able to win. */
    @Test fun theBotIsAFairOpponent() {
        fun wins(gap: Float) = (0 until 200).count { seed -> val f = KiteFight(seed); val bot = KiteBot(seed); play(f, { if (it.phase == Phase.SHOW) 0.2f else it.wire - gap }, { bot.level(it, 16) }); f.leader == 0 }
        val good = wins(0.08f); val fair = wins(0.18f); val poor = wins(0.33f)
        assertTrue("good $good", good > 160); assertTrue("fair $fair", fair in 50..160); assertTrue("poor $poor", poor < 50)
    }

    // ---- turning a movement into a height ----

    private fun face(k: Float, move: Map<Int, Float>, rest: Map<Int, Float> = mapOf(1 to 0.1f)) = FloatArray(52) { i -> (rest[i] ?: 0.03f) + k * (move[i] ?: 0f) }
    private val brows = mapOf(3 to 0.5f, 4 to 0.4f, 5 to 0.4f)
    private fun warm(signals: List<Int>, move: Map<Int, Float>) = Reach(signals).apply { repeat(60) { relax(face(0f, move)) }; for (i in 0 until 60) stretch(face((i / 30f).coerceAtMost(1f), move)) }

    @Test fun halfAMovementIsHalfTheHeight() {
        val r = warm(listOf(3, 4, 5), brows); assertTrue(r.finish())
        assertEquals(0f, r.value(face(0f, brows)), 0.02f); assertEquals(0.5f, r.value(face(0.5f, brows)), 0.04f); assertEquals(1f, r.value(face(1f, brows)), 0.04f)
    }
    /** A small movement can fly as high as a big one. */
    @Test fun smallMovementsAreEqual() { val small = brows.mapValues { it.value * 0.35f }; val r = warm(listOf(3, 4, 5), small); assertTrue(r.finish()); assertEquals(1f, r.value(face(1f, small)), 0.05f) }
    @Test fun anyMovementWorks() { val own = mapOf(6 to 0.6f, 39 to 0.4f); val r = warm(emptyList(), own); assertTrue(r.finish()); assertEquals(0.5f, r.value(face(0.5f, own)), 0.05f) }
    @Test fun talkingBarelyLiftsAnEyebrowKite() { val r = warm(listOf(3, 4, 5), brows); r.finish(); assertEquals(0f, r.value(face(1f, mapOf(25 to 0.8f, 38 to 0.6f))), 0.03f) }
    @Test fun noMovementIsToldApart() { assertFalse(warm(listOf(25), brows).finish()); assertFalse(Reach().finish()) }
}
