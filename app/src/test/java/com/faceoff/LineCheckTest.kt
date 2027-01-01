package com.faceoff

import com.faceoff.voice.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LineCheckTest {
    private val facts = "Rickshaw cleared 4 of 5. Scooter cleared 2 of 5. Latest jump was 348 ms late."

    @Test fun keepsALineThatUsesOnlyTheFacts() {
        assertEquals("Scooter 348 ms late, chai pe aaye the kya?", LineCheck.accept("\"Scooter 348 ms late, chai pe aaye the kya?\"\nextra", facts))
        assertEquals("Kya race thi!", LineCheck.accept("<think>\nhmm 99\n</think>\n\nKya race thi!", facts))
    }

    @Test fun rejectsInventedNumbersEvenIfTheDigitsAppearInsideARealOne() {
        assertNull(LineCheck.accept("Scooter 34 ms late!", facts))
        assertNull(LineCheck.accept("Rickshaw won by 9 hurdles", facts))
    }

    @Test fun rejectsRudeEmptyAndRamblingLines() {
        assertNull(LineCheck.accept("Kya shakal hai!", facts)); assertNull(LineCheck.accept("Such an UGLY jump", facts))
        assertNull(LineCheck.accept("   ", facts)); assertNull(LineCheck.accept("<think> still thinking", facts))
        assertNull(LineCheck.accept(List(40) { "chalo" }.joinToString(" "), facts))
        assertNotNull(LineCheck.accept("Fatafat jump, full mileage!", facts))
    }

    @Test fun everyWrittenLinePassesItsOwnCheck() {
        assertTrue(LINES.size >= 40)
        assertEquals(LINES.size, LINES.map { it.id }.toSet().size)
        for (l in LINES) assertNotNull(l.text, LineCheck.accept(l.text, ""))
        assertTrue(Call.entries.all { c -> LINES.any { it.call == c } })
    }

    @Test fun soundEffectsRenderAndRoundTripThroughWav() {
        for (f in Fx.entries) {
            val pcm = f.render()
            assertTrue("${f.name} is audible", pcm.maxOf { kotlin.math.abs(it.toInt()) } > 2000)
            val file = File.createTempFile("faceoff", ".wav"); Wav.write(file, pcm)
            assertArrayEquals(pcm, Wav.read(file)!!.mono)
            assertEquals(pcm.size * 1000L / Wav.RATE, Wav.durationMs(file)); file.delete()
        }
        assertEquals(44100, Wav.resample(Wav.Pcm(24000, ShortArray(24000)), 44100).size)
    }
}
