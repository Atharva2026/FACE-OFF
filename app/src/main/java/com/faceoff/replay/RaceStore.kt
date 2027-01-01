package com.faceoff.replay

import android.content.Context
import com.faceoff.core.*
import java.io.File

/** Saved races: movement signals only, never pictures. They stay in the app's private storage. */
class RaceStore(context: Context) {
    class Saved(val file: File, val log: RaceLog, val rematch: Boolean, val tunedLanes: Set<Int>, val at: Long)

    private val dir = File(context.filesDir, "races").apply { mkdirs() }

    fun save(log: RaceLog, rematch: Boolean, tunedLanes: Set<Int>, at: Long) {
        val kind = (if (rematch) "rematch" else "race") + tunedLanes.sorted().joinToString("") { "-t$it" }
        val tmp = File(dir, "$at.tmp")
        tmp.writeText(RaceLogCodec.encode(log))
        tmp.renameTo(File(dir, "$at-$kind.txt"))
    }

    fun all(): List<Saved> = dir.listFiles { f -> f.extension == "txt" }.orEmpty().sortedByDescending { it.name }.mapNotNull { f ->
        val parts = f.nameWithoutExtension.split('-')
        RaceLogCodec.decode(f.readText())?.let { log ->
            Saved(f, log, parts.getOrNull(1) == "rematch", parts.drop(2).mapNotNull { it.removePrefix("t").toIntOrNull() }.toSet(),
                parts[0].toLongOrNull() ?: 0)
        }
    }

    fun clear() { dir.listFiles()?.forEach { it.delete() } }
}

/** Totals over the saved races played with a face. Bots and touch never count. */
class FieldNumbers(val lanes: Int, val hurdles: Int, val cleared: Int, val late: Int, val noJump: Int, val accidental: Int) {
    fun rate(n: Int): String = if (hurdles == 0) "–" else "${(n * 100f / hurdles).toInt()}%"
}

const val BOT_NAME = "Bot"
const val TOUCH_NAME = "Touch"

object Field {
    private fun total(scores: List<Score>) = FieldNumbers(scores.size, scores.sumOf { it.cleared + it.late + it.noJump },
        scores.sumOf { it.cleared }, scores.sumOf { it.late }, scores.sumOf { it.noJump }, scores.sumOf { it.accidental })

    private fun faceLanes(log: RaceLog) = log.lanes.indices.filter { log.lanes[it].input != BOT_NAME && log.lanes[it].input != TOUCH_NAME }

    fun before(all: List<RaceStore.Saved>) = total(all.filter { !it.rematch }.flatMap { s -> faceLanes(s.log).map { s.log.scoreOf(it) } })
    fun afterTuning(all: List<RaceStore.Saved>) =
        total(all.filter { it.rematch }.flatMap { s -> faceLanes(s.log).filter { it in s.tunedLanes }.map { s.log.scoreOf(it) } })

    /** Replays every recorded race with early-fire forced off, then at 80 ms. No extra testers needed. */
    fun earlyFire(all: List<RaceStore.Saved>, leadMs: Int) =
        total(all.flatMap { s -> faceLanes(s.log).map { s.log.scoreOf(it, s.log.lanes[it].settings.copy(leadMs = leadMs)) } })
}
