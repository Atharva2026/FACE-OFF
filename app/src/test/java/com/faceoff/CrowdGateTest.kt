package com.faceoff

import com.faceoff.extras.CrowdGate
import org.junit.Assert.*
import org.junit.Test

class CrowdGateTest {
    @Test fun needsFortyPercentWithinFourHundredMs() {
        val g = CrowdGate(); (1..10).forEach(g::join)
        assertEquals(4, g.needed)
        assertFalse(g.tap(1, 1000)); assertFalse(g.tap(2, 1100)); assertFalse(g.tap(3, 1200))
        assertTrue(g.tap(4, 1399))
    }
    @Test fun oldTapsAndOneFastThumbDoNotCount() {
        val g = CrowdGate(); (1..10).forEach(g::join)
        repeat(20) { assertFalse(g.tap(1, 1000L + it)) }
        g.tap(2, 1100); g.tap(3, 1200)
        assertFalse(g.tap(4, 1700))
    }
    @Test fun strangersAndLeaversDoNotCount() {
        val g = CrowdGate(); g.join(1); g.join(2); g.join(3)
        assertFalse(g.tap(99, 10)); g.tap(1, 10); g.leave(1)
        assertEquals(2, g.connected); assertTrue(g.tap(2, 20))
    }
}
