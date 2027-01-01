package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test
import java.util.Random

class FaceLockTest {
    private val r = Random(7)
    /** rest: this person's own relaxed face. Two people never rest the same way. */
    private fun face(rest: Map<Int, Float> = emptyMap(), move: Map<Int, Float> = emptyMap(), k: Float = 1f) =
        FloatArray(52) { i -> (0.03f + r.nextGaussian().toFloat() * 0.012f + (rest[i] ?: 0f) + k * (move[i] ?: 0f)).coerceIn(0f, 1f) }

    private val secret = mapOf(9 to 0.7f, 33 to 0.5f, 6 to 0.35f)            // left wink, mouth to the left, cheek puff
    private val owner = mapOf(44 to 0.15f, 45 to 0.15f)
    private val guest = mapOf(1 to 0.2f, 2 to 0.2f, 25 to 0.1f)

    private fun hold(rest: Map<Int, Float>, move: Map<Int, Float>, k: Float = 1f): FaceTake = FaceTake().apply {
        repeat(40) { relax(face(rest)) }
        for (f in 0 until 75) push(f * 33L, face(rest, move, if (f in 20..55) k else 0f))
    }
    private fun lock() = FaceLock.of(hold(owner, secret))!!

    @Test fun theOwnerCanOpenIt() = assertTrue(lock().opens(hold(owner, secret)))

    @Test fun anotherFaceCanOpenItByCopying() {
        val got = lock().match(hold(guest, secret))
        assertTrue("$got", got >= FaceLock.OPENS)
    }

    @Test fun aSmallerCopyStillOpensIt() = assertTrue(lock().opens(hold(guest, secret, 0.6f)))

    @Test fun anotherFaceIsRefused() {
        for (wrong in listOf(mapOf(3 to 0.8f, 4 to 0.7f, 5 to 0.7f), mapOf(25 to 0.9f), mapOf(44 to 0.8f, 45 to 0.8f), mapOf(10 to 0.7f, 39 to 0.5f, 6 to 0.35f)))
            assertFalse("$wrong", lock().opens(hold(guest, wrong)))
    }

    /** Real scores between two people: a good copy got 65%, a weak one 46%, a wrong face 42%. */
    @Test fun theBarSitsBetweenRealCopiesAndRealWrongFaces() {
        assertTrue(FaceLock.OPENS < 0.65f); assertTrue(FaceLock.OPENS > 0.46f)
        assertFalse(lock().opens(hold(guest, secret - 9 - 33)))
    }

    /** The mask shown to the friend starts just before the face does, not at two seconds of nothing. */
    @Test fun theReplayStartsWhenTheFaceDoes() {
        val from = lock().startOf(hold(owner, secret))!!            // the face starts at 660 ms
        assertTrue("$from", from in 300L..700L)
        assertNull(lock().startOf(hold(owner, emptyMap())))
    }

    /** Pulling every face at once must not work. */
    @Test fun aFaceThatDoesEverythingIsRefused() =
        assertFalse(lock().opens(hold(guest, (1..51).filter { it !in GAZE }.associateWith { 0.6f })))

    @Test fun aBarelyMovingFaceIsRefused() = assertFalse(lock().opens(hold(guest, secret, 0.15f)))
    @Test fun doingNothingIsRefused() = assertEquals(0f, lock().match(hold(guest, emptyMap())), 0.05f)

    /** One lucky frame is not a copy. */
    @Test fun aFlashIsNotEnough() {
        val t = FaceTake().apply { repeat(40) { relax(face(guest)) }; for (f in 0 until 75) push(f * 33L, face(guest, secret, if (f == 30) 1f else 0f)) }
        assertFalse(lock().opens(t))
    }

    /** Eyes wander while people read the screen, so where they look never counts. */
    @Test fun lookingAroundChangesNothing() {
        val look = mapOf(13 to 0.8f, 16 to 0.8f)
        assertTrue(lock().opens(hold(guest, secret + look)))
        assertNull(FaceLock.of(hold(owner, look)))
    }

    @Test fun aFaintSecretMakesNoLock() { assertNull(FaceLock.of(hold(owner, secret, 0.08f))); assertNull(FaceLock.of(FaceTake())) }

    @Test fun theHintNamesWhatIsMissingMost() {
        assertEquals(FaceLock.Hint(9, more = true), lock().hint(hold(guest, secret - 9)))
        assertEquals(FaceLock.Hint(25, more = false), lock().hint(hold(guest, secret + (25 to 0.9f))))
    }

    @Test fun theLockShowsItsStrongestParts() = assertEquals(listOf(9, 33, 6), lock().parts.take(3))
}
