package com.faceoff.core

// The shared contracts from the plan. A Hurdle's `appears` is when its jump window opens, not when it
// comes into view: every hurdle is on screen for Course.VISIBLE_MS before its deadline.

interface InputSource {
    val lane: Int
    fun start(out: (Sample) -> Unit)
    fun stop()
}

sealed interface Event { val t: Long; val lane: Int }
data class Jump(override val t: Long, override val lane: Int) : Event
data class Clear(override val t: Long, override val lane: Int, val marginMs: Long) : Event
data class Crash(override val t: Long, override val lane: Int, val lateMs: Long?) : Event   // null = no jump at all

data class RaceLog(val seed: Int, val hurdles: List<Hurdle>, val lanes: List<LaneLog>)
data class LaneLog(
    val input: String,
    val settings: Settings,
    val signal: List<Sample>,
    val handicapMs: Long = 0,
)

/** Start from a fair default. Nobody is set up to fail. */
val DefaultSettings = Settings(on = 0.6f)

object Course {
    const val WINDOW_MS = 450L       // how long a jump counts
    const val VISIBLE_MS = 1500L     // how long a hurdle is in view before its deadline
    const val CONTACT_MS = 260L      // wheels reach the hurdle this long after the base deadline
    const val AIR_MS = 1050L         // how long a hop lasts
    const val LATE_GRACE_MS = 600L   // a jump this soon after the deadline is "late", not "accidental"
    const val MAX_HANDICAP_MS = 200L

    /** Hurdles 2 to 3 s apart. Own generator, so a seed means the same race on every Kotlin version. */
    fun build(seed: Int, count: Int): List<Hurdle> {
        var x = seed.toLong() xor 0x5DEECE66DL
        fun next(bound: Int): Int {
            x = (x * 0x5DEECE66DL + 0xBL) and ((1L shl 48) - 1)
            return ((x ushr 17) % bound).toInt()
        }
        var deadline = 2600L + next(500)
        return List(count) {
            Hurdle(deadline - WINDOW_MS, deadline).also { deadline += 2000L + next(1001) }
        }
    }

    fun endOf(hurdles: List<Hurdle>): Long = (hurdles.lastOrNull()?.deadline ?: 0L) + 2200L
}

/** The moment the vehicle reaches the hurdle. The same for both players, whatever their handicap. */
fun contactOf(base: Hurdle): Long = base.deadline + Course.CONTACT_MS

/** This lane's own hurdles: a handicap leaves the window open longer. */
fun RaceLog.hurdlesFor(lane: Int): List<Hurdle> = hurdles.withHandicap(lanes[lane].handicapMs)
fun List<Hurdle>.withHandicap(ms: Long): List<Hurdle> = if (ms == 0L) this else map { it.copy(deadline = it.deadline + ms) }

enum class Fate { CLEARED, LATE, NO_JUMP }
data class Verdict(val fate: Fate, val jump: Long?)

/** Same matching as score(), but hurdle by hurdle. RaceTest checks that the two always agree. */
fun judge(jumps: List<Long>, hurdles: List<Hurdle>, lateGrace: Long = Course.LATE_GRACE_MS): List<Verdict> {
    val used = HashSet<Long>()
    return hurdles.map { h ->
        val hit = jumps.firstOrNull { it !in used && it in h.appears..h.deadline }
        val tardy = jumps.firstOrNull { it !in used && it > h.deadline && it <= h.deadline + lateGrace }
        when {
            hit != null -> { used += hit; Verdict(Fate.CLEARED, hit) }
            tardy != null -> { used += tardy; Verdict(Fate.LATE, tardy) }
            else -> Verdict(Fate.NO_JUMP, null)
        }
    }
}

/** Pure: same log in, same race out. */
fun simulate(log: RaceLog): List<Event> = log.lanes.flatMapIndexed { lane, l ->
    val jumps = detect(l.signal, l.settings)
    val own = log.hurdlesFor(lane)
    jumps.map { Jump(it, lane) } + judge(jumps, own).mapIndexed { i, v ->
        val at = contactOf(log.hurdles[i])
        if (v.fate == Fate.CLEARED) Clear(at, lane, own[i].deadline - v.jump!!)
        else Crash(at, lane, v.jump?.let { it - own[i].deadline })
    }
}.sortedWith(compareBy({ it.t }, { it.lane }, { if (it is Jump) 0 else 1 }))

fun RaceLog.scoreOf(lane: Int, settings: Settings = lanes[lane].settings): Score =
    score(detect(lanes[lane].signal, settings), hurdlesFor(lane))

/** More hurdles cleared wins, then fewer accidental jumps. null = a draw. */
fun winnerOf(scores: List<Score>): Int? {
    val best = scores.indices.sortedWith(compareBy({ -scores[it].cleared }, { scores[it].accidental }))
    if (best.size < 2) return best.firstOrNull()
    val (a, b) = scores[best[0]] to scores[best[1]]
    return if (a.cleared == b.cleared && a.accidental == b.accidental) null else best[0]
}

/** Median time from the start of the movement to the jump, over the jumps aimed at a hurdle. */
fun lagOf(log: RaceLog, lane: Int): Long? {
    val l = log.lanes[lane]
    val lags = judge(detect(l.signal, l.settings), log.hurdlesFor(lane)).mapNotNull { v ->
        v.jump?.let { it - moveStart(l.signal, it) }
    }.sorted()
    return lags.getOrNull(lags.size / 2)
}

/** Golf-style: the slower player's window stays open longer, by at most 200 ms. */
fun handicaps(lags: List<Long?>): List<Long> {
    if (lags.size < 2 || lags.any { it == null }) return lags.map { 0L }
    val fastest = lags.minOf { it!! }
    return lags.map { (it!! - fastest).coerceIn(0, Course.MAX_HANDICAP_MS) }
}
