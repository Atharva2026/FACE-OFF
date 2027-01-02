package com.faceoff.core

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A taught movement that fits on a card: which face signals count and how much, where rest and the full movement
 * are, and the setting auto-tune found. It holds no picture, and a name only if somebody typed one.
 */
class MoveCard(val name: String, val owner: String, val model: GestureLearner, val settings: Settings) {
    fun code(): String = Parcel.pack(Parcel.Kind.CARD, Packer().also(::write).bytes())

    /** Only the movement, for anything that carries one along. */
    fun write(p: Packer) {
        val span = model.m1 - model.m0
        require(model.w.size == SIGNALS && model.w.all { it.isFinite() } && model.m0.isFinite() && span.isFinite() && span > 0) { "not a movement" }
        // Measured in full movements, so a small one and a big one pack equally well.
        val w = DoubleArray(SIGNALS) { model.w[it] / span }; val scale = w.maxOf { abs(it) }
        require(scale > 0 && scale.isFinite()) { "not a movement" }
        p.text(name, NAME); p.text(owner, OWNER); p.f32(scale.toFloat()); p.f32((model.m0 / span).toFloat())
        p.u16((model.separation * 50).let { if (it.isFinite()) it.coerceIn(0.0, 65535.0).roundToInt() else 0 })
        p.u8((settings.on * 100).roundToInt()); p.u8((settings.offRatio * 100).roundToInt()); p.u16(settings.lockMs.toInt()); p.u8(settings.leadMs)
        for (i in 0 until SIGNALS step 2) { val a = twelve(w[i] / scale); val b = twelve(w[i + 1] / scale); p.u8(a shr 4); p.u8((a and 15 shl 4) or (b shr 8)); p.u8(b) }
    }

    companion object {
        private const val SIGNALS = 52
        /** In bytes, so a name in Hindi gets about a third as many letters. */
        const val NAME = 24; const val OWNER = 36
        private fun twelve(v: Double) = (v * 2047).roundToInt().coerceIn(-2047, 2047) + 2048

        /** Throws [BadParcel] when it isn't a card or holds numbers no movement could have. */
        fun read(text: String): MoveCard {
            val u = Unpacker(Parcel.open(Parcel.Kind.CARD, text))
            return read(u).also { u.done() }
        }

        fun read(u: Unpacker): MoveCard {
            val name = u.text(NAME); val owner = u.text(OWNER)
            val scale = u.f32(); u.need(scale.isFinite() && scale > 0f && scale < 1e6f)
            val m0 = u.f32(); u.need(m0.isFinite() && abs(m0) < 1e6f)
            val separation = u.u16() / 50.0
            val on = u.u8() / 100f; u.need(on in 0.05f..1.5f)
            val off = u.u8() / 100f; u.need(off in 0.1f..0.95f)
            val lock = u.u16().toLong(); u.need(lock in 50L..3000L)
            val lead = u.u8(); u.need(lead <= 200)
            val w = DoubleArray(SIGNALS)
            for (i in 0 until SIGNALS step 2) { val a = u.u8(); val b = u.u8(); val c = u.u8(); w[i] = ((a shl 4 or (b shr 4)) - 2048) / 2047.0 * scale; w[i + 1] = ((b and 15 shl 8 or c) - 2048) / 2047.0 * scale }
            u.need(w.any { it != 0.0 })
            return MoveCard(name.ifEmpty { "A movement" }, owner, GestureLearner(w, m0.toDouble(), m0 + 1.0, separation), Settings(on, off, lock, lead))
        }
    }
}

/**
 * One relaxed moment and one fresh try, to fit a movement from a card to this phone's camera. Which signals count
 * stays as it was taught. Only where rest and the full movement are gets measured again.
 */
class Refit(private val model: GestureLearner) {
    private val rest = ArrayList<Double>(); private val moved = ArrayList<Double>()
    private fun level(x: FloatArray): Double { var s = 0.0; for (i in model.w.indices) s += model.w[i] * x[i]; return s }
    fun relax(x: FloatArray) { rest += level(x) }
    fun move(x: FloatArray) { moved += level(x) }

    /** null when the movement didn't show. Then the card stays as it is. */
    fun finish(): GestureLearner? {
        if (rest.size < 8 || moved.size < 8) return null
        val m0 = rest.average(); val m1 = moved.sortedDescending().take((moved.size * 0.22).toInt().coerceAtLeast(3)).average()
        return if (m1 - m0 > (model.m1 - model.m0) * 0.25) GestureLearner(model.w, m0, m1, model.separation) else null
    }
}
