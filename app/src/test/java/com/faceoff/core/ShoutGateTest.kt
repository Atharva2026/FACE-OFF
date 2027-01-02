package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.sin

class ShoutGateTest {
    /** Counts shouts in sound measured every 20 ms. */
    private fun count(ms: Long, db: (Long) -> Double): Int { val g = ShoutGate(); return (0..ms step 20).count { g.push(it, db(it)) } }

    @Test fun aShoutCountsOnce() = assertEquals(1, count(4000) { if (it in 2000..2600) 75.0 else 45.0 })
    @Test fun threeShoutsCountThreeTimes() = assertEquals(3, count(6000) { if (it >= 2000 && it < 4100 && (it - 2000) % 700 < 300) 75.0 else 45.0 })
    @Test fun steadyMusicNeverCounts() = assertEquals(0, count(30_000) { 70.0 + 3 * sin(it / 90.0) })
    @Test fun musicStartingCountsAtMostOnce() = assertTrue(count(34_000) { if (it > 4000) 72.0 + 2 * sin(it / 90.0) else 45.0 } <= 1)
    @Test fun aShoutOverMusicCounts() = assertEquals(1, count(8000) { if (it in 5000..5300) 80.0 else 65.0 })
    @Test fun aClapDoesNot() = assertEquals(0, count(4000) { if (it in 2000..2060) 85.0 else 45.0 })
    /** In a silent room ordinary talking is far above the background. */
    @Test fun talkingInAQuietRoomDoesNot() = assertEquals(0, count(6000) { if (it in 2000..4000) 58.0 else 30.0 })
}
