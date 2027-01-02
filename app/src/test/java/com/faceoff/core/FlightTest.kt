package com.faceoff.core

import com.faceoff.core.KiteFight.Event
import com.faceoff.core.KiteFight.Phase
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.sin

class FlightTest {
    /** One person flying alone. [aim] gets the wire and the milliseconds into the crossing. */
    private fun fly(seed: Int, dt: Long = 16, names: List<String> = listOf("Riya"), aim: (Int, Float, Long) -> Float): Pair<Flight, List<Event>> {
        val rec = FlightRecorder(seed); val seen = ArrayList<Event>()
        repeat(100_000) { val f = rec.fight; val e = rec.step(dt, aim(f.round, f.wire, if (f.phase == Phase.PECH) f.spent else 0)); if (e != null) { seen += e; if (e == Event.Over) return rec.finish(names)!! to seen } }
        error("never ended")
    }
    private fun meet(flight: Flight, dt: Long = 16, level: (KiteFight) -> Float): Pair<KiteFight, List<Event>> {
        val f = flight.fight(); val seen = ArrayList<Event>()
        repeat(100_000) { val e = f.step(dt, floatArrayOf(level(f), 0f)); if (e != null) { seen += e; if (e == Event.Over) return f to seen } }
        error("never ended")
    }

    @Test fun theLinkCarriesTheSameFlight() {
        val (a, _) = fly(4) { _, w, t -> w - 0.1f + 0.05f * sin(t / 300f) }
        val b = Flight.read(a.code())
        assertEquals(a.wires, b.wires); assertEquals(a.names, b.names)
        for (r in 1..Flight.ROUNDS) for (t in 0L..3000L step 50) assertEquals(a.at(r, t), b.at(r, t), 0f)
    }

    @Test fun itFollowsWhatWasFlown() {
        val rec = FlightRecorder(4); val real = HashMap<Pair<Int, Long>, Float>(); var t = 0L
        while (true) { val f = rec.fight; val r = f.round; val pech = f.phase == Phase.PECH; val at = f.spent + 16; t += 16; val e = rec.step(16, f.wire - 0.12f + 0.06f * sin(t / 420f)); if (pech) real[r to at] = f.height[0]; if (e == Event.Over) break }
        val got = rec.finish(listOf("A"))!!
        for ((k, v) in real) assertEquals("$k", v, got.at(k.first, k.second), 0.02f)
    }

    /** Whoever stayed clear of the wire must stay clear in the link, and whoever burnt must burn. */
    @Test fun nobodyBurnsInTheLinkWhoDidNotBurnInTheAir() {
        for (seed in 0 until 60) for (dt in listOf(8L, 16L, 33L)) {
            val (flight, seen) = fly(seed, dt) { r, w, t -> if (r % 2 == 0 && t > 900) w + 0.05f else w - 0.012f + 0.02f * sin(t / 90f) }
            val alone = seen.filter { it is Event.Shock || it is Event.Cut || it == Event.Level }.map { it is Event.Shock }
            val (_, met) = meet(Flight.read(flight.code()), dt) { 0.05f }
            val ghost = met.filter { it is Event.Shock || it is Event.Cut || it == Event.Level }.map { it is Event.Shock && it.lanes == listOf(1) }
            assertEquals("seed $seed dt $dt", alone.take(ghost.size), ghost); assertTrue(ghost.size >= 3)      // three wins end it
        }
    }

    @Test fun aHigherFriendCutsIt() {
        val (flight, _) = fly(7) { _, w, _ -> w - 0.2f }
        val (f, _) = meet(flight) { it.wire - 0.06f }
        assertEquals(0, f.leader); assertEquals(3, f.score[0])
    }
    @Test fun aLowerFriendIsCut() { val (flight, _) = fly(7) { _, w, _ -> w - 0.06f }; assertEquals(1, meet(flight) { it.wire - 0.2f }.first.leader) }

    @Test fun theWiresAreTheSameForBoth() {
        val (flight, _) = fly(11) { _, w, _ -> w - 0.1f }; val seen = LinkedHashSet<Float>()
        meet(flight) { seen += it.wire; 0f }
        assertEquals(flight.wires.take(seen.size), seen.toList())
        assertTrue(flight.wires.all { it in KiteFight.LOW - 0.01f..KiteFight.HIGH + 0.01f })
    }

    @Test fun itKeepsTheLastFiveFlyers() {
        val (f, _) = fly(1, names = listOf("A", "B", "C", "D", "E", "F")) { _, w, _ -> w - 0.1f }
        assertEquals(listOf("B", "C", "D", "E", "F"), Flight.read(f.code()).names)
    }
    @Test fun theLinkIsShortEnoughToSendAndToScan() {
        val (f, _) = fly(1, names = List(5) { "शर्मा परिवार" }) { _, w, _ -> w - 0.1f }
        assertTrue("${f.link().length}", f.link().length < 560); assertTrue(f.link().startsWith("https://")); assertEquals(f.wires, Flight.read(f.link()).wires)
    }

    @Test fun anUnfinishedFlightIsNotAKite() { val rec = FlightRecorder(1); repeat(900) { rec.step(16, 0.4f) }; assertNull(rec.finish(listOf("A"))) }

    @Test fun wiresOutsideTheSkyAreRefused() {
        val code = Parcel.pack(Parcel.Kind.KITE, Packer().apply { repeat(5) { u8(250) }; repeat(230) { u8(100) }; u8(0) }.bytes())
        assertEquals(BadParcel.Why.DAMAGED, assertThrows(BadParcel::class.java) { Flight.read(code) }.why)
    }

    /** Written for the web page's own test, so both sides are held to the same numbers. */
    @Test fun writesTheSharedExample() {
        val (flight, _) = fly(21, names = listOf("Riya", "अमन")) { r, w, t -> if (r == 3 && t > 700) w + 0.1f else w - 0.09f + 0.04f * sin(t / 250f + r) }
        val (f, seen) = meet(Flight.read(flight.code())) { it.wire - 0.07f }
        val out = buildString {
            append("{\"code\":\"${flight.code()}\",\"wires\":[${flight.wires.joinToString()}],\"at\":[")
            append((1..5).joinToString { r -> "[" + (0L..3000L step 125).joinToString { "${flight.at(r, it)}" } + "]" })
            append("],\"events\":[${seen.joinToString { "\"" + when (it) { Event.Cross -> "cross"; is Event.Shock -> "shock " + it.lanes.joinToString("+"); is Event.Cut -> "cut ${it.winner}"; Event.Level -> "level"; Event.Next -> "next"; Event.Over -> "over" } + "\"" }}],\"score\":[${f.score.joinToString()}]}")
        }
        val file = java.io.File("../web/test/example.json"); file.parentFile.mkdirs(); file.writeText(out + "\n")
        assertTrue(seen.contains(Event.Shock(listOf(1))))
    }
}
