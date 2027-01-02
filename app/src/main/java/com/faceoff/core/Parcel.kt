package com.faceoff.core

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Base64
import java.util.zip.CRC32

/** Why a code couldn't be opened. Each one has its own answer for the person holding the phone. */
class BadParcel(val why: Why) : Exception(why.name) {
    enum class Why { NOT_OURS, OTHER_KIND, NEWER, DAMAGED }
}

/**
 * Small things that leave one phone and arrive on another as letters: in a QR code, in a link, in a message.
 * A mark, a version, what it is, the thing itself, and a check over all of it. The check finds accidents. It can't
 * stop somebody writing a false one on purpose, so whoever reads a parcel still has to look at every number in it.
 */
object Parcel {
    enum class Kind(val code: Int) { CARD(1), KITE(2), SETUP(3) }
    const val VERSION = 1
    private const val MARK = "Rk8"                              // what the two mark bytes always look like as letters
    private const val LONGEST = 6000

    fun pack(kind: Kind, body: ByteArray, version: Int = VERSION): String {
        val inside = byteArrayOf(0x46, 0x4F, version.toByte(), kind.code.toByte()) + body
        return Base64.getUrlEncoder().withoutPadding().encodeToString(inside + check(inside))
    }

    /** Takes the bare letters, a link with them after the #, or a faceoff: address. */
    fun open(kind: Kind, text: String): ByteArray {
        if (text.length > LONGEST) throw BadParcel(BadParcel.Why.NOT_OURS)
        val code = text.trim().substringAfterLast('#').removePrefix("faceoff:")
        if (!code.startsWith(MARK) || code.any { it !in 'A'..'Z' && it !in 'a'..'z' && it !in '0'..'9' && it != '-' && it != '_' }) throw BadParcel(BadParcel.Why.NOT_OURS)
        fun damaged(): Nothing = throw BadParcel(BadParcel.Why.DAMAGED)
        val all = try { Base64.getUrlDecoder().decode(code) } catch (e: IllegalArgumentException) { damaged() }
        if (all.size < 4) damaged()
        if (all[2].toInt() and 0xFF > VERSION) throw BadParcel(BadParcel.Why.NEWER)
        if (all.size < 8 || Base64.getUrlEncoder().withoutPadding().encodeToString(all) != code) damaged()
        val inside = all.copyOf(all.size - 4)
        if (!check(inside).contentEquals(all.copyOfRange(all.size - 4, all.size))) damaged()
        if (all[3].toInt() != kind.code) throw BadParcel(BadParcel.Why.OTHER_KIND)
        return inside.copyOfRange(4, inside.size)
    }

    private fun check(b: ByteArray): ByteArray = ByteBuffer.allocate(4).putInt(CRC32().apply { update(b) }.value.toInt()).array()

    /** A name as it may be shown: one line, no hidden characters, cut between letters. */
    fun tidy(s: String, bytes: Int): String {
        val line = StringBuilder()
        s.codePoints().forEach { c ->
            val type = Character.getType(c)
            when {
                Character.isWhitespace(c) || Character.isSpaceChar(c) -> if (line.isNotEmpty() && line.last() != ' ') line.append(' ')
                c == 0x200C || c == 0x200D -> line.appendCodePoint(c)                 // these join letters in Hindi and in emoji
                type == Character.CONTROL.toInt() || type == Character.FORMAT.toInt() || type == Character.SURROGATE.toInt() || type == Character.UNASSIGNED.toInt() || type == Character.PRIVATE_USE.toInt() -> Unit
                else -> line.appendCodePoint(c)
            }
        }
        val out = StringBuilder(); var used = 0
        for (c in line.codePoints().toArray()) { val one = String(Character.toChars(c)); val n = one.toByteArray().size; if (used + n > bytes) break; used += n; out.append(one) }
        return out.toString().trim()
    }
}

/** Writes numbers and names one after another. */
class Packer {
    private val out = ByteArrayOutputStream()
    fun u8(v: Int) { out.write(v and 0xFF) }
    fun u16(v: Int) { u8(v shr 8); u8(v) }
    fun f32(v: Float) { val b = v.toRawBits(); u16(b ushr 16); u16(b) }
    fun text(s: String, max: Int) { val b = Parcel.tidy(s, max).toByteArray(); u8(b.size); out.write(b, 0, b.size) }
    fun bytes(): ByteArray = out.toByteArray()
}

/** Reads them back. Anything missing or left over means the parcel is damaged. */
class Unpacker(private val b: ByteArray) {
    private var at = 0
    private fun damaged(): Nothing = throw BadParcel(BadParcel.Why.DAMAGED)
    fun u8(): Int = if (at < b.size) b[at++].toInt() and 0xFF else damaged()
    fun u16(): Int { val h = u8(); return h shl 8 or u8() }
    fun f32(): Float { val h = u16(); return Float.fromBits(h shl 16 or u16()) }
    fun text(max: Int): String {
        val n = u8(); if (n > max || at + n > b.size) damaged()
        val s = try { Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b, at, n)).toString() } catch (e: CharacterCodingException) { damaged() }
        at += n; return Parcel.tidy(s, max)
    }
    /** For numbers that must sit in a range. NaN never does. */
    fun need(ok: Boolean) { if (!ok) damaged() }
    fun done() { if (at != b.size) damaged() }
}
