package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test
import java.util.Random

class SecretFaceTest {
    private val r = Random(3)
    private fun face(vararg on: Pair<Int, Float>, rest: Float = 0.05f) = FloatArray(52) { i -> (rest + r.nextFloat() * 0.02f + (on.firstOrNull { it.first == i }?.second ?: 0f)).coerceAtMost(1f) }
    private fun person(vararg faces: Pulled, reach: Float = 0.7f) = Repertoire().apply {
        repeat(30) { relax(face()) }
        for (f in faces) repeat(12) { pull(face(*f.signals.map { it to reach }.toTypedArray())) }
    }

    @Test fun onlyFacesBothPeopleCanPullAreUsed() {
        val a = person(Pulled.BROWS_UP, Pulled.SMILE, Pulled.OPEN); val b = person(Pulled.SMILE, Pulled.OPEN, Pulled.WINK_LEFT)
        for (seed in 0 until 200) for (round in 1..3) for (p in SecretFace.pick(Random(seed.toLong()), listOf(a, b), round).parts) assertTrue("$p", p in listOf(Pulled.SMILE, Pulled.OPEN))
    }

    /** A face made by accident, such as a wrinkled nose during a frown, would be a secret nobody could find. */
    @Test fun theSecretIsAlwaysAFaceTheWarmUpAskedFor() {
        val a = person(*Pulled.entries.toTypedArray()); val asked = SecretFace.ASKED.flatMap { it.second }
        for (seed in 0 until 300) for (round in 1..3) for (p in SecretFace.pick(Random(seed.toLong()), listOf(a), round).parts) assertTrue("$p", p in asked)
    }

    @Test fun theSameSecretDoesNotComeTwice() {
        val a = person(*Pulled.entries.toTypedArray())
        repeat(50) { s -> val q = Random(s.toLong()); val one = SecretFace.pick(q, listOf(a), 1); val two = SecretFace.pick(q, listOf(a), 2, one.parts.toSet()); assertNotEquals(one.parts, two.parts) }
    }

    @Test fun theLastRoundMixesTwoPartsOfTheFace() {
        val a = person(*Pulled.entries.toTypedArray())
        repeat(50) { s -> val p = SecretFace.pick(Random(s.toLong()), listOf(a), 3).parts; assertEquals(2, p.size); assertEquals(1, p.count { it.upper }) }
    }

    @Test fun someoneWhoBarelyMovesStillGetsAGame() {
        val a = Repertoire().apply { repeat(30) { relax(face()) }; repeat(60) { pull(face()) } }
        assertFalse(a.enough); assertEquals(1, SecretFace.pick(Random(1), listOf(a), 1).parts.size)
    }

    @Test fun closenessFollowsEachPersonsOwnReach() {
        val small = person(Pulled.SMILE, reach = 0.35f); val big = person(Pulled.SMILE, reach = 0.9f); val s = SecretFace(listOf(Pulled.SMILE))
        assertEquals(1f, s.close(small, face(44 to 0.35f, 45 to 0.35f)), 0.1f); assertEquals(1f, s.close(big, face(44 to 0.9f, 45 to 0.9f)), 0.1f)
        assertEquals(0f, s.close(big, face()), 0.08f); assertEquals(0f, s.close(big, face(3 to 0.8f)), 0.08f)
    }

    @Test fun shuttingBothEyesIsNotAWink() {
        val a = person(Pulled.WINK_LEFT); val s = SecretFace(listOf(Pulled.WINK_LEFT))
        assertTrue(s.close(a, face(9 to 0.7f)) > 0.8f); assertTrue(s.close(a, face(9 to 0.7f, 10 to 0.7f)) < 0.2f)
    }

    @Test fun halfOfAPairIsHalfTheWay() {
        val a = person(Pulled.BROWS_UP, Pulled.OPEN); val s = SecretFace(listOf(Pulled.BROWS_UP, Pulled.OPEN))
        assertEquals(0.5f, s.close(a, face(25 to 0.7f)), 0.1f)
        assertTrue(s.close(a, face(25 to 0.7f)) < Hunt.HOLD_AT)
    }

    @Test fun theFirstToHoldItWins() {
        val h = Hunt(); var t = 0L
        while (true) { t += 16; val e = h.step(16, floatArrayOf(if (t > 3000) 0.9f else 0.2f, if (t > 2000 && t < 2500) 0.95f else 0.3f)); if (e != null) { assertEquals(Hunt.Event.Found(0), e); break } }
        assertTrue("$t", t in 3000 + Hunt.HOLD_MS..3050 + Hunt.HOLD_MS)
    }
    @Test fun aBlinkInTheSignalDoesNotLoseTheHold() {
        val h = Hunt(); var t = 0L; var e: Hunt.Event? = null
        while (e == null && t < 5000) { t += 16; e = h.step(16, floatArrayOf(if (t in 400..450) 0.66f else 0.9f, 0f)) }
        assertEquals(Hunt.Event.Found(0), e); assertTrue(t < 1200)
    }
    @Test fun aHintComesLateAndThenItEnds() {
        val h = Hunt(); val seen = ArrayList<Pair<Long, Hunt.Event>>(); var t = 0L
        while (seen.lastOrNull()?.second != Hunt.Event.Nobody) { t += 16; h.step(16, floatArrayOf(0.3f, 0.3f))?.let { seen += t to it } }
        assertEquals(listOf(Hunt.Event.Hint, Hunt.Event.Nobody), seen.map { it.second }); assertTrue(seen[0].first >= Hunt.HINT_MS); assertTrue(seen[1].first >= Hunt.LIMIT_MS)
        assertNull(h.step(16, floatArrayOf(1f, 1f)))
    }
}
