package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test

class StraightFaceTest {
    private fun face(smile: Float, more: Map<Int, Float> = emptyMap()) = FloatArray(52).also { it[44] = smile; it[45] = smile; more.forEach { (i, v) -> it[i] = v } }
    private fun ref(rest: Float = 0.05f) = StraightFace().apply { repeat(60) { relax(face(rest)) } }
    /** When the referee calls it, in ms after the first frame. */
    private fun StraightFace.called(ms: Long, x: (Long) -> FloatArray): Long? = (0..ms step 33).firstOrNull { push(it, x(it)) }

    @Test fun aSmileIsCaught() { val at = ref().called(1000) { face(0.7f) }; assertNotNull(at); assertTrue("$at", at!! in 200..300) }
    @Test fun aStraightFaceIsNot() = assertNull(ref().called(20_000) { face(0.08f) })
    @Test fun aTwitchIsNot() = assertNull(ref().called(3000) { face(if (it in 900..1050) 0.8f else 0.05f) })
    @Test fun twoTwitchesDoNotAddUp() = assertNull(ref().called(3000) { face(if (it % 400 < 150) 0.8f else 0.05f) })

    /** Somebody who rests with a small smile is not losing already, and still gets caught when they laugh. */
    @Test fun aSmileyRestingFaceIsFair() {
        assertNull(ref(0.28f).called(5000) { face(0.33f) })
        assertNotNull(ref(0.28f).called(1000) { face(0.75f) })
    }

    @Test fun otherMovementsAreNotSmiles() = assertNull(ref().called(5000) { face(0.06f, mapOf(3 to 0.9f, 4 to 0.9f, 25 to 0.8f, 38 to 0.8f, 9 to 1f, 10 to 1f)) })
}
