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

    // ---- which move ----

    private val all = BodyMove.entries.toSet() - setOf(BodyMove.LEAN_LEFT, BodyMove.LEAN_RIGHT, BodyMove.TAUGHT)

    /** Plays a made-up player to the board at 30 pictures a second: rest until it has learned, then [play], timed from 0. */
    private class Rig(moves: Set<BodyMove>, private val fps: Int = 30) {
        val board = MoveBoard(moves, Firm.NORMAL, DefaultSettings); private var t = 10_000L
        val got = ArrayList<Pair<BodyMove, Long>>()
        fun frame(now: Long, tilt: Float = 0f, lean: Float = 0f, shapes: Map<Int, Float> = emptyMap(), seen: Boolean = true) {
            val x = FloatArray(52).also { it[3] = 0.1f; it[25] = 0.05f; shapes.forEach { (i, v) -> it[i] = v } }
            board.push(now, if (seen) Pose(tilt, 0.6f + lean * 0.2f, 0.2f) else null, x, 0f)?.let { got += it to now - t }
        }
        fun play(ms: Long, f: Rig.(Long) -> Unit): List<BodyMove> {
            val step = 1000L / fps
            for (r in 0..MoveBoard.REST_MS + 100 step step) frame(r + 10_000)
            t = 10_000 + MoveBoard.REST_MS + 200
            for (n in 0..ms step step) { at = t + n; f(n) }
            return got.map { it.first }
        }
        var at = 0L
    }
    private fun rig(moves: Set<BodyMove> = all, fps: Int = 30) = Rig(moves, fps)

    @Test fun tiltLeftIsOneSwipeNotMany() = assertEquals(listOf(BodyMove.TILT_LEFT), rig().play(2500) { frame(at, tilt = if (it in 200..2200) 20f else 0f) })
    @Test fun tiltRightIsTheOther() = assertEquals(listOf(BodyMove.TILT_RIGHT), rig().play(2500) { frame(at, tilt = if (it in 200..600) -20f else 0f) })
    @Test fun tiltThereAndBackIsNotTwoMoves() = assertEquals(listOf(BodyMove.TILT_LEFT), rig().play(2500) { frame(at, tilt = when (it) { in 200..600 -> 20f; in 601..900 -> -5f; else -> 0f }) })
    @Test fun aLeanCounts() = assertEquals(listOf(BodyMove.LEAN_RIGHT), rig(setOf(BodyMove.LEAN_LEFT, BodyMove.LEAN_RIGHT)).play(1500) { frame(at, lean = if (it in 200..800) 1.1f else 0f) })

    /** Coming closer or turning to talk changes how wide the eyes look. Neither is a lean to the side. */
    @Test fun leaningInIsNotLeaningSideways() {
        val b = MoveBoard(setOf(BodyMove.LEAN_LEFT, BodyMove.LEAN_RIGHT), Firm.NORMAL, DefaultSettings); val x = FloatArray(52)
        val rest = MoveBoard.REST_MS + 400
        for (t in 0..rest step 33) b.push(t, Pose(0f, 0.6f, 0.2f), x, 0f)
        assertTrue(b.ready)
        for (t in rest + 33..rest + 2600 step 33) assertNull(b.push(t, Pose(0f, 0.6f, if (t < rest + 1100) 0.15f else 0.28f), x, 0f))
    }

    @Test fun aTiltIsCaughtQuickly() {
        for (fps in listOf(15, 30)) { val r = rig(fps = fps); r.play(1000) { frame(at, tilt = (it / 10f).coerceAtMost(20f)) }; assertEquals(1, r.got.size); assertTrue("$fps fps: ${r.got}", r.got[0].second <= 200) }
    }

    @Test fun nothingFiresWhileLearningRest() {
        val b = MoveBoard(all, Firm.NORMAL, DefaultSettings)
        for (t in 0..MoveBoard.REST_MS - 100 step 33) assertNull(b.push(t, Pose(if (t > 800) 20f else 0f, 0.6f, 0.2f), FloatArray(52), 0f))
        assertFalse(b.ready); assertTrue(b.restLeftMs in 1..200)
    }

    @Test fun talkingIsNotAnOpenMouth() = assertEquals(emptyList<BodyMove>(), rig().play(10_000) { frame(at, shapes = mapOf(25 to 0.2f + 0.15f * sin(it / 60.0).toFloat())) })
    @Test fun aWideMouthIs() = assertEquals(listOf(BodyMove.MOUTH), rig().play(1500) { frame(at, shapes = mapOf(25 to if (it in 200..700) 0.75f else 0.05f)) })

    /** Somebody who walks back in leaning over has not asked for a swipe. Once they sit up, they can play again. */
    @Test fun comingBackIntoViewIsNotAMove() {
        assertEquals(emptyList<BodyMove>(), rig().play(3000) { frame(at, tilt = if (it < 1000) 0f else 20f, seen = it !in 300..1300) })
        assertEquals(listOf(BodyMove.TILT_LEFT), rig().play(5000) { frame(at, tilt = if (it in 1000..3000 || it in 3600..4000) 20f else 0f, seen = it !in 300..1300) })
    }

    @Test fun slowSlouchingIsFollowed() = assertEquals(listOf(BodyMove.TILT_LEFT), rig().play(64_000) { frame(at, tilt = (it / 5000f).coerceAtMost(12f) + if (it > 62_000) 20f else 0f) }).also {
        assertEquals(emptyList<BodyMove>(), rig().play(61_000) { frame(at, tilt = (it / 5000f).coerceAtMost(12f)) })
    }

    @Test fun aSlowRealTiltStillCounts() = assertEquals(listOf(BodyMove.TILT_LEFT), rig().play(2500) { frame(at, tilt = (it / 75f).coerceAtMost(20f)) })
    @Test fun twoMovesAtOnceGiveOne() = assertEquals(listOf(BodyMove.BROWS), rig().play(1500) { val on = it in 200..700; frame(at, shapes = mapOf(3 to if (on) 0.9f else 0.1f, 25 to if (on) 0.5f else 0.05f)) })
    /** Changing one control must not make the player sit still again. */
    @Test fun aChangedBoardKeepsTheRest() {
        val r = rig(); r.play(300) { frame(at) }
        assertTrue(MoveBoard(setOf(BodyMove.BROWS), Firm.EASY, DefaultSettings, r.board).ready)
        assertFalse(MoveBoard(all, Firm.EASY, DefaultSettings, MoveBoard(all, Firm.EASY, DefaultSettings)).ready)
    }

    /** The phone gets put down or knocked. After three steady seconds that is how the player sits now. */
    @Test fun aMovedPhoneIsNotStuck() = assertEquals(listOf(BodyMove.TILT_LEFT, BodyMove.TILT_LEFT), rig().play(6000) { frame(at, tilt = when { it < 300 -> 0f; it < 5000 -> 15f; else -> 35f }) })

    /** While the screen turns, a picture or two arrives on its side. */
    @Test fun aSidewaysPictureIsNotAHead() { assertNull(poseOf(head(90f, 4f / 3f), 4f / 3f)); assertNull(poseOf(head(180f, 4f / 3f), 4f / 3f)) }

    @Test fun onlyChosenMovesCount() = assertEquals(emptyList<BodyMove>(), rig(setOf(BodyMove.BROWS)).play(1500) { frame(at, tilt = if (it in 200..700) 20f else 0f) })
}
