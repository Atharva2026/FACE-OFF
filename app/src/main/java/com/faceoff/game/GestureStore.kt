package com.faceoff.game

import android.content.Context
import com.faceoff.core.GestureLearner
import java.io.File

/** The last movement taught in each seat: 52 weights and two averages. Not a picture of anyone. */
class GestureStore(context: Context) {
    private val dir = File(context.filesDir, "movements").apply { mkdirs() }
    private fun file(lane: Int) = File(dir, "seat$lane.txt")

    fun has(lanes: List<Int>) = lanes.all { file(it).exists() }

    fun save(lane: Int, name: String, g: GestureLearner) =
        file(lane).writeText(listOf(name, "${g.m0} ${g.m1} ${g.separation}", g.w.joinToString(" ")).joinToString("\n"))

    fun load(lane: Int): Pair<String, GestureLearner>? = runCatching {
        val (name, m, w) = file(lane).readLines()
        val (m0, m1, sep) = m.split(' ').map { it.toDouble() }
        name to GestureLearner(w.split(' ').map { it.toDouble() }.toDoubleArray().also { require(it.size == 52) }, m0, m1, sep)
    }.getOrNull()

    fun clear() { dir.listFiles()?.forEach { it.delete() } }
}
