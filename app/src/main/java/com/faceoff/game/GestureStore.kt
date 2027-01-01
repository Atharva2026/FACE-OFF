package com.faceoff.game

import android.content.Context
import com.faceoff.core.DefaultSettings
import com.faceoff.core.GestureLearner
import com.faceoff.core.Settings
import java.io.File

/** The last movement taught in each seat: 52 weights and two averages. Not a picture of anyone. */
class GestureStore(context: Context) {
    private val dir = File(context.filesDir, "movements").apply { mkdirs() }
    private fun file(lane: Int) = File(dir, "seat$lane.txt")
    private fun tuned(lane: Int) = File(dir, "seat$lane.tuned.txt")

    fun has(lanes: List<Int>) = lanes.all { file(it).exists() }

    /** A new movement starts without a tuned setting: the old one was measured on another movement. */
    fun save(lane: Int, name: String, g: GestureLearner) { tuned(lane).delete(); write(lane, name, g) }

    /** The setting auto-tune found for the saved movement, or the default. */
    fun settings(lane: Int): Settings = runCatching {
        val (on, off, lock, lead) = tuned(lane).readText().split(' ')
        Settings(on.toFloat(), off.toFloat(), lock.toLong(), lead.toInt())
    }.getOrDefault(DefaultSettings)

    fun tune(lane: Int, s: Settings) = tuned(lane).writeText("${s.on} ${s.offRatio} ${s.lockMs} ${s.leadMs}")

    private fun write(lane: Int, name: String, g: GestureLearner) =
        file(lane).writeText(listOf(name, "${g.m0} ${g.m1} ${g.separation}", g.w.joinToString(" ")).joinToString("\n"))

    fun load(lane: Int): Pair<String, GestureLearner>? = runCatching {
        val (name, m, w) = file(lane).readLines()
        val (m0, m1, sep) = m.split(' ').map { it.toDouble() }
        name to GestureLearner(w.split(' ').map { it.toDouble() }.toDoubleArray().also { require(it.size == 52) }, m0, m1, sep)
    }.getOrNull()

    fun clear() { dir.listFiles()?.forEach { it.delete() } }
}
