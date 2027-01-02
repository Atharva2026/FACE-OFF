package com.faceoff.core

import com.faceoff.core.BadParcel.Why
import org.junit.Assert.*
import org.junit.Test

class ParcelTest {
    private fun why(block: () -> Unit): Why = try { block(); error("it opened") } catch (e: BadParcel) { e.why }
    private val body = ByteArray(60) { (it * 7).toByte() }

    @Test fun whatGoesInComesOut() = assertArrayEquals(body, Parcel.open(Parcel.Kind.CARD, Parcel.pack(Parcel.Kind.CARD, body)))

    @Test fun itIsSafeInsideALink() = assertTrue(Parcel.pack(Parcel.Kind.KITE, body).all { it.isLetterOrDigit() || it == '-' || it == '_' })

    @Test fun itIsFoundAfterAHashOrAScheme() {
        val code = Parcel.pack(Parcel.Kind.KITE, body)
        for (t in listOf("https://example.test/page/#$code", "faceoff:$code", "  $code\n")) assertArrayEquals(t, body, Parcel.open(Parcel.Kind.KITE, t))
    }

    @Test fun anyChangedLetterIsNoticed() {
        val code = Parcel.pack(Parcel.Kind.CARD, body)
        for (i in 4 until code.length) {                                   // the first letters hold the mark and the version
            val bad = code.replaceRange(i, i + 1, if (code[i] == 'A') "B" else "A")
            assertNotNull("letter $i", why { Parcel.open(Parcel.Kind.CARD, bad) })
        }
    }

    @Test fun aCutOffCodeIsDamaged() { val code = Parcel.pack(Parcel.Kind.CARD, body); for (n in 8 until code.length) assertEquals("$n", Why.DAMAGED, why { Parcel.open(Parcel.Kind.CARD, code.take(n)) }) }

    @Test fun otherPeoplesCodesAreNotOurs() {
        for (t in listOf("", "#", "faceoff:", "https://example.test/menu", "upi://pay?pa=someone", "WIFI:S:home;T:WPA;P:secret;;", "नमस्ते", "A".repeat(50_000), "RgE"))
            assertEquals(t.take(20), Why.NOT_OURS, why { Parcel.open(Parcel.Kind.CARD, t) })
    }

    @Test fun aKiteIsNotACard() = assertEquals(Why.OTHER_KIND, why { Parcel.open(Parcel.Kind.CARD, Parcel.pack(Parcel.Kind.KITE, body)) })

    @Test fun aCodeFromANewerAppSaysSo() = assertEquals(Why.NEWER, why { Parcel.open(Parcel.Kind.CARD, Parcel.pack(Parcel.Kind.CARD, body, version = Parcel.VERSION + 1)) })

    @Test fun readingPastTheEndIsDamageNotACrash() { val u = Unpacker(byteArrayOf(1, 2)); u.u8(); assertEquals(Why.DAMAGED, why { u.u16() }) }
    @Test fun leftoversAreDamage() = assertEquals(Why.DAMAGED, why { Unpacker(byteArrayOf(1, 2)).run { u8(); done() } })

    @Test fun longNamesAreCutBetweenLetters() {
        val p = Packer().apply { text("रिया शर्मा जी", 10) }.bytes()
        val back = Unpacker(p).text(10)
        assertTrue(back, "रिया शर्मा जी".startsWith(back)); assertTrue(back.toByteArray().size <= 10); assertFalse(back.contains('\uFFFD'))
    }
    @Test fun namesLoseLineBreaksAndControls() = assertEquals("Riya S", Unpacker(Packer().apply { text(" Ri\u0000ya\n S\u202E ", 20) }.bytes()).text(20))
}
