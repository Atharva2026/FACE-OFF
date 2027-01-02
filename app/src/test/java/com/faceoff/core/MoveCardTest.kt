package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test
import java.util.Random

class MoveCardTest {
    private val r = Random(5)
    private fun face(k: Float) = FloatArray(52) { i -> (0.04f + r.nextGaussian().toFloat() * 0.015f + k * when (i) { 3 -> 0.6f; 4, 5 -> 0.45f; else -> 0f }).coerceIn(0f, 1f) }
    private val model = GestureLearner.train(List(60) { face(0f) }, List(25) { face(1f) })
    private val card = MoveCard("Brows up", "Riya", model, Settings(0.35f, 0.5f, 250, 40))

    @Test fun theOtherPhoneReadsTheSameMovement() {
        val got = MoveCard.read(card.code())
        assertEquals("Brows up", got.name); assertEquals("Riya", got.owner); assertEquals(card.settings, got.settings)
        repeat(300) { val x = face(r.nextFloat() * 1.2f); assertEquals(model.value(x), got.model.value(x), 0.01f) }
        assertEquals(model.separation, got.model.separation, 0.02 * model.separation + 0.01)
    }

    @Test fun itJumpsAtTheSameMoments() {
        val got = MoveCard.read(card.code())
        fun run(m: GestureLearner): List<Long> { val q = Random(9); return detect(List(600) { i -> Sample(i * 33L, m.value(FloatArray(52) { s -> (0.04f + q.nextGaussian().toFloat() * 0.015f + (if (i % 60 in 20..32) 1f else 0f) * (if (s == 3) 0.6f else if (s in 4..5) 0.45f else 0f)).coerceIn(0f, 1f) })) }, card.settings) }
        assertEquals(10, run(model).size); assertEquals(run(model), run(got.model))
    }

    @Test fun itFitsASquareThatIsEasyToScan() = assertTrue("${card.code().length}", card.code().length <= 190)

    @Test fun aCardWithNoOwnerIsFine() = assertEquals("", MoveCard.read(MoveCard("Pout", "", model, DefaultSettings).code()).owner)

    @Test fun aBrokenMovementNeverBecomesACard() {
        for (bad in listOf(GestureLearner(DoubleArray(52), 0.0, 0.0, 5.0), GestureLearner(DoubleArray(52) { Double.NaN }, 0.0, 1.0, 5.0), GestureLearner(DoubleArray(10) { 1.0 }, 0.0, 1.0, 5.0)))
            assertThrows(IllegalArgumentException::class.java) { MoveCard("x", "", bad, DefaultSettings).code() }
    }

    /** Somebody could write a code by hand that passes the check but holds nonsense. */
    @Test fun nonsenseInsideAGoodWrapperIsRefused() {
        fun made(scale: Float = 1f, on: Int = 50, lock: Int = 250) = Parcel.pack(Parcel.Kind.CARD, Packer().apply { text("x", 24); text("", 18); f32(scale); f32(0f); u16(500); u8(on); u8(50); u16(lock); u8(0); repeat(78) { u8(200) } }.bytes())
        MoveCard.read(made())
        for (t in listOf(made(scale = Float.NaN), made(scale = -1f), made(scale = 0f), made(on = 0), made(on = 255), made(lock = 65535)))
            assertEquals(BadParcel.Why.DAMAGED, assertThrows(BadParcel::class.java) { MoveCard.read(t) }.why)
    }

    @Test fun oneFreshTryFitsTheMovementToANewCamera() {
        // The other camera sees everything a little smaller and the resting face a little higher.
        fun other(k: Float) = face(k * 0.55f).let { f -> FloatArray(52) { (f[it] + if (it == 3) 0.1f else 0f).coerceAtMost(1f) } }
        val fit = Refit(model); repeat(25) { fit.relax(other(0f)) }; repeat(40) { fit.move(other(if (it in 8..32) 1f else 0f)) }
        val m = fit.finish()!!
        assertEquals(0f, List(20) { m.value(other(0f)) }.average().toFloat(), 0.12f); assertEquals(1f, List(20) { m.value(other(1f)) }.average().toFloat(), 0.12f)
    }

    @Test fun aFreshTryWithNoMovementChangesNothing() { val fit = Refit(model); repeat(25) { fit.relax(face(0f)) }; repeat(40) { fit.move(face(0f)) }; assertNull(fit.finish()) }
    @Test fun aFreshTryNeedsFrames() = assertNull(Refit(model).finish())
}
