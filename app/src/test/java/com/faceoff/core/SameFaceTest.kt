package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test
import java.util.Random

class SameFaceTest {
    private val r = Random(8)
    private fun raw(rest: Float, vararg on: Pair<Int, Float>) = FloatArray(52) { i -> (rest + r.nextFloat() * 0.03f + (on.firstOrNull { it.first == i }?.second ?: 0f)).coerceIn(0f, 1f) }
    private val smile = arrayOf(44 to 0.8f, 45 to 0.8f); private val shock = arrayOf(25 to 0.7f, 3 to 0.6f, 21 to 0.3f, 22 to 0.3f); private val wink = arrayOf(9 to 0.7f, 44 to 0.3f)
    private val photos = listOf(raw(0.06f, *smile), raw(0.09f, *shock), raw(0.04f, *wink), raw(0.07f), raw(0.05f, 38 to 0.8f))
    private val usual = SameFace.usual(photos)

    @Test fun eachFaceFindsItsOwnPhoto() {
        val me = raw(0.12f)                                                     // this person rests differently
        for ((n, f) in listOf(smile, shock, wink, arrayOf(), arrayOf(38 to 0.8f)).withIndex()) {
            val now = SameFace.look(raw(0.12f, *f), me)
            assertEquals("$n", n, photos.indices.maxByOrNull { SameFace.alike(now, SameFace.look(photos[it], usual)) })
        }
    }
    @Test fun theSameFaceIsOneAndADifferentFaceIsFarOff() {
        val a = SameFace.look(raw(0f, *smile), FloatArray(52)); assertEquals(1f, SameFace.alike(a, a), 1e-4f)
        assertTrue(SameFace.alike(a, SameFace.look(raw(0f, *shock), FloatArray(52))) < 0.45f)
    }
    @Test fun whereTheyLookDoesNotCount() { val a = raw(0.05f, *smile); val b = a.clone().also { for (i in GAZE) it[i] = 0.9f }; val z = FloatArray(52); assertEquals(1f, SameFace.alike(SameFace.look(a, z), SameFace.look(b, z)), 1e-4f) }
    /** If everyone in the pictures is smiling, a smile must still count as a smile. */
    @Test fun aGalleryFullOfSmilesIsStillSmiling() { val all = List(20) { raw(0.05f, *smile) }; val u = SameFace.usual(all); assertTrue(SameFace.look(all[0], u)[44] > 0.5f) }
    @Test fun aShakyBestDoesNotFlicker() {
        val p = SteadyPick(); assertEquals(0, p.push(0, floatArrayOf(0.8f, 0.7f))); assertEquals(0, p.push(100, floatArrayOf(0.80f, 0.81f))); assertEquals(0, p.push(200, floatArrayOf(0.5f, 0.9f)))
        assertEquals(1, p.push(500, floatArrayOf(0.5f, 0.9f))); assertEquals(0, p.push(600, floatArrayOf(0.5f))); assertNull(p.push(700, FloatArray(0)))
    }
}
