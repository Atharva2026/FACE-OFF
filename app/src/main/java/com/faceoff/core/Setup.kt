package com.faceoff.core

import kotlin.math.roundToInt

/** A place on the screen, as a share of the room there is: 0 to 1 each way. */
data class Spot(val x: Float, val y: Float)

/**
 * Everything Khidki needs for one game: which move does what, how firm a move must be, and where the rings and markers
 * stand, upright and sideways. [movement] is set when it came from somebody else and uses a movement they taught.
 */
data class Setup(val name: String, val controls: Controls, val places: Map<String, Spot> = emptyMap(), val sizes: Map<Side, Int> = emptyMap(), val movement: MoveCard? = null) {
    val needsMovement: Boolean get() = BodyMove.TAUGHT in controls.moves

    fun code(): String {
        val p = Packer(); val moves = MOVES.filter { it in controls.moves }; val used = markers(controls)
        p.text(name, NAME); p.u8(FIRMS.indexOf(controls.firm)); p.u8(if (controls.sticks) 1 else if (controls.phone) 2 else if (controls.hands) 3 else 0)
        p.u8(moves.size); for (m in moves) { p.u8(MOVES.indexOf(m)); p.u8(ACTS.indexOf(controls.map.getValue(m))) }
        val there = PLACES.filter { it.substringBeforeLast('.') in used && it in places }
        p.u16(there.sumOf { 1 shl PLACES.indexOf(it) })
        for (k in there) places.getValue(k).let { p.u16(share(it.x)); p.u16(share(it.y)) }
        for (s in SIDES) p.u8(if (controls.sticks) STICK_SIZES.indexOf(sizes[s]) + 1 else 0)
        val carry = movement.takeIf { needsMovement }
        p.u8(if (carry == null) 0 else 1); carry?.write(p)
        return Parcel.pack(Parcel.Kind.SETUP, p.bytes())
    }
    private fun share(v: Float) = (v.coerceIn(0f, 1f) * 65535).roundToInt()

    companion object {
        /** In bytes, so a name in Hindi gets about a third as many letters. */
        const val NAME = 36
        /** How wide a stick ring can be. */
        val STICK_SIZES = listOf(110, 140, 170, 200)

        // A code holds places in these lists. Add to the end only, or old codes change their meaning.
        val MOVES = listOf(BodyMove.TILT_LEFT, BodyMove.TILT_RIGHT, BodyMove.LEAN_LEFT, BodyMove.LEAN_RIGHT, BodyMove.BROWS, BodyMove.MOUTH, BodyMove.POUT, BodyMove.SMILE, BodyMove.TAUGHT, BodyMove.SHOUT)
        val ACTS = listOf(Act.NONE, Act.LEFT, Act.RIGHT, Act.UP, Act.DOWN, Act.TAP, Act.DOUBLE, Act.ONE, Act.TWO, Act.THREE, Act.SCROLL_DOWN, Act.SCROLL_UP, Act.BACK, Act.HOME, Act.RECENTS)
        private val FIRMS = listOf(Firm.EASY, Firm.NORMAL, Firm.FIRM)
        private val SIDES = listOf(Side.LEFT, Side.RIGHT)
        /** Every marker on a screen that is upright, and on one that lies on its side. */
        val PLACES = listOf("marker", "stick.LEFT", "stick.RIGHT", "button.ONE", "button.TWO", "button.THREE").flatMap { listOf("$it.tall", "$it.wide") }
        // Hands mode sends swipes and taps to the middle of the screen; it uses no markers.

        /** Which markers float over the game with these controls. */
        private fun markers(c: Controls): Set<String> = buildSet {
            if (c.map.values.any { it == Act.TAP || it == Act.DOUBLE }) add("marker")
            if (c.sticks) for (s in SIDES) add("stick.$s")
            for (a in c.map.values) if (a.button > 0) add("button.$a")
        }

        /** Throws [BadParcel] when it isn't a setup or asks for something no setup could. */
        fun read(text: String): Setup {
            val u = Unpacker(Parcel.open(Parcel.Kind.SETUP, text))
            fun <T> one(of: List<T>): T { val i = u.u8(); u.need(i < of.size); return of[i] }
            val name = u.text(NAME); val firm = one(FIRMS); val kind = one(listOf(0, 1, 2, 3))
            val map = LinkedHashMap<BodyMove, Act>()
            repeat(u.u8()) { val m = one(MOVES); val a = one(ACTS); u.need(m !in map && a != Act.NONE); map[m] = a }
            val c = Controls(map, firm, sticks = kind == 1, phone = kind == 2, hands = kind == 3)
            u.need(map.values.all { it in c.acts })
            val mask = u.u16(); val used = markers(c); u.need(mask shr PLACES.size == 0)
            val places = PLACES.filterIndexed { i, _ -> mask shr i and 1 == 1 }.associateWith { k -> u.need(k.substringBeforeLast('.') in used); Spot(u.u16() / 65535f, u.u16() / 65535f) }
            val sizes = HashMap<Side, Int>()
            for (s in SIDES) { val i = u.u8(); u.need(i == 0 || c.sticks && i <= STICK_SIZES.size); if (i > 0) sizes[s] = STICK_SIZES[i - 1] }
            val carry = one(listOf(false, true)); u.need(!carry || BodyMove.TAUGHT in map)
            val movement = if (carry) MoveCard.read(u) else null
            u.done()
            return Setup(name, c, places, sizes, movement)
        }
    }
}

/** One scanner for everything FaceOff makes. */
object Codes {
    /** A [MoveCard], a [Flight] or a [Setup]. Throws [BadParcel] with what is wrong with the one it is. */
    fun read(text: String): Any {
        for (f in listOf<(String) -> Any>(MoveCard::read, Flight::read)) try { return f(text) } catch (e: BadParcel) { if (e.why != BadParcel.Why.OTHER_KIND) throw e }
        return Setup.read(text)
    }
}

/** The saved setups, in the order they were made. */
object Shelf {
    const val MOST = 8
    fun full(l: List<Setup>) = l.size >= MOST

    /** Puts [s] last, under a name nothing else has. A full shelf stays as it is. */
    fun add(l: List<Setup>, s: Setup): List<Setup> = if (full(l)) l else l + s.copy(name = free(l, s.name))

    private fun free(l: List<Setup>, wanted: String): String {
        val base = Parcel.tidy(wanted, Setup.NAME).ifEmpty { "Setup" }
        return generateSequence(1) { it + 1 }.map { n -> if (n == 1) base else Parcel.tidy(base, Setup.NAME - " $n".length) + " $n" }.first { name -> l.none { it.name.equals(name, ignoreCase = true) } }
    }

    fun save(l: List<Setup>): String = l.joinToString("\n") { it.code() }
    fun load(s: String?): List<Setup> = s.orEmpty().lines().mapNotNull { runCatching { Setup.read(it) }.getOrNull() }.take(MOST)
}
