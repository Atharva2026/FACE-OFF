package com.faceoff.core

import org.junit.Assert.*
import org.junit.Test
import java.util.Random

class SetupTest {
    private val r = Random(5)
    private fun face(k: Float) = FloatArray(52) { i -> 0.04f + r.nextFloat() * 0.03f + if (i in 3..5) k * 0.6f else 0f }
    private val move = MoveCard("Brows up", "Riya", GestureLearner.train(List(60) { face(0f) }, List(25) { face(1f) }), Settings(0.35f, 0.5f, 250, 40))
    private val places = mapOf("stick.LEFT.wide" to Spot(0.07f, 0.9f), "stick.RIGHT.wide" to Spot(0.93f, 0.88f), "button.ONE.wide" to Spot(0.8f, 0.31f), "button.TWO.wide" to Spot(1f, 0f))
    private val militia = Setup("Mini Militia", Controls.STICKS.copy(firm = Firm.EASY), places, mapOf(Side.LEFT to 170, Side.RIGHT to 110))

    private fun same(a: Setup, b: Setup) {
        assertEquals(a.name, b.name); assertEquals(a.controls, b.controls); assertEquals(a.sizes, b.sizes); assertEquals(a.places.keys, b.places.keys)
        for ((k, p) in a.places) { assertEquals(k, p.x, b.places[k]!!.x, 0.0001f); assertEquals(k, p.y, b.places[k]!!.y, 0.0001f) }
    }

    @Test fun theOtherPhoneGetsTheSameSetup() {
        same(militia, Setup.read(militia.code()))
        for (c in listOf(Controls.SWIPES, Controls.HANDS, Controls.ONE_TAP, Controls.phone(true), Controls.SWIPES.steer(true), Controls.phone(false).set(BodyMove.SHOUT, Act.RECENTS))) same(Setup("x", c), Setup.read(Setup("x", c).code()))
    }

    @Test fun aTaughtMovementTravelsWithIt() {
        val own = Setup("Reading", Controls.phone(true), movement = move); val got = Setup.read(own.code()).movement!!
        assertEquals("Brows up", got.name); assertEquals("Riya", got.owner); assertEquals(move.settings, got.settings)
        val x = face(0.7f); assertEquals(move.model.value(x), got.model.value(x), 0.01f)
        assertNull(Setup.read(militia.code()).movement)
    }

    /** Nobody's movement goes on a code that has no use for it. */
    @Test fun aMovementThatIsNotUsedStaysHome() = assertNull(Setup.read(militia.copy(movement = move).code()).movement)

    /** Where a tap marker was left says nothing about a game with two sticks. */
    @Test fun onlyTheMarkersInUseAreSent() {
        val got = Setup.read(militia.copy(places = places + ("marker.tall" to Spot(0.5f, 0.5f)) + ("button.THREE.wide" to Spot(0.1f, 0.1f))).code())
        assertEquals(places.keys, got.places.keys)
        val tap = Setup("Dino", Controls.ONE_TAP, places + ("marker.tall" to Spot(0.4f, 0.6f)), militia.sizes); val t = Setup.read(tap.code())
        assertEquals(setOf("marker.tall"), t.places.keys); assertTrue(t.sizes.isEmpty())
    }

    @Test fun theBiggestOneStillScans() {
        val all = BodyMove.entries.associateWith { Act.THREE } + mapOf(BodyMove.BROWS to Act.ONE, BodyMove.MOUTH to Act.TWO)
        val every = listOf("stick.LEFT", "stick.RIGHT", "button.ONE", "button.TWO", "button.THREE").flatMap { listOf("$it.tall", "$it.wide") }.associateWith { Spot(0.5f, 0.5f) }
        val code = Setup("W".repeat(40), Controls(all, sticks = true), every, militia.sizes, move).code()
        assertTrue("${code.length}", code.length <= 420)
    }

    private fun why(f: () -> Unit) = assertThrows(BadParcel::class.java) { f() }.why
    @Test fun otherCodesAreNotSetups() { assertEquals(BadParcel.Why.OTHER_KIND, why { Setup.read(move.code()) }); assertEquals(BadParcel.Why.OTHER_KIND, why { MoveCard.read(militia.code()) }); assertEquals(BadParcel.Why.NOT_OURS, why { Setup.read("https://example.com") }) }

    /** A code made by hand could ask a game setup to press Home, or name a move that doesn't exist. */
    @Test fun nonsenseInsideAGoodWrapperIsRefused() {
        fun made(firm: Int = 1, kind: Int = 0, move: Int = 0, act: Int = 1, mask: Int = 0, size: Int = 0) = Parcel.pack(Parcel.Kind.SETUP, Packer().apply { text("x", 36); u8(firm); u8(kind); u8(1); u8(move); u8(act); u16(mask); u8(size); u8(0); u8(0) }.bytes())
        Setup.read(made())
        val home = Setup.ACTS.indexOf(Act.HOME); val one = Setup.ACTS.indexOf(Act.ONE)
        for (t in listOf(made(firm = 9), made(kind = 4), made(move = 99), made(act = 99), made(act = 0), made(act = home), made(act = one), made(kind = 1), made(mask = 0xF000), made(mask = 1), made(size = 7)))
            assertEquals(BadParcel.Why.DAMAGED, why { Setup.read(t) })
    }
    @Test fun aMoveMayOnlyBeThereOnce() {
        val twice = Parcel.pack(Parcel.Kind.SETUP, Packer().apply { text("x", 36); u8(1); u8(0); u8(2); u8(0); u8(1); u8(0); u8(2); u16(0); u8(0); u8(0); u8(0) }.bytes())
        assertEquals(BadParcel.Why.DAMAGED, why { Setup.read(twice) })
    }

    /** Codes already printed have to keep their meaning, so these orders may only grow at the end. */
    @Test fun theNumbersInACodeNeverChange() {
        assertEquals("TILT_LEFT TILT_RIGHT LEAN_LEFT LEAN_RIGHT BROWS MOUTH POUT SMILE TAUGHT SHOUT", Setup.MOVES.joinToString(" "))
        assertEquals("NONE LEFT RIGHT UP DOWN TAP DOUBLE ONE TWO THREE SCROLL_DOWN SCROLL_UP BACK HOME RECENTS", Setup.ACTS.joinToString(" "))
        assertEquals(BodyMove.entries.toSet(), Setup.MOVES.toSet()); assertEquals(Act.entries.toSet(), Setup.ACTS.toSet())
    }

    /** One scanner reads everything FaceOff makes, and says what it is. */
    @Test fun anyOfOurCodesIsRecognised() {
        val kite = Flight.of(List(Flight.ROUNDS) { 0.5f }, Array(Flight.ROUNDS) { IntArray(Flight.SAMPLES) { 10 } }, listOf("Riya"))
        assertTrue(Codes.read(move.code()) is MoveCard); assertTrue(Codes.read(kite.code()) is Flight); assertEquals("Mini Militia", (Codes.read("faceoff:" + militia.code()) as Setup).name)
    }
    @Test fun aBrokenCodeOfAnyKindIsCalledBroken() {
        for (k in Parcel.Kind.entries) assertEquals("$k", BadParcel.Why.DAMAGED, why { Codes.read(Parcel.pack(k, byteArrayOf(1, 2))) })
        assertEquals(BadParcel.Why.NOT_OURS, why { Codes.read("hello") })
    }

    // ---- the shelf of saved ones ----

    @Test fun twoSetupsNeverShareAName() {
        val l = Shelf.add(Shelf.add(emptyList(), militia), militia.copy(name = "mini militia"))
        assertEquals(listOf("Mini Militia", "mini militia 2"), l.map { it.name })
        assertEquals("mini militia 3", Shelf.add(l, militia.copy(name = "mini militia")).last().name)
    }
    @Test fun anUnnamedOneGetsAName() = assertEquals(listOf("Setup", "Setup 2"), Shelf.add(Shelf.add(emptyList(), militia.copy(name = "  ")), militia.copy(name = "")).map { it.name })
    @Test fun aLongNameStillGetsItsNumber() { val long = militia.copy(name = "x".repeat(60)); val l = Shelf.add(Shelf.add(emptyList(), long), long); assertTrue(l[1].name.endsWith(" 2")); assertEquals(2, l.map { Setup.read(it.code()).name }.distinct().size) }
    @Test fun theShelfHoldsEight() { var l = emptyList<Setup>(); repeat(8) { l = Shelf.add(l, militia) }; assertEquals(8, l.size); assertTrue(Shelf.full(l)); assertEquals(l, Shelf.add(l, militia)) }
    @Test fun theShelfSurvivesSaving() {
        val l = Shelf.add(Shelf.add(emptyList(), militia), Setup("पढ़ना", Controls.phone(true), movement = move)); val got = Shelf.load(Shelf.save(l))
        assertEquals(2, got.size); l.zip(got).forEach { (a, b) -> same(a, b) }; assertEquals("Riya", got[1].movement!!.owner)
    }
    /** One broken line must not take the others with it. */
    @Test fun aBrokenOneIsSkipped() { assertEquals(listOf("Mini Militia"), Shelf.load("junk\n" + Shelf.save(listOf(militia)) + "\n").map { it.name }); assertTrue(Shelf.load(null).isEmpty()) }
}
