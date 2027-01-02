package com.faceoff.core

/** The phrases somebody wrote for the talking board. Every change gives a new list, and one that makes no sense gives the old one back. */
object Phrases {
    const val MOST = 8; const val LONGEST = 40
    val START = listOf("Paani", "Help", "Yes", "No")

    fun tidy(s: String): String {
        val line = Parcel.tidy(s, LONGEST * 4)
        return if (line.codePointCount(0, line.length) <= LONGEST) line else line.substring(0, line.offsetByCodePoints(0, LONGEST)).trim()
    }
    private fun List<String>.taken(s: String, but: Int = -1) = withIndex().any { (i, p) -> i != but && p.equals(s, ignoreCase = true) }

    fun add(l: List<String>, s: String): List<String> { val t = tidy(s); return if (t.isEmpty() || l.size >= MOST || l.taken(t)) l else l + t }
    fun change(l: List<String>, i: Int, s: String): List<String> { val t = tidy(s); return if (t.isEmpty() || i !in l.indices || l.taken(t, but = i)) l else l.toMutableList().also { it[i] = t } }
    fun remove(l: List<String>, i: Int): List<String> = if (l.size <= 1) l else l.filterIndexed { n, _ -> n != i }

    fun save(l: List<String>): String = l.joinToString("\n")
    fun load(s: String?): List<String> = s.orEmpty().lines().fold(emptyList<String>()) { l, p -> add(l, p) }.ifEmpty { START }

    /** [text] on at most [n] lines, with the longest line as short as it can be. */
    fun lines(text: String, n: Int): List<String> {
        val words = text.split(' ').filter { it.isNotEmpty() }
        if (words.size <= 1 || n <= 1) return listOf(words.joinToString(" "))
        fun breaks(from: Int, left: Int): List<List<String>> =
            if (left == 1 || from == words.lastIndex) listOf(listOf(words.subList(from, words.size).joinToString(" ")))
            else (from + 1..words.lastIndex).flatMap { to -> breaks(to, left - 1).map { listOf(words.subList(from, to).joinToString(" ")) + it } }
        return breaks(0, n).minByOrNull { l -> l.maxOf { it.length } }!!
    }
}
