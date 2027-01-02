package com.faceoff.core

/** One press of a remote: the blinking rate, then light and dark in microseconds, starting with light and ending dark. */
class IrCode(val hz: Int, val pattern: IntArray)

/** The ways common remotes write a number in light. Plain timing, so it can be tested without an infrared lamp. */
object Ir {
    private const val REST = 30_000

    /** A header, then one short flash per bit. The length of the gap after it says 0 or 1. Highest bit first. */
    private fun gaps(hz: Int, head: Int, headGap: Int, flash: Int, zero: Int, one: Int, bits: Long, n: Int): IrCode {
        val p = IntArray(n * 2 + 4); p[0] = head; p[1] = headGap
        for (i in 0 until n) { p[2 + i * 2] = flash; p[3 + i * 2] = if (bits shr (n - 1 - i) and 1L == 1L) one else zero }
        p[n * 2 + 2] = flash; p[n * 2 + 3] = REST
        return IrCode(hz, p)
    }

    fun nec(bits: Long) = gaps(38_000, 9000, 4500, 560, 560, 1690, bits, 32)
    fun samsung(bits: Long) = gaps(38_000, 4500, 4500, 560, 560, 1690, bits, 32)
    fun panasonic(bits: Long) = gaps(37_000, 3456, 1728, 432, 432, 1296, bits, 48)

    /** Here the flash itself is long or short. Sony listens for the same thing three times, 45 ms apart. */
    fun sony(bits: Int): IrCode {
        val p = ArrayList<Int>(); p += 2400; p += 600
        for (i in 11 downTo 0) { p += if (bits shr i and 1 == 1) 1200 else 600; p += 600 }
        p[p.lastIndex] = 45_000 - (p.sum() - p.last())
        return IrCode(40_000, (p + p + p).toIntArray())
    }

    /** Philips. Every bit is a light half and a dark half. [toggle] flips on each press, so a held button and two presses differ. */
    fun rc5(address: Int, command: Int, toggle: Boolean): IrCode {
        val bits = "11" + (if (toggle) "1" else "0") + binary(address, 5) + binary(command, 6)
        return halves(36_000, 889, bits.map { if (it == '1') "01" else "10" }.joinToString("").drop(1))
    }
    fun rc6(address: Int, command: Int, toggle: Boolean): IrCode {
        fun b(s: String) = s.map { if (it == '1') "10" else "01" }.joinToString("")
        return halves(36_000, 444, "11111100" + b("1000") + (if (toggle) "1100" else "0011") + b(binary(address, 8) + binary(command, 8)))
    }
    private fun binary(v: Int, n: Int) = (n - 1 downTo 0).joinToString("") { "${v shr it and 1}" }
    private fun halves(hz: Int, unit: Int, s: String): IrCode {
        val p = ArrayList<Int>(); var i = 0
        while (i < s.length) { var j = i; while (j < s.length && s[j] == s[i]) j++; p += (j - i) * unit; i = j }
        if (s.last() == '1') p += REST else p[p.lastIndex] += REST
        return IrCode(hz, p.toIntArray())
    }

    /** A code somebody typed from a list: eight hex digits of the common NEC kind, where the last byte mirrors the one before. */
    fun typed(text: String): Long? {
        val s = text.trim().lowercase().removePrefix("0x").filter { !it.isWhitespace() && it != '-' && it != ':' }
        if (s.isEmpty() || s.length > 8 || s.any { it !in '0'..'9' && it !in 'a'..'f' }) return null
        return s.toLong(16).takeIf { (it shr 8 and 0xFF) xor (it and 0xFF) == 0xFFL }
    }
}

/** Buttons the app can press for somebody. */
enum class Press { POWER, LOUDER, SOFTER, MUTE, SLOW, FAST }

class Remote private constructor(val brand: String, val fan: Boolean, private val make: (Long, Boolean) -> IrCode, private val codes: Map<Press, Long>, necKind: Boolean) {
    val acts: Set<Press> get() = codes.keys
    /** The codes that follow the NEC rule, for the test. */
    val nec: List<Long> = if (necKind) codes.values.toList() else emptyList()
    fun code(a: Press, toggle: Boolean): IrCode? = codes[a]?.let { make(it, toggle) }

    companion object {
        fun nec(brand: String, fan: Boolean, codes: Map<Press, Long>) = Remote(brand, fan, { c, _ -> Ir.nec(c) }, codes, true)
        internal fun other(brand: String, codes: Map<Press, Long>, make: (Long, Boolean) -> IrCode) = Remote(brand, false, make, codes, false)
    }
}

private fun tv(power: Long, louder: Long, softer: Long, mute: Long) = mapOf(Press.POWER to power, Press.LOUDER to louder, Press.SOFTER to softer, Press.MUTE to mute)

/**
 * Remotes to try, one by one, with a person watching. Makers change codes between models, so none of these is a promise.
 * The fan's come from two hobbyists who recorded their own remotes and agree with each other.
 */
val REMOTES: List<Remote> = listOf(
    Remote.nec("Atomberg fan", true, mapOf(Press.POWER to 0x00CF8976, Press.SLOW to 0x00CFD12E, Press.FAST to 0x00CF11EE)),
    Remote.nec("LG", false, tv(0x20DF10EF, 0x20DF40BF, 0x20DFC03F, 0x20DF906F)),
    Remote.other("Samsung", tv(0xE0E040BF, 0xE0E0E01F, 0xE0E0D02F, 0xE0E0F00F)) { c, _ -> Ir.samsung(c) },
    Remote.other("Sony", tv(0xA90, 0x490, 0xC90, 0x290)) { c, _ -> Ir.sony(c.toInt()) },
    Remote.other("Panasonic", tv(0x40040100BCBD, 0x400401000405, 0x400401008485, 0x400401004C4D)) { c, _ -> Ir.panasonic(c) },
    Remote.nec("Toshiba", false, tv(0x02FD48B7, 0x02FD58A7, 0x02FD7887, 0x02FD08F7)),
    Remote.other("Philips, newer", tv(12, 16, 17, 13)) { c, t -> Ir.rc6(0, c.toInt(), t) },
    Remote.other("Philips, older", tv(12, 16, 17, 13)) { c, t -> Ir.rc5(0, c.toInt(), t) },
)
