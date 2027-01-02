package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test

class IrTest {
    /** Reads pulse-distance codes back: header, then a short mark and a short or long gap for each bit. */
    private fun gaps(c: IrCode, bits: Int, long: Int): Long { var v = 0L; for (i in 0 until bits) v = v shl 1 or (if (c.pattern[3 + i * 2] > long) 1L else 0L); return v }
    /** Reads half-bits back as a string of 1 (light) and 0 (dark). */
    private fun halves(p: IntArray, unit: Int) = buildString { p.forEachIndexed { i, us -> repeat(Math.round(us / unit.toFloat())) { append(if (i % 2 == 0) '1' else '0') } } }

    @Test fun necCarriesItsBits() { val c = Ir.nec(0x20DF10EF); assertEquals(38000, c.hz); assertEquals(9000, c.pattern[0]); assertEquals(4500, c.pattern[1]); assertEquals(0x20DF10EFL, gaps(c, 32, 1000)); assertEquals(68, c.pattern.size) }
    @Test fun samsungCarriesItsBits() { val c = Ir.samsung(0xE0E040BF); assertEquals(c.pattern[0], c.pattern[1]); assertEquals(0xE0E040BFL, gaps(c, 32, 1000)) }
    @Test fun panasonicCarriesItsBits() { val c = Ir.panasonic(0x40040100BCBD); assertEquals(0x40040100BCBDL, gaps(c, 48, 800)) }
    @Test fun sonyIsSentThreeTimes() {
        val c = Ir.sony(0xA90); assertEquals(40000, c.hz); val frame = c.pattern.size / 3
        for (n in 0..2) { assertEquals(2400, c.pattern[n * frame]); var v = 0; for (i in 0 until 12) v = v shl 1 or (if (c.pattern[n * frame + 2 + i * 2] > 900) 1 else 0); assertEquals(0xA90, v) }
        assertEquals(45_000, c.pattern.take(frame).sum())
    }
    @Test fun rc5IsManchester() {
        // Power, address 0, command 12: 1 1 T 00000 001100. A one is dark then light.
        for (t in listOf(false, true)) assertEquals("11${if (t) 1 else 0}00000001100".map { if (it == '1') "01" else "10" }.joinToString("").drop(1).trimEnd('0'), halves(Ir.rc5(0, 12, t).pattern, 889).trimEnd('0'))
    }
    @Test fun rc6HasALongToggle() {
        for (t in listOf(false, true)) {
            val bits = "1000".map { if (it == '1') "10" else "01" }.joinToString("") + (if (t) "1100" else "0011") + "0000000000001100".map { if (it == '1') "10" else "01" }.joinToString("")
            assertEquals("111111" + "00" + bits.trimEnd('0'), halves(Ir.rc6(0, 12, t).pattern, 444).trimEnd('0'))
        }
    }
    @Test fun everyRemoteCanBeSent() {
        for (r in REMOTES) for (a in r.acts) for (t in listOf(false, true)) { val c = r.code(a, t)!!; assertTrue(c.pattern.all { it > 0 }); assertTrue(c.pattern.sum() < 2_000_000); assertTrue(c.hz in 30000..56000); assertEquals("ends dark", 0, c.pattern.size % 2) }
        assertTrue(REMOTES.all { Press.POWER in it.acts }); assertTrue(REMOTES.any { it.fan } && REMOTES.any { !it.fan })
    }
    @Test fun aNecButtonAndItsOppositeAgree() { for (r in REMOTES) for (v in r.nec) assertEquals("${r.brand} ${v.toString(16)}", 0xFFL, (v shr 8 and 0xFF) xor (v and 0xFF)) }
    @Test fun typedCodesAreChecked() {
        assertEquals(0x00CF8976L, Ir.typed("00CF8976")); assertEquals(0x00CF8976L, Ir.typed(" 0x cf 89 76 ")); assertEquals(0x20DF10EFL, Ir.typed("20DF-10EF"))
        for (t in listOf("", "hello", "20DF10EE", "123456789", "0x")) assertNull(t, Ir.typed(t))
    }
}
