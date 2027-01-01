package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test
import java.util.Random

class LabTest {
    private val r = Random(42)
    private fun face(move: Float = 0f, talk: Float = 0f, signal: Int = 7) = FloatArray(52) { i ->
        (0.05f + r.nextGaussian().toFloat() * 0.01f + (if (i == signal) move * 0.7f else 0f) + (if (i in 25..30) talk * r.nextFloat() * 0.6f else 0f)).coerceIn(0f, 1f)
    }

    private fun teach(signal: Int = 7, strength: Float = 1f): Taught? = TeachRecorder().apply {
        repeat(60) { relax(face()) }
        repeat(60) { talk(it * 33L, face(talk = 1f)) }
        for (a in 0..2) for (f in 0..40) move(a, f * 33L, face(move = strength * (if (f in 10..30) 1f else 0f), signal = signal))
    }.train()

    @Test fun learnsTheMovementAndIgnoresTalking() {
        for (signal in listOf(1, 7, 19, 44)) {
            val t = teach(signal)!!
            assertFalse(t.weak)
            assertEquals(signal, t.topSignals[0].index)
            assertEquals(3, t.caught); assertEquals(0, t.falseTriggers)
            assertTrue(t.learner.value(face(move = 1f, signal = signal)) > 0.8f)
            assertTrue(t.learner.value(face()) < 0.2f)
        }
    }

    /** Eyes swing to one side during every try, with or without a real movement. */
    private fun glance(strength: Float) = TeachRecorder().apply {
        fun x(look: Float, move: Float) = face(move = move, signal = 6).also { it[15] += look; it[14] += look }
        repeat(60) { relax(x(0f, 0f)) }; repeat(60) { talk(it * 33L, face(talk = 1f)) }
        for (a in 0..2) for (f in 0..40) { val on = if (f in 10..30) 1f else 0f; move(a, f * 33L, x(on * 0.7f, on * strength)) }
    }.train()!!

    @Test fun lookingAroundIsIgnoredWhenTheFaceMoves() {
        val t = glance(0.5f)
        assertEquals(6, t.topSignals[0].index); assertFalse(t.gaze); assertFalse(t.weak)
        assertTrue(GAZE.all { t.learner.w[it] == 0.0 })
    }

    @Test fun eyesAloneStillWorkButAreFlagged() { val t = glance(0f); assertTrue(t.gaze); assertFalse(t.weak) }

    @Test fun aTinyWobbleIsWeak() = assertTrue(teach(strength = 0.05f).let { it == null || it.weak })

    @Test fun noMovementIsWeakOrRejected() { val t = teach(strength = 0f); assertTrue(t == null || t.weak) }

    @Test fun identicalFramesNeverProduceAUsableModel() {
        val x = FloatArray(52) { 0.1f }
        val t = TeachRecorder().apply { repeat(20) { relax(x); talk(it * 33L, x); move(0, it * 33L, x) } }.train()
        assertTrue(t == null || t.weak)
    }

    @Test fun tooFewFramesGiveNothing() = assertNull(TeachRecorder().apply { relax(FloatArray(52)) }.train())

    @Test fun seatsSurviveAListSwapAndALostFace() {
        val s = Seats(2)
        assertArrayEquals(intArrayOf(0, 1), s.assign(listOf(0.2f, 0.8f)))
        assertArrayEquals(intArrayOf(1, 0), s.assign(listOf(0.78f, 0.22f)))
        assertArrayEquals(intArrayOf(-1, 0), s.assign(listOf(0.8f)))
        assertArrayEquals(intArrayOf(0, -1), s.assign(listOf(0.24f)))
        assertArrayEquals(intArrayOf(-1, -1), s.assign(emptyList()))
    }

    @Test fun roarNeedsALongLoudNoise() {
        val g = RoarGate(List(100) { 40.0 + (it % 3) })
        for (t in 0L..2000L step 20) assertFalse(g.push(t, 44.0))
        assertFalse(g.push(2020, 70.0)); assertFalse(g.push(2040, 41.0))
        assertEquals(listOf(3160L), (3000L..3400L step 20).filter { g.push(it, 70.0) })
    }

    @Test fun oneEuroSettlesOnASteadySignal() {
        val f = OneEuro(); var v = 0.0
        for (t in 0L..2000L step 33) v = f.filter(t, 0.8)
        assertEquals(0.8, v, 1e-6)
    }
}
