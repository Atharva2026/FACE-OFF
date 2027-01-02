package com.faceoff.core

/**
 * Spelling with one movement. The rows light up in turn, a movement picks one, then the keys in that row take turns.
 * Plain logic: whoever owns the lights says what was picked. [own] are the phrases saved on this phone, whose words
 * are guessed first.
 */
class Speller(private val own: () -> List<String> = { emptyList() }) {
    sealed interface Key {
        data class Letter(val c: Char) : Key
        data class Word(val word: String) : Key
        data object Say : Key; data object Space : Key; data object Delete : Key; data object Keep : Key; data object Leave : Key
    }
    /** What the board has to do itself. */
    enum class Out { SAY, KEEP, LEAVE }

    var text = ""; private set
    /** The row whose keys are taking turns. null: the rows are. */
    var row: Int? = null; private set
    var rows: List<List<Key>> = emptyList(); private set
    /** It has been said. The next letter starts something new, but it can still be mended or said again. */
    private var spoken = false
    init { lay() }

    /** How many things take turns now. */
    val count: Int get() = row?.let { rows[it].size } ?: rows.size

    fun clear() { text = ""; row = null; spoken = false; lay() }
    /** Out of a row, back to all of them. */
    fun up() { row = null }

    /** The one that was lit when the movement came. */
    fun pick(i: Int): Out? {
        val r = row
        if (r == null) { if (i in rows.indices) row = i; return null }
        return rows[r].getOrNull(i)?.let(::tap)
    }

    /** A key itself, from a pick or from a finger. */
    fun tap(k: Key): Out? {
        row = null
        when (k) {
            is Key.Letter -> { if (spoken) text = ""; add(k.c.toString()) }
            is Key.Word -> { if (spoken) text = ""; val stem = text.substring(0, text.length - last().length); if (stem.length + k.word.length < LONGEST) text = stem + k.word + " " }
            Key.Space -> if (text.isNotEmpty() && !text.endsWith(' ')) add(" ")
            Key.Delete -> text = text.dropLast(1)
            Key.Say -> { spoken = true; lay(); return Out.SAY }
            Key.Keep -> return Out.KEEP
            Key.Leave -> return Out.LEAVE
        }
        spoken = false; lay()
        return null
    }

    private fun add(s: String) { if (text.length + s.length <= LONGEST) text += s }
    private fun last() = text.substringAfterLast(' ')

    private fun lay() {
        val known = if (spoken || text.isEmpty()) STARTS else if (text.endsWith(' ')) NEXT else {
            val stem = last()
            (own().flatMap { it.split(' ') }.map { w -> w.trim { !it.isLetterOrDigit() } } + COMMON).filter { it.length > stem.length && it.startsWith(stem, ignoreCase = true) }.distinctBy { it.lowercase() }
        }
        val guess = known.take(GUESSES).map { Key.Word(it) }
        val work = if (text.isEmpty()) listOf(Key.Leave) else listOf(Key.Say, Key.Space, Key.Delete, Key.Keep, Key.Leave)
        rows = listOfNotNull(guess.takeIf { it.isNotEmpty() }) + LETTERS + listOf(work)
    }

    companion object {
        const val LONGEST = 60; const val GUESSES = 4
        private val LETTERS = listOf("abcdefghi", "jklmnopqr", "stuvwxyz?").map { r -> r.map { Key.Letter(it) } }
        private val STARTS = listOf("I", "please", "thank", "can")
        private val NEXT = listOf("to", "the", "you", "me")

        /** As it is said and saved: a capital at the start, and "I" for one person. */
        fun sentence(s: String): String = s.trim().split(' ').joinToString(" ") { if (it == "i") "I" else it }.replaceFirstChar { it.uppercase() }

        /** Everyday words in English and Hindi, the likelier ones first. */
        private val COMMON = ("water want wait wash watch with what when where who why which will work walk warm wrong week well went " +
            "now not no need never next nice night name nothing near new number " +
            "I is it in if inside ill " +
            "help hello hungry hurt hurts home hot how here hand head happy have hospital he her him " +
            "please pain paani papa phone play put people " +
            "thank thanks that the then there they thirsty this tired today toilet tomorrow too tea time tell tablet take talk turn television " +
            "yes you your yesterday you're " +
            "can call cold come chai chair close cannot clean coffee could " +
            "maa medicine me my more mother milk make morning much money move music " +
            "food father fan feel fine finished friend for from five " +
            "go good going give get glass goodbye " +
            "sleep sit stop sorry sick stand soon some see slow speak school sister " +
            "doctor dawa dard dinner do done don't down door didi drink dress " +
            "bathroom bed bhai brother back bad bahar book bag bring bus but be busy breakfast blanket " +
            "love like light listen leave left later little lunch loud look long lie " +
            "open okay on off out outside one of or old over our " +
            "room read ready rest right roti rain run " +
            "and are all am at again ask alone angry always after any away " +
            "khana kitchen keep know key " +
            "up us under until understand " +
            "very village visit voice " +
            "nahi haan ghar garam thanda accha " +
            "evening eat eyes every enough early everything easy " +
            "just juice jaldi join job question quiet quick zero").split(' ').distinct()
    }
}
