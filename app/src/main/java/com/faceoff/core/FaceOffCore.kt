package com.faceoff.core

// FaceOff core: pure Kotlin, no Android imports. Times are ms from race start.
data class Sample(val t: Long, val v: Float)                 // v: 0 = relaxed, 1 = the player's comfortable raise
data class Settings(val on: Float, val offRatio: Float = 0.5f, val lockMs: Long = 250,
                    val leadMs: Int = 0)                      // early-fire: act on where v will be in leadMs
data class Hurdle(val appears: Long, val deadline: Long)
data class Score(val cleared: Int, val late: Int, val noJump: Int, val accidental: Int) {
    val cost get() = late + noJump + accidental
}

/** Raw blendshape score to 0..1, using this player's own calibration. */
fun normalise(raw: Float, rest: Float, peak: Float) =
    ((raw - rest) / (peak - rest).coerceAtLeast(0.05f)).coerceIn(0f, 1.5f)

/** A jump fires on the way up through `on`; the signal must relax below on*offRatio before the next. */
class Detector(private val s: Settings) {
    private var prev: Sample? = null
    private var armed = true
    private var last = Long.MIN_VALUE / 2
    /** Whatever is happening now doesn't count. It must relax first. */
    fun disarm() { armed = false }
    fun push(x: Sample): Long? {
        val p = prev; prev = x
        if (x.v < s.on * s.offRatio) armed = true
        if (p == null || x.t <= p.t) return null
        val slope = (x.v - p.v) / (x.t - p.t)
        val now = x.v + slope.coerceAtLeast(0f) * s.leadMs    // projected level
        if (!armed || now < s.on || x.t - last < s.lockMs) return null
        armed = false; last = x.t
        return x.t                                            // jumps fire when the sample arrives
    }
}

fun detect(signal: List<Sample>, s: Settings): List<Long> = Detector(s).let { d -> signal.mapNotNull(d::push) }

fun score(jumps: List<Long>, hurdles: List<Hurdle>, lateGrace: Long = 600): Score {
    val used = HashSet<Long>(); var ok = 0; var late = 0; var none = 0
    for (h in hurdles) {
        val hit = jumps.firstOrNull { it !in used && it in h.appears..h.deadline }
        val tardy = jumps.firstOrNull { it !in used && it > h.deadline && it <= h.deadline + lateGrace }
        when { hit != null -> { ok++; used += hit }
               tardy != null -> { late++; used += tardy }
               else -> none++ }
    }
    return Score(ok, late, none, jumps.count { it !in used })
}

/** Replays one recorded race at every threshold; picks the middle of the best run of settings. */
fun tune(signal: List<Sample>, hurdles: List<Hurdle>, leads: List<Int> = listOf(0, 40, 80, 120)): Settings {
    val grid = leads.flatMap { l -> (15..95 step 5).map { Settings(it / 100f, leadMs = l) } }
        .map { it to score(detect(signal, it), hurdles).cost }
    val best = grid.minOf { it.second }
    val ties = grid.filter { it.second == best }.map { it.first }
    val lead = ties.minOf { it.leadMs }                       // least prediction that does the job
    return ties.filter { it.leadMs == lead }.let { it[it.size / 2] }
}

/** When did the movement start? Walk back from the crossing to the last near-rest sample. */
fun onset(signal: List<Sample>, crossing: Long, rest: Float = 0.12f): Long =
    signal.lastOrNull { it.t < crossing && it.v <= rest }?.t ?: crossing
