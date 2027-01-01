package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test
import java.util.Random

class RaceTest {
    /** One smooth raise per hurdle, starting `after` ms past the window opening. */
    private fun raises(hurdles: List<Hurdle>, after: Long, rise: Long, top: Float = 1f): List<Sample> =
        (0..Course.endOf(hurdles) step 33).map { t ->
            Sample(t, hurdles.maxOf { h ->
                val p = (t - h.appears - after).toFloat()
                when { p < 0 -> 0f; p < rise -> top * p / rise; p < rise + 200 -> top; p < rise + 500 -> top * (1 - (p - rise - 200) / 300); else -> 0f }
            })
        }

    @Test fun courseIsDeterministicAndSpacedTwoToThreeSeconds() {
        for (seed in 0..300) {
            val h = Course.build(seed, 10)
            assertEquals(h, Course.build(seed, 10))
            assertTrue(h.zipWithNext().all { (a, b) -> b.deadline - a.deadline in 2000..3000 })
            assertTrue(h.all { it.deadline - it.appears == Course.WINDOW_MS })
            assertTrue("first hurdle is fully visible", h[0].deadline - Course.VISIBLE_MS >= 1000)
        }
        assertNotEquals(Course.build(1, 5), Course.build(2, 5))
    }

    @Test fun judgeAlwaysAgreesWithScore() {
        val r = Random(7)
        repeat(3000) { seed ->
            val hurdles = Course.build(seed, 6).withHandicap(r.nextInt(201).toLong())
            val jumps = List(r.nextInt(14)) { r.nextInt(18000).toLong() }.distinct().sorted()
            val v = judge(jumps, hurdles); val s = score(jumps, hurdles)
            assertEquals(s.cleared, v.count { it.fate == Fate.CLEARED })
            assertEquals(s.late, v.count { it.fate == Fate.LATE })
            assertEquals(s.noJump, v.count { it.fate == Fate.NO_JUMP })
        }
    }

    @Test fun liveDetectionMatchesReplay() {
        for (seed in 0..100) {
            val signal = botSignal(seed, Course.build(seed, 8))
            val live = Detector(DefaultSettings)
            assertEquals(signal.mapNotNull { live.push(it) }, detect(signal, DefaultSettings))
        }
    }

    @Test fun cleanPlayerClearsEverything() {
        val h = Course.build(3, 5)
        val log = RaceLog(3, h, listOf(LaneLog("test", DefaultSettings, raises(h, 60, 200))))
        assertEquals(Score(5, 0, 0, 0), log.scoreOf(0))
        assertEquals(5, simulate(log).count { it is Clear })
        assertTrue(rewinds(log, 0).isEmpty())
        assertNull(bestRewind(log, 0))
    }

    @Test fun slowRaiseIsBlamedOnTheSettingAndTheGhostClears() {
        val h = Course.build(11, 5)
        val log = RaceLog(11, h, listOf(LaneLog("slow", Settings(0.85f), raises(h, 100, 700))))
        val r = bestRewind(log, 0)!!
        assertEquals(MissKind.SETTING_LATE, r.kind)
        assertTrue(r.onset!! < r.hurdle.deadline)
        assertTrue(r.jump!! > r.hurdle.deadline)
        assertTrue(r.ghostJump!! in r.hurdle.appears..r.hurdle.deadline)
        assertEquals("You moved in time. The setting was ${r.jump!! - r.hurdle.deadline} ms late.", r.verdictLine())
    }

    @Test fun earlyFireJumpsBeforeTheMovementIsFinished() {
        val h = Course.build(11, 5)
        val log = RaceLog(11, h, listOf(LaneLog("slow", Settings(0.85f), raises(h, 100, 700))))
        val r = bestRewind(log, 0)!!
        val top = r.hurdle.appears + 800                                 // where raises() reaches its full height
        assertTrue("${r.finished} should be just before $top", r.finished!! in top - 70..top + 33)
        assertTrue(r.ghostJump!! < r.finished!!)
    }

    @Test fun finishIsTheTopOfThisMovementNotOfALaterBiggerOne() {
        val signal = listOf(0f, 0.1f, 0.3f, 0.6f, 0.6f, 0.3f, 0.05f, 0.5f, 1f).mapIndexed { i, v -> Sample(i * 100L, v) }
        assertEquals(300L, finish(signal, 100))
        assertNull(finish(signal, 5000))
        assertNull("a wobble is not a movement", finish(listOf(Sample(0, 0f), Sample(100, 0.15f), Sample(200, 0f)), 0))
    }

    /** Real faces often rest well above zero between movements. */
    private fun tense(s: List<Sample>, rest: Float = 0.45f) = s.map { it.copy(v = rest + (1 - rest) * it.v) }

    @Test fun aFaceThatNeverRelaxesStillHasAStartAndAFinish() {
        val h = Course.build(11, 5)
        val log = RaceLog(11, h, listOf(LaneLog("tense", DefaultSettings, tense(raises(h, 200, 200)))))
        for (r in rewinds(log, 0)) {
            assertTrue("began ${r.onset!! - r.hurdle.appears}", r.onset!! - r.hurdle.appears in 130..233)
            assertTrue("finished ${r.finished!! - r.hurdle.appears}", r.finished!! - r.hurdle.appears in 360..433)
        }
        assertTrue(rewinds(log, 0).isNotEmpty())
    }

    @Test fun aTenseFaceThatMovesLateIsNotToldItMovedInTime() {
        val h = Course.build(13, 4)
        val log = RaceLog(13, h, listOf(LaneLog("late", DefaultSettings, tense(raises(h, Course.WINDOW_MS + 80, 100)))))
        assertTrue(rewinds(log, 0).isNotEmpty() && rewinds(log, 0).all { it.kind == MissKind.PLAYER_LATE })
    }

    @Test fun lettingGoOfAnOldExpressionIsNotAMovement() {
        val h = Course.build(14, 1)
        val a = h[0].appears
        // Raised well before the window, held, then relaxed inside it, as in a real recorded race.
        val signal = (0L..Course.endOf(h) step 33).map { t ->
            Sample(t, when { t < a - 900 -> 0.05f; t < a - 800 -> 0.3f; t < a + 200 -> 0.55f; t < a + 400 -> 0.55f - (t - a - 200) / 500f; else -> 0.15f })
        }
        val r = bestRewind(RaceLog(14, h, listOf(LaneLog("held", DefaultSettings, signal))), 0)!!
        assertEquals(MissKind.NO_MOVE, r.kind)
        assertNull(r.finished)
    }

    @Test fun theStartIsWhereTheClimbBeginsNotTheBottomOfALongDip() {
        val dip = listOf(0.5f, 0.3f, 0.2f, 0.205f, 0.21f, 0.215f, 0.22f, 0.4f, 0.7f, 0.7f).mapIndexed { i, v -> Sample(i * 100L, v) }
        assertEquals(600L, moveStart(dip, 800))
    }

    @Test fun aTenseButStillFaceIsNoMovement() {
        val h = Course.build(14, 3)
        val log = RaceLog(14, h, listOf(LaneLog("still", DefaultSettings, (0L..12000L step 33).map { Sample(it, 0.5f + 0.02f * (it % 2)) })))
        assertTrue(rewinds(log, 0).all { it.kind == MissKind.NO_MOVE })
    }

    @Test fun smallMovementIsASettingProblemToo() {
        val h = Course.build(12, 4)
        val log = RaceLog(12, h, listOf(LaneLog("small", DefaultSettings, raises(h, 60, 200, top = 0.45f))))
        assertEquals(MissKind.SETTING_DEAF, bestRewind(log, 0)!!.kind)
    }

    @Test fun latePlayerIsToldSo() {
        val h = Course.build(13, 4)
        val log = RaceLog(13, h, listOf(LaneLog("late", DefaultSettings, raises(h, Course.WINDOW_MS + 150, 120))))
        val r = bestRewind(log, 0)!!
        assertEquals(MissKind.PLAYER_LATE, r.kind)
        assertNull(r.ghostJump)
    }

    @Test fun stillFaceIsNoMovement() {
        val h = Course.build(14, 3)
        val log = RaceLog(14, h, listOf(LaneLog("still", DefaultSettings, (0L..12000L step 33).map { Sample(it, 0.02f) })))
        assertEquals(Score(0, 0, 3, 0), log.scoreOf(0))
        assertEquals(MissKind.NO_MOVE, bestRewind(log, 0)!!.kind)
        assertNull(bestRewind(log, 0)!!.finished)
    }

    @Test fun emptySignalDoesNotCrash() {
        val h = Course.build(15, 3)
        val log = RaceLog(15, h, listOf(LaneLog("nothing", DefaultSettings, emptyList())))
        assertEquals(3, simulate(log).count { it is Crash })
        assertEquals(MissKind.NO_MOVE, bestRewind(log, 0)!!.kind)
        assertNull(lagOf(log, 0))
    }

    @Test fun gridHasSixtyEightSettingsAndTunePicksABestOne() {
        for (seed in 0..60) {
            val h = Course.build(seed, 5); val signal = botSignal(seed, h)
            val grid = tuneGrid(signal, h)
            assertEquals(68, grid.size)
            val pick = tune(signal, h)
            val cell = grid.single { it.settings == pick }
            assertEquals(grid.minOf { it.score.cost }, cell.score.cost)
        }
    }

    @Test fun fairTuneNeverClearsFewerHurdlesThanThePlayersOwnSetting() {
        var differs = 0
        for (seed in 0..60) for (on in listOf(0.2f, 0.4f, 0.6f, 0.9f)) {
            // Half the bot's movement missing, like a player who gives up: where the plain tuner can trade a clear away.
            val h = Course.build(seed, 5); val signal = botSignal(seed, h).map { if (it.t > h[1].deadline) it.copy(v = it.v * 0.3f) else it }
            val mine = Settings(on)
            val own = score(detect(signal, mine), h); val pick = tuneFair(signal, h, mine)
            val fair = score(detect(signal, pick), h)
            assertTrue("seed $seed on $on", fair.cleared >= own.cleared && fair.cost <= own.cost)
            if (pick != tune(signal, h)) differs++
        }
        println("fair tune differed from tune() in $differs of 244 races")
    }

    @Test fun handicapHelpsOnlyTheSlowerPlayerAndIsCapped() {
        assertEquals(listOf(0L, 120L), handicaps(listOf(100, 220)))
        assertEquals(listOf(200L, 0L), handicaps(listOf(900, 100)))
        assertEquals(listOf(0L, 0L), handicaps(listOf(null, 100)))
        assertEquals(listOf(0L), handicaps(listOf(100)))
    }

    @Test fun handicapTurnsALateJumpIntoAClear() {
        val h = Course.build(5, 1); val late = listOf(h[0].deadline + 90)
        assertEquals(1, score(late, h).late)
        assertEquals(1, score(late, h.withHandicap(100)).cleared)
        assertTrue("a handicapped jump still leaves before contact", h[0].deadline + Course.MAX_HANDICAP_MS < contactOf(h[0]))
    }

    @Test fun winnerNeedsMoreClearsThenFewerAccidents() {
        assertEquals(1, winnerOf(listOf(Score(3, 1, 1, 0), Score(4, 1, 0, 9))))
        assertEquals(0, winnerOf(listOf(Score(4, 1, 0, 0), Score(4, 0, 1, 2))))
        assertNull(winnerOf(listOf(Score(4, 1, 0, 1), Score(4, 0, 1, 1))))
    }

    @Test fun codecRoundTripsAndRejectsGarbage() {
        val h = Course.build(21, 5)
        val log = RaceLog(21, h, listOf(LaneLog("Puffed cheeks", Settings(0.4f, leadMs = 80), botSignal(21, h), 120), LaneLog("Bot", DefaultSettings, emptyList())))
        val back = RaceLogCodec.decode(RaceLogCodec.encode(log))!!
        assertEquals(log, back)
        assertEquals(simulate(log), simulate(back))
        assertNull(RaceLogCodec.decode(""))
        assertNull(RaceLogCodec.decode("faceoff 1\nseed x"))
        assertNull(RaceLogCodec.decode(RaceLogCodec.encode(log).take(300)))
    }

    /** Golden test: five saved races must always replay to exactly the same events. */
    @Test fun goldenRacesReplayTheSame() {
        for (i in 1..5) {
            val dir = java.io.File("src/test/resources/golden")
            val race = java.io.File(dir, "race$i.txt"); val events = java.io.File(dir, "race$i.events.txt")
            if (System.getenv("FACEOFF_WRITE_GOLDEN") == "1") {
                val h = Course.build(i * 101, 6)
                val log = RaceLog(i * 101, h, listOf(
                    LaneLog("Golden A", Settings(0.5f + i * 0.05f, leadMs = 40 * (i % 3)), botSignal(i, h)),
                    LaneLog("Golden B", DefaultSettings, botSignal(i + 50, h), 40L * i)))
                dir.mkdirs(); race.writeText(RaceLogCodec.encode(log)); events.writeText(simulate(log).joinToString("\n"))
            }
            assertEquals(events.readText(), simulate(RaceLogCodec.decode(race.readText())!!).joinToString("\n"))
        }
    }
}
