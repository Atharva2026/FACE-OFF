package com.faceoff

import com.faceoff.core.TeachRecorder
import com.faceoff.input.Move
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveTest {
    private fun face(mouth: Float = 0f, brows: Float = 0f) = FloatArray(52) { 0.02f }.also { it[25] += mouth; for (b in 3..5) it[b] += brows }
    private fun lesson(mouth: Float, brows: Float) = TeachRecorder().apply {
        repeat(80) { relax(face()) }
        for (a in 0..2) for (f in 0..70) { val on = if (f in 12..55) 1f else 0f; move(a, f * 33L, face(mouth * on, brows * on)) }
        repeat(100) { talk(it * 33L, face(mouth = if (it % 10 < 5) 0.15f else 0f)) }
    }

    /** What happened in a real race: the player raised their brows while opening their mouth. */
    @Test fun aMouthLessonIgnoresEyebrowsThatMovedToo() {
        val t = lesson(mouth = 0.6f, brows = 0.5f).train(Move.MOUTH.signals)!!
        assertTrue(t.learner.value(face(mouth = 0.6f)) > 0.8f)
        assertTrue(t.learner.value(face(brows = 0.6f)) < 0.2f)
        assertEquals(0, t.falseTriggers)
    }
    @Test fun raisedBrowsAreNotAnOpenMouth() = assertNull(lesson(mouth = 0f, brows = 0.5f).train(Move.MOUTH.signals))

    /** Before anything is learned, each bar follows the movement that player was asked for. */
    @Test fun theBarFollowsTheAskedMovementFromTheStart() {
        assertTrue(Move.MOUTH.rough(face(mouth = 0.6f)) > 0.9f); assertEquals(0f, Move.MOUTH.rough(face(brows = 0.6f)), 0f)
        assertTrue(Move.BROWS.rough(face(brows = 0.6f)) > 0.9f); assertEquals(0f, Move.BROWS.rough(face(mouth = 0.6f)), 0f)
    }
    @Test fun theRaceTellsPlayersWhatToDo() {
        assertEquals("Raise your eyebrows", Move.cue("Brows up"))
        assertEquals("Open your mouth wide", Move.cue("Mouth open"))
        assertEquals("Lip up", Move.cue("Lip up"))
    }
}
