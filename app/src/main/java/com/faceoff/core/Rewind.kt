package com.faceoff.core

/** Why a hurdle was missed, worked out from the recorded signal. */
enum class MissKind {
    SETTING_LATE,    // moved in time, the setting fired late, a better one clears it
    SETTING_DEAF,    // moved in time, the setting never fired, a better one clears it
    TOO_TIGHT,       // moved before the line, but no setting could make it
    PLAYER_LATE,     // the movement itself began after the line
    NO_MOVE,         // nothing to see
}

data class Rewind(
    val lane: Int,
    val index: Int,             // which hurdle
    val hurdle: Hurdle,         // with this lane's handicap
    val contact: Long,
    val kind: MissKind,
    val onset: Long?,           // when the movement began
    val jump: Long?,            // when the race jumped
    val ghostJump: Long?,       // when the tuned setting jumps, on the same signal
    val current: Settings,
    val tuned: Settings,
) {
    val lateMs: Long? get() = jump?.let { it - hurdle.deadline }
    /** Play from 1 s before the window to just after the crash. */
    val from: Long get() = hurdle.appears - 700
    val to: Long get() = maxOf(contact + 700, (jump ?: 0) + 300)
}

/** Below this the face did not really move. */
private const val MOVED = 0.2f

fun rewinds(log: RaceLog, lane: Int, leads: List<Int> = TUNE_LEADS): List<Rewind> {
    val l = log.lanes[lane]
    val own = log.hurdlesFor(lane)
    val tuned = tuneFair(l.signal, own, l.settings, leads)
    val now = judge(detect(l.signal, l.settings), own)
    val ghost = judge(detect(l.signal, tuned), own)
    return own.indices.filter { now[it].fate != Fate.CLEARED }.map { i ->
        val h = own[i]
        val jump = now[i].jump
        val peak = l.signal.filter { it.t in (h.appears - 200)..(h.deadline + Course.LATE_GRACE_MS) }.maxByOrNull { it.v }
        val began = when {
            jump != null -> onset(l.signal, jump)
            peak != null && peak.v >= MOVED -> onset(l.signal, peak.t)
            else -> null
        }
        val saved = ghost[i].takeIf { it.fate == Fate.CLEARED }?.jump
        val kind = when {
            began == null -> MissKind.NO_MOVE
            began > h.deadline -> MissKind.PLAYER_LATE
            saved == null -> MissKind.TOO_TIGHT
            jump != null -> MissKind.SETTING_LATE
            else -> MissKind.SETTING_DEAF
        }
        Rewind(lane, i, h, contactOf(log.hurdles[i]), kind, began, jump, saved, l.settings, tuned)
    }
}

/** The miss worth showing: one the setting caused, biggest delay first. */
fun bestRewind(log: RaceLog, lane: Int, leads: List<Int> = TUNE_LEADS): Rewind? =
    rewinds(log, lane, leads).sortedWith(compareBy({ it.kind.ordinal }, { -(it.lateMs ?: 0) })).firstOrNull()

/** One honest sentence. Every number in it comes from the recording. */
fun Rewind.verdictLine(): String = when (kind) {
    MissKind.SETTING_LATE -> "You moved in time. The setting was $lateMs ms late."
    MissKind.SETTING_DEAF -> "You moved in time. The setting never noticed."
    MissKind.TOO_TIGHT -> "You only just moved in time. No setting saves this one."
    MissKind.PLAYER_LATE -> "You moved ${onset!! - hurdle.deadline} ms after the line. That one is on you."
    MissKind.NO_MOVE -> "No movement here. The hurdle won."
}

data class GridCell(val settings: Settings, val score: Score)

/** All 68 settings tune() tries, with what each would have scored. This is what the tune screen draws. */
fun tuneGrid(signal: List<Sample>, hurdles: List<Hurdle>, leads: List<Int> = TUNE_LEADS): List<GridCell> =
    leads.flatMap { l -> (15..95 step 5).map { Settings(it / 100f, leadMs = l) } }
        .map { GridCell(it, score(detect(signal, it), hurdles)) }

/**
 * tune(), but never a setting that clears fewer hurdles than the player's own. Clears decide the race, so trading one
 * for a tidier score would be bad advice. Ties break the way tune() breaks them: least early-fire, then the middle.
 */
fun tuneFair(signal: List<Sample>, hurdles: List<Hurdle>, current: Settings, leads: List<Int> = TUNE_LEADS): Settings {
    val pick = tune(signal, hurdles, leads)
    val mine = score(detect(signal, current), hurdles).cleared
    if (score(detect(signal, pick), hurdles).cleared >= mine) return pick
    val fair = tuneGrid(signal, hurdles, leads).filter { it.score.cleared >= mine }
    if (fair.isEmpty()) return pick
    val best = fair.minOf { it.score.cost }
    val ties = fair.filter { it.score.cost == best }.map { it.settings }
    val lead = ties.minOf { it.leadMs }
    return ties.filter { it.leadMs == lead }.let { it[it.size / 2] }
}

val TUNE_LEADS = listOf(0, 40, 80, 120)
const val TUNE_COLUMNS = 17
