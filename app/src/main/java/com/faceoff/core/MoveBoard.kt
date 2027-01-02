package com.faceoff.core

import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Where a head is. [tilt] is in degrees, positive when the top of the head moves to the player's left. [x] is the nose
 * and [eyes] the distance between the outer corners of the eyes, both in picture heights.
 */
class Pose(val tilt: Float, val x: Float, val eyes: Float)

private const val NOSE = 1
private const val RIGHT_EYE = 33
private const val LEFT_EYE = 263

/** [points] are mirrored x,y pairs, so the player's left is on the left. [aspect] is the picture's width over its height. */
fun poseOf(points: FloatArray, aspect: Float): Pose? {
    if (points.size < 478 * 2) return null
    val dx = (points[RIGHT_EYE * 2] - points[LEFT_EYE * 2]) * aspect
    val dy = points[LEFT_EYE * 2 + 1] - points[RIGHT_EYE * 2 + 1]
    val eyes = hypot(dx, dy)
    if (eyes < 0.01f) return null
    return Pose(atan2(dy, dx) * 57.2958f, points[NOSE * 2] * aspect, eyes)
}
