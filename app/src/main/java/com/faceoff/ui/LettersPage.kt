package com.faceoff.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.faceoff.core.Phrases
import com.faceoff.core.Speller.Key
import com.faceoff.game.Awaaz
import com.faceoff.game.Player

private val Key.label: String get() = when (this) {
    is Key.Letter -> c.uppercase(); is Key.Word -> word
    Key.Say -> "Say it"; Key.Space -> "Space"; Key.Delete -> "Delete"; Key.Keep -> "Keep it"; Key.Leave -> "Back to words"
}
private fun paintOf(row: List<Key>, i: Int) = if (row.first() is Key.Word) Paints.Parrot else if (row.first() is Key.Letter) listOf(Paints.Cobalt, Paints.Rani, Paints.Peacock)[i % 3] else Paints.Vermilion

/** Spelling with one movement: a row, then a letter in it. Every key also works with a finger. */
@Composable
internal fun LettersPage(a: Awaaz, p: Player, camera: Boolean, seen: Boolean, problem: String?, frame: () -> Long) {
    val scans = a.taught && camera; val speaking = a.said != null
    Column(Modifier.fillMaxSize().safe(), Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            if (scans) Canvas(Modifier.size(16.dp, 54.dp).clearAndSetSemantics { }) {
                frame(); val lv = if (seen) (p.level / 1.2f).coerceIn(0f, 1f) else 0f; val on = size.height * (1 - p.settings.on / 1.2f)
                drawRect(Paints.Milk); drawRect(if (p.level >= p.settings.on) Paints.Marigold else Paints.Rani, Offset(0f, size.height * (1 - lv)), Size(size.width, size.height * lv))
                drawRect(Paints.Ink, style = Stroke(3.dp.toPx())); drawLine(Paints.Ink, Offset(0f, on), Offset(size.width, on), 2.dp.toPx())
            }
            Panel(Modifier.weight(1f), color = if (speaking) Paints.Marigold else Paints.Milk, band = null, pad = 6.dp) {
                // The end is what somebody typing needs to see.
                Txt(if (a.typed.isEmpty()) "Spell it here" else (if (a.typed.length > 38) "…" + a.typed.takeLast(37) else a.typed) + "|", Modifier.semantics { contentDescription = if (a.typed.isEmpty()) "Nothing spelled yet" else "Spelled so far: ${a.typed}" },
                    size = 21.sp, bold = true, lines = 1, color = if (a.typed.isEmpty()) lerp(Paints.Ink, Paints.Milk, 0.35f) else Paints.Ink)
                Txt(a.note ?: when {
                    speaking -> "Saying it"
                    !scans -> "Tap the letters, then Say it"
                    problem != null -> problem
                    !seen -> "Face the phone. The lights wait for you"
                    a.row == null -> "Move when the row you want lights up"
                    else -> "Now the one you want. Wait, and the rows come back"
                }, size = 14.sp, lines = 1)
            }
            if (scans) {
                PlateButton("Slower", color = Paints.Cobalt, size = 16.sp, slim = true, enabled = a.pace > 0) { a.pace(a.pace - 1) }
                PlateButton("Faster", color = Paints.Cobalt, size = 16.sp, slim = true, enabled = a.pace < Awaaz.PACES.lastIndex) { a.pace(a.pace + 1) }
            }
        }
        // No word fits what is typed: the place stays empty, so the letters never move under a finger.
        if (a.rows.first().first() !is Key.Word) Spacer(Modifier.weight(1f))
        a.rows.forEachIndexed { r, keys ->
            val inRow = a.row == r; val whole = a.row == null
            Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                keys.forEachIndexed { i, k ->
                    val turn = { scans && seen && !speaking && (whole && a.lit == r || inRow && a.lit == i) }
                    Tile(k.label, paintOf(keys, r), Modifier.weight(1f).fillMaxHeight(), bright = { !scans && !speaking || turn() }, left = {
                        frame(); if (!turn()) 0f else if (!whole) 1f - a.progress() else ((1f - a.progress()) * keys.size - i).coerceIn(0f, 1f)       // one strip under the whole row
                    }, far = a.row != null && !inRow) { a.press(k) }
                }
            }
        }
    }
}

/** Writing, changing and removing the phrases on the board. The line to write on is at the top, above the keyboard. */
@Composable
internal fun PhrasesPage(a: Awaaz) {
    var at by remember { mutableStateOf<Int?>(null) }; var text by remember { mutableStateOf("") }; var fresh by remember { mutableIntStateOf(0) }
    val focus = LocalFocusManager.current
    fun clear() { at = null; text = ""; fresh++; focus.clearFocus() }
    Column(Modifier.fillMaxSize().safe(), Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            key(fresh) { NameField(text, if (at == null) "Write a phrase, like I need water" else "Change this phrase", Phrases.LONGEST, Modifier.weight(1f), KeyboardCapitalization.Sentences) { text = it } }
            val i = at
            if (i == null) PlateButton("Add", size = 16.sp, slim = true) { if (a.add(text)) clear() }
            else {
                PlateButton("Save", size = 16.sp, slim = true) { if (text.trim() == a.words.getOrNull(i) || a.change(i, text)) clear() }
                PlateButton("Remove", color = Paints.Cobalt, size = 16.sp, slim = true) { a.remove(i); clear() }
            }
            PlateButton(if (i == null) "Done" else "Cancel", color = Paints.Vermilion, size = 16.sp, slim = true) { if (i == null) { focus.clearFocus(); a.board() } else clear() }
        }
        Txt(a.note ?: if (at == null) "Tap a phrase to change it. There is room for ${Phrases.MOST}" else "Change it above, or remove it", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, size = 16.sp, bold = true, color = Paints.Milk)
        for (row in a.words.indices.chunked(4)) Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            for (i in row) Tile(a.words[i], if (i == at) Paints.Rani else Paints.Cobalt, Modifier.weight(1f).fillMaxHeight(), bright = { at == null || i == at }, most = 3, hint = "Change ${a.words[i]}") { at = i; text = a.words[i]; fresh++ }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
        if (a.words.size <= 4) Spacer(Modifier.weight(1f))
    }
}

/** A flat painted key. [left] is how much of its turn is left, drawn as a strip along the bottom. */
@Composable
private fun Tile(text: String, color: Color, modifier: Modifier, bright: () -> Boolean, left: () -> Float = { 0f }, far: Boolean = false, most: Int = 1, hint: String = text, onClick: () -> Unit) {
    val art = LocalArt.current; val source = remember { MutableInteractionSource() }
    val ways = remember(text, most) { (1..most).map { Phrases.lines(text, it) }.distinct() }
    Box(modifier.clickable(source, null, role = Role.Button, onClick = onClick).semantics { contentDescription = hint }.drawBehind {
        val on = bright(); val r = CornerRadius(9.dp.toPx()); val edge = 3.dp.toPx()
        drawRoundRect(if (on) color else lerp(color, Paints.Ink, if (far) 0.68f else 0.42f), cornerRadius = r)
        val t = left(); if (t > 0f) drawRect(Paints.Marigold, Offset(edge, size.height - 8.dp.toPx()), Size((size.width - edge * 2) * t, 6.dp.toPx()))
        drawRoundRect(Paints.Ink, cornerRadius = r, style = Stroke(edge))
        val (lines, s) = ways.map { l -> val want = minOf(size.height * (if (l.size == 1) 0.52f else 0.8f / l.size), 34.dp.toPx()); l to minOf(want, want * size.width * 0.86f / l.maxOf { art.width(it, want, art.body) }) }.maxByOrNull { it.second }!!
        with(art) { lines.forEachIndexed { n, l -> note(l, size.width / 2, size.height / 2 + s * (0.34f + (n - (lines.size - 1) / 2f) * 1.05f), s, if (on) Paints.Milk else lerp(Paints.Milk, Paints.Ink, if (far) 0.5f else 0.15f), Align.CENTER) } }
    })
}
