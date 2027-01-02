package com.faceoff.game

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faceoff.core.Act
import com.faceoff.core.BodyMove
import com.faceoff.core.Controls
import com.faceoff.core.MoveBoard
import com.faceoff.core.MoveCard
import com.faceoff.core.Setup
import com.faceoff.core.Shelf
import com.faceoff.core.Side
import com.faceoff.core.Spot
import com.faceoff.core.Sticks
import com.faceoff.core.poseOf
import com.faceoff.extras.KhidkiService
import com.faceoff.input.FaceFrame
import com.faceoff.input.HandFrame
import com.faceoff.input.SeatFace
import com.faceoff.voice.Fx

/**
 * Khidki, the window: body moves become swipes and taps, and two fists hold the joysticks of a game that has them. The practice screen and the floating window both run this same
 * code, so what works in practice works in the game. Frames arrive on the camera's thread, shouts on the microphone's and
 * taps on the main one, so everything that changes the state takes turns.
 */
class Khidki(private val game: Game, private val context: Context) {
    enum class Phase { CLOSED, LEARNING, WATCHING, NO_FACE, TROUBLE }

    private val prefs = context.getSharedPreferences("khidki", Context.MODE_PRIVATE)
    private var kept by mutableStateOf(Controls.decode(prefs.getString("controls", null)))
    var controls: Controls
        get() = kept
        @Synchronized set(c) { kept = c; sticks.reach = Sticks.reachOf(c.firm); prefs.edit().putString("controls", c.encode()).apply(); board = boardFor(c, board) }

    // ---- saved setups ----

    var setups by mutableStateOf(Shelf.load(prefs.getString("setups", null))); private set
    private var chosen by mutableStateOf(prefs.getString("setup", null))
    /** The setup in use. Whatever is changed or dragged meanwhile belongs to it. */
    val current: Setup? get() = setups.firstOrNull { it.name == chosen }
    /** The list is open, and the one on it that is being shown to a friend. */
    var shelf by mutableStateOf(false); private set
    var showing by mutableStateOf<Setup?>(null); private set
    var note by mutableStateOf<String?>(null); private set

    private fun live(name: String, movement: MoveCard?) = Setup(name, kept,
        Setup.PLACES.filter { prefs.contains("$it.x") && prefs.contains("$it.y") }.associateWith { Spot(prefs.getFloat("$it.x", 0f), prefs.getFloat("$it.y", 0f)) },
        Side.entries.filter { prefs.contains("stick.$it.size") }.associateWith { prefs.getFloat("stick.$it.size", 0f).toInt() }.filterValues { it in Setup.STICK_SIZES }, movement)
    private fun keep(l: List<Setup>) { setups = l; prefs.edit().putString("setups", Shelf.save(l)).apply() }
    private fun choose(name: String?) { chosen = name; prefs.edit().putString("setup", name).apply() }
    /** Markers are dragged over other apps, so their places are only collected when somebody asks for the setup. */
    private fun stow() { val c = current ?: return; keep(setups.map { if (it === c) live(c.name, c.movement) else it }) }

    /** A friend's setup brings the movement it was made with. Any other uses the one taught here. */
    fun wear() { game.recall(); current?.takeIf { it.needsMovement }?.movement?.let { c -> game.players[0].run { movement = c.name; model = c.model; settings = c.settings } } }

    fun shelf(open: Boolean) { stow(); note = null; showing = null; shelf = open }
    /** One of the ready-made kinds. It starts fresh, so a saved setup is never written over by it. */
    fun preset(c: Controls) { stow(); choose(null); wear(); controls = c }

    fun use(s: Setup) {
        if (s.name != chosen) {
            stow()
            // Markers of the last setup may still be floating. They must not save their places into this one.
            KhidkiService.stop(context)
            prefs.edit().apply {
                for (k in Setup.PLACES) { val p = s.places[k]; if (p == null) { remove("$k.x"); remove("$k.y") } else { putFloat("$k.x", p.x); putFloat("$k.y", p.y) } }
                for (side in Side.entries) s.sizes[side].let { if (it == null) remove("stick.$side.size") else putFloat("stick.$side.size", it.toFloat()) }
            }.apply()
            choose(s.name); wear(); controls = s.controls
        }
        shelf = false; showing = null; game.sound.play(Fx.BELL, 0.7f)
    }

    /** Keeps what is set now under a new name. */
    fun save(name: String): Boolean {
        stow()
        if (Shelf.full(setups)) { note = FULL; game.sound.play(Fx.TIN, 0.6f); return false }
        keep(Shelf.add(setups, live(name, current?.movement))); choose(setups.last().name)
        note = "Saved as ${setups.last().name}. What you change from now on is kept in it"; game.sound.play(Fx.BELL, 0.7f); return true
    }
    fun remove(s: Setup) { val mine = s.name == chosen; keep(setups.filter { it.name != s.name }); if (mine) { choose(null); wear(); controls = kept }; note = "${s.name} is gone" }

    /** What goes on the code: with the movement, when a move taught here is part of it. */
    fun show(s: Setup?) {
        if (s == null) { showing = null; return }
        stow(); val now = setups.firstOrNull { it.name == s.name } ?: return
        showing = if (now.needsMovement && now.movement == null) now.copy(movement = game.card.saved()) else now
    }
    /** From a friend, after a yes. */
    fun take(s: Setup): Boolean { stow(); if (Shelf.full(setups)) return false; keep(Shelf.add(setups, s)); use(setups.last()); return true }

    @Volatile var board = boardFor(kept, null); private set
    @Volatile var phase = Phase.CLOSED; private set
    /** The face to paint, while there is one. */
    @Volatile var face: SeatFace? = null; private set
    @Volatile var lastMove: BodyMove? = null; private set
    @Volatile var lastAct = Act.NONE; private set
    @Volatile var lastActAt = 0L; private set
    @Volatile var lastFrameAt = 0L; private set
    /** Hands the action to the other game. Null while practising. */
    @Volatile var send: ((Act) -> Unit)? = null
    private val sticks = Sticks().apply { reach = Sticks.reachOf(kept.firm) }
    @Volatile private var brokeAt = 0L
    private var seenAt = 0L
    private var aspect = 0f

    private fun boardFor(c: Controls, from: MoveBoard?) = MoveBoard(c.moves, c.firm, game.players[0].settings, from)

    @Synchronized fun open() { sticks.reset(); brokeAt = 0; board = boardFor(kept, null); lastMove = null; lastAct = Act.NONE; lastActAt = 0; lastFrameAt = now(); seenAt = now(); phase = Phase.LEARNING }
    @Synchronized fun close(trouble: Boolean = false) { phase = if (trouble) Phase.TROUBLE else Phase.CLOSED; face = null; sticks.reset() }
    private val shut get() = phase == Phase.CLOSED || phase == Phase.TROUBLE

    fun hands(f: HandFrame) {
        if (shut || !kept.sticks) return
        val before = Side.entries.map { hold(it) != null }
        sticks.push(f.captureMs, f.aspect, f.hands)
        for (s in Side.entries) if (!before[s.ordinal] && hold(s) != null && send != null)
            game.diary.note("Khidki", "$s stick held, ${now() - f.captureMs} ms after it was seen, camera %.0f fps".format(game.tracker.stats.cameraFps))
    }
    /** How far a fist pushes its stick, from -1 to 1 each way. Null when it holds nothing. */
    fun hold(side: Side): Pair<Float, Float>? = if (shut || !kept.sticks) null else sticks.hold(side, now())
    /** Android dropped the touches, mostly because somebody touched the screen. */
    fun letGo() { sticks.letGo(); brokeAt = now() }
    /** What the hands should do next. Empty while both hold a stick. */
    fun handWords(at: Long): String {
        val held = Side.entries.map { hold(it) != null }; val seen = Side.entries.count { sticks.sees(it, now()) }
        return when { held.all { it } -> ""; brokeAt > 0 && at - brokeAt < BROKE_MS -> "Open your fists, then close"; seen == 0 -> "Hold up your fists"; held.none { it } -> "Close your fists"; else -> "" }
    }

    /** [taught] is the level of the movement learned in the race. */
    @Synchronized fun frame(f: FaceFrame, taught: Float) {
        if (phase == Phase.CLOSED || phase == Phase.TROUBLE) return
        lastFrameAt = now()
        val seat = f.seats.getOrNull(0)
        // The phone was turned, upright to sideways or back. People sit differently to it now.
        if (seat != null && seat.aspect != aspect) { if (aspect != 0f) board = boardFor(kept, null); aspect = seat.aspect }
        val b = board
        val pose = seat?.let { poseOf(it.points, it.aspect) }
        if (pose != null) { seenAt = lastFrameAt; face = seat }
        val move = b.push(f.captureMs, pose, seat?.shapes ?: NOTHING, taught)
        // A single lost picture is not worth a message.
        val next = when { lastFrameAt - seenAt > 400 -> Phase.NO_FACE; b.ready -> Phase.WATCHING; else -> Phase.LEARNING }
        if (next == Phase.NO_FACE) face = null
        phase = next
        if (move != null) act(move, f.captureMs)
    }

    @Synchronized fun shout(heardAt: Long) { if (phase == Phase.WATCHING || phase == Phase.NO_FACE) act(BodyMove.SHOUT, heardAt) }

    private fun act(move: BodyMove, at: Long) {
        val a = controls.map[move] ?: return
        // Android drops a gesture when the next one starts, so a shout and a tilt together must not send two.
        if (a == Act.NONE || now() - lastActAt < kept.gapMs) return
        lastMove = move; lastAct = a; lastActAt = now()
        val out = send ?: return
        out(a)
        game.diary.note("Khidki", "$move -> $a, ${now() - at} ms after it was seen, camera %.0f fps".format(game.tracker.stats.cameraFps))
    }

    private fun now() = SystemClock.elapsedRealtime()
    companion object {
        private const val BROKE_MS = 3500L; private val NOTHING = FloatArray(52)
        const val FULL = "Eight setups is the most. Delete one first"
    }
}
