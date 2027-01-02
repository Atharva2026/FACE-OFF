package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class MoveBoardTest {
    /** Eyes 0.2 picture heights apart, turned by [deg], in a picture of this shape. Points are mirrored, as FaceTracker gives them. */
    private fun head(deg: Float, aspect: Float, x: Float = 0.5f): FloatArray {
        val p = FloatArray(478 * 2); val a = Math.toRadians(deg.toDouble())
        val dx = (0.1 * cos(a)).toFloat() / aspect; val dy = (0.1 * sin(a)).toFloat()
        p[33 * 2] = x + dx; p[33 * 2 + 1] = 0.5f - dy        // the player's right eye
        p[263 * 2] = x - dx; p[263 * 2 + 1] = 0.5f + dy      // the player's left eye
        p[1 * 2] = x; p[1 * 2 + 1] = 0.55f
        return p
    }

    @Test fun tiltIsTheSameUprightAndSideways() {
        for (aspect in listOf(4f / 3f, 3f / 4f)) for (deg in listOf(-20f, 0f, 20f)) assertEquals(deg, poseOf(head(deg, aspect), aspect)!!.tilt, 0.1f)
    }

    @Test fun noPointsNoPose() = assertNull(poseOf(FloatArray(10), 1f))
}
