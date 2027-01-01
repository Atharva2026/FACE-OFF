package com.faceoff.game

import android.content.Context
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faceoff.Flag
import com.faceoff.Flags
import com.faceoff.core.*
import com.faceoff.extras.Swarm
import com.faceoff.input.BROWS_UP
import com.faceoff.input.FaceFrame
import com.faceoff.input.FaceTracker
import com.faceoff.input.RoomMic
import com.faceoff.replay.BOT_NAME
import com.faceoff.replay.RaceStore
import com.faceoff.replay.TOUCH_NAME
import com.faceoff.voice.Call
import com.faceoff.voice.Facts
import com.faceoff.voice.Fx
import com.faceoff.voice.Narrator
import com.faceoff.voice.Sound
import com.faceoff.voice.Spoken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { ATTRACT, TEACH, RACE, REWIND, TUNE, RESULTS, ROAR, GARAGE }
enum class Mode { FACES, SOLO, TOUCH }
val VEHICLES = listOf("Rickshaw", "Scooter")

class Player(val lane: Int) {
    var taught by mutableStateOf<Taught?>(null)
    var model by mutableStateOf<GestureLearner?>(null)
    var movement by mutableStateOf("Brows up")
    var settings by mutableStateOf(DefaultSettings)
    var kind by mutableStateOf(InputKind.FACE)
    @Volatile var level = 0f
    @Volatile var seenAt = 0L
    private val filter = OneEuro()

    /** Face signals to one smooth 0..1 level. Runs on the tracker's thread. */
    fun read(t: Long, shapes: FloatArray): Float {
        // With learning switched off, everyone plays with their eyebrows.
        val raw = model?.value(shapes) ?: normalise(shapes[BROWS_UP], 0.05f, 0.5f)
        return filter.filter(t, raw.toDouble()).toFloat().coerceIn(0f, 1.5f).also { level = it }
    }

    fun reset() { taught = null; model = null; movement = "Brows up"; settings = DefaultSettings; level = 0f }
}

class Round(val log: RaceLog, val rematch: Boolean, val kinds: List<InputKind>, val tuned: Set<Int>) {
    val scores = log.lanes.indices.map { log.scoreOf(it) }
    val winner = winnerOf(scores)
}

/** Everything the screens show. State changes on the main thread; camera samples arrive on their own. */
class Game(private val context: Context) {
    private val scope: CoroutineScope = MainScope()
    val flags = Flags(context)
    val sound = Sound(context)
    val narrator = Narrator(context)
    val tracker = FaceTracker(context)
    val store = RaceStore(context)
    val gestures = GestureStore(context)
    val mic = RoomMic()
    val swarm = Swarm()
    private val vibrator = context.getSystemService(Vibrator::class.java)

    var screen by mutableStateOf(Screen.ATTRACT); private set
    var mode by mutableStateOf(Mode.FACES); private set
    val players = List(2) { Player(it) }
    val rounds = mutableStateListOf<Round>()
    var session by mutableStateOf<RaceSession?>(null); private set
    val teach = Teach(this)

    /** Lanes with a person in them. */
    val people: List<Int> get() = if (mode == Mode.SOLO) listOf(0) else listOf(0, 1)
    private val leads get() = if (flags[Flag.EARLY]) TUNE_LEADS else listOf(0)

    init {
        tracker.onFrame = ::onFaces
        scope.launch(Dispatchers.IO) { withContext(Dispatchers.Main) { if (flags[Flag.AI]) narrator.load() } }
    }

    private fun now() = SystemClock.elapsedRealtime()

    // ---- getting around ----

    fun go(to: Screen) {
        if (to == screen) return
        if (screen == Screen.ROAR) stopListening()
        if (screen == Screen.RACE && to != Screen.RACE) { session?.pause(now()); session = null }
        if (to == Screen.ATTRACT || to == Screen.RESULTS || to == Screen.GARAGE || to == Screen.ROAR) tracker.stop()   // keeps the phone cool
        sound.hush(); sound.play(Fx.SHUTTER, 0.7f)
        screen = to
    }

    fun start(m: Mode) {
        mode = m; rounds.clear(); rewinds = emptyMap(); roast = null; coach = null; reelFrom = null
        players.forEach { p -> p.reset(); p.kind = when { m == Mode.TOUCH -> InputKind.TOUCH; m == Mode.SOLO && p.lane == 1 -> InputKind.BOT; else -> InputKind.FACE } }
        if (m == Mode.TOUCH) race(rematch = false)
        else { teach.reset(); go(Screen.TEACH) }
    }

    /** The presenter's hidden corner: whatever happens, move on. */
    fun skip() {
        when (screen) {
            Screen.ATTRACT -> start(Mode.TOUCH)
            Screen.TEACH -> race(false)
            Screen.RACE -> if (rounds.isEmpty()) go(Screen.ATTRACT) else go(Screen.RESULTS)
            Screen.REWIND -> if (flags[Flag.TUNE]) openTune(rewindLane) else go(Screen.RESULTS)
            Screen.TUNE -> race(true)
            Screen.RESULTS -> if (flags[Flag.ROAR] || flags[Flag.SWARM]) go(Screen.ROAR) else go(Screen.ATTRACT)
            Screen.ROAR, Screen.GARAGE -> go(Screen.ATTRACT)
        }
    }

    // ---- faces ----

    fun onFaces(frame: FaceFrame) {
        val race = session
        for ((lane, face) in frame.seats.withIndex()) {
            val p = players.getOrNull(lane) ?: continue
            if (face == null || p.kind != InputKind.FACE) continue
            p.seenAt = now()
            val v = p.read(frame.captureMs, face.shapes)
            teach.frame(lane, frame.captureMs, face.shapes)
            race?.face(lane, frame.captureMs, v)
        }
    }

    fun faceSeen(lane: Int, within: Long = 500): Boolean = now() - players[lane].seenAt < within

    fun useTouch(lane: Int) { players[lane].kind = InputKind.TOUCH; players[lane].movement = TOUCH_NAME; race(rounds.isNotEmpty()) }

    // ---- the race ----

    fun race(rematch: Boolean) {
        val last = rounds.lastOrNull()
        val extra = if (rematch && flags[Flag.FAIR] && mode != Mode.SOLO && last != null) handicaps(people.map { lagOf(last.log, it) }) else listOf(0L, 0L)
        val seed = (now() % 1_000_000).toInt()
        session = RaceSession(seed, Course.build(seed, if (rematch) REMATCH_HURDLES else RACE_HURDLES), players.map { p ->
            val name = when (p.kind) { InputKind.BOT -> BOT_NAME; InputKind.TOUCH -> TOUCH_NAME; InputKind.FACE -> p.movement }
            val s = if (flags[Flag.EARLY]) p.settings else p.settings.copy(leadMs = 0)
            LaneSetup(name, p.kind, if (p.kind == InputKind.BOT) DefaultSettings else s, extra.getOrElse(p.lane) { 0L })
        }, rematch)
        sound.voiceOn = flags[Flag.VOICE]
        if (screen == Screen.RACE) Unit else go(Screen.RACE)
    }

    /** Once per display frame while racing. */
    fun tick(s: RaceSession) {
        val t = now()
        val faces = people.filter { players[it].kind == InputKind.FACE }
        if (!s.finished) {
            val missing = faces.filter { !faceSeen(it) }
            if (!s.paused && missing.isNotEmpty() && s.clock(t) > -1500) { s.pause(t); lostLane = missing.first() }
            else if (s.paused && !inBackground && missing.isEmpty()) { s.resume(t); lostLane = null }
            else if (s.paused && missing.isNotEmpty()) lostLane = missing.first()
        }
        val events = s.tick(t)
        if (events.isEmpty()) return
        val clears = events.filterIsInstance<RaceSession.Live.Cleared>()
        val crashes = events.filterIsInstance<RaceSession.Live.Crashed>()
        for (e in events) when (e) {
            is RaceSession.Live.Hop -> { sound.play(Fx.HOP, 0.5f, if (e.lane == 0) 1f else 1.2f); hopLandsAt += t + Course.AIR_MS }
            is RaceSession.Live.Crashed -> { sound.play(Fx.CRASH, 0.9f); buzz(120, 255) }
            is RaceSession.Live.Cleared -> sound.play(Fx.BELL, 0.4f)
            RaceSession.Live.Finished -> Unit
        }
        when {
            events.any { it is RaceSession.Live.Finished } -> finish(s)
            crashes.isNotEmpty() -> sound.call(if (crashes.any { it.moved }) Call.CRASH else Call.NO_MOVE)
            clears.any { it.marginMs < 60 && s.setups[it.lane].kind != InputKind.BOT } -> sound.call(Call.NEAR_MISS)
            clears.size > 1 -> sound.call(Call.BOTH_CLEAR)
            clears.isNotEmpty() -> sound.call(Call.CLEAR)
        }
    }

    var lostLane by mutableStateOf<Int?>(null); private set
    private var inBackground = false
    private val hopLandsAt = ArrayList<Long>()

    fun landings() {
        val t = now()
        if (hopLandsAt.removeAll { it <= t }) { sound.play(Fx.LAND, 0.6f); buzz(18, 90) }
    }

    fun background(hidden: Boolean) {
        inBackground = hidden
        if (hidden) {
            session?.pause(now()); sound.hush()
            if (screen == Screen.ROAR) stopListening()
        }
    }

    fun buzz(ms: Long, strength: Int) {
        if (vibrator?.hasVibrator() == true) vibrator.vibrate(VibrationEffect.createOneShot(ms, strength))
    }

    private fun finish(s: RaceSession) {
        val round = Round(s.log(), s.rematch, s.setups.map { it.kind }, tunedLanes)
        rounds += round
        hopLandsAt.clear(); lostLane = null
        sound.call(Call.FINISH); sound.play(Fx.HORN, 0.6f)
        val stamp = System.currentTimeMillis()
        scope.launch(Dispatchers.IO) { runCatching { store.save(round.log, round.rematch, round.tuned, stamp) } }
        scope.launch {
            val found = withContext(Dispatchers.Default) { people.mapNotNull { lane -> bestRewind(round.log, lane, leads)?.let { lane to it } }.toMap() }
            if (session !== s) return@launch                 // someone skipped ahead
            if (reelFrom == null || found.values.any { it.kind <= MissKind.SETTING_DEAF }) reelFrom = round
            rewinds = found
            rewindLane = found.values.minByOrNull { it.kind.ordinal }?.lane ?: people.first()
            session = null
            go(if (!s.rematch && found.isNotEmpty() && flags[Flag.REWIND]) Screen.REWIND else Screen.RESULTS)
        }
    }

    /** Open a saved race: "Perfect run. Here's one from testing." */
    fun open(saved: RaceStore.Saved) {
        val kinds = saved.log.lanes.map { when (it.input) { BOT_NAME -> InputKind.BOT; TOUCH_NAME -> InputKind.TOUCH; else -> InputKind.FACE } }
        mode = when { InputKind.BOT in kinds -> Mode.SOLO; InputKind.FACE in kinds -> Mode.FACES; else -> Mode.TOUCH }
        players.forEach { p -> p.reset(); p.kind = kinds.getOrElse(p.lane) { InputKind.TOUCH }; p.settings = saved.log.lanes.getOrNull(p.lane)?.settings ?: DefaultSettings
            if (p.kind == InputKind.FACE) gestures.load(p.lane)?.let { p.movement = it.first; p.model = it.second } }
        val round = Round(saved.log, saved.rematch, kinds, saved.tunedLanes)
        rounds.clear(); rounds += round; reelFrom = round; roast = null; coach = null
        scope.launch {
            val found = withContext(Dispatchers.Default) { people.mapNotNull { lane -> bestRewind(round.log, lane, leads)?.let { lane to it } }.toMap() }
            rewinds = found; rewindLane = found.values.minByOrNull { it.kind.ordinal }?.lane ?: people.first()
            go(if (found.isNotEmpty() && flags[Flag.REWIND]) Screen.REWIND else Screen.RESULTS)
        }
    }

    // ---- rewind and tune ----

    var rewinds by mutableStateOf<Map<Int, Rewind>>(emptyMap()); private set
    var rewindLane by mutableStateOf(0)
    private val tunedLanes: Set<Int> get() = people.filter { players[it].settings != DefaultSettings }.toSet()
    private val decided = HashSet<Int>()

    class TuneView(val lane: Int, val cells: List<GridCell>, val rows: List<Int>, val now: Score, val current: Settings, val pick: GridCell)
    var tuneView by mutableStateOf<TuneView?>(null); private set

    fun openTune(lane: Int) {
        val round = rounds.lastOrNull() ?: return go(Screen.ATTRACT)
        decided.clear()
        showTune(round, lane)
        go(Screen.TUNE)
    }

    private fun showTune(round: Round, lane: Int) {
        tuneView = null
        val rows = leads
        scope.launch {
            tuneView = withContext(Dispatchers.Default) {
                val l = round.log.lanes[lane]; val own = round.log.hurdlesFor(lane)
                val cells = tuneGrid(l.signal, own, rows); val pick = tuneFair(l.signal, own, l.settings, rows)
                TuneView(lane, cells, rows, round.log.scoreOf(lane), l.settings, cells.first { it.settings == pick })
            }
        }
    }

    /** Try this setting, or keep mine. Then the other player's turn, then the rematch. */
    fun decide(accept: Boolean) {
        val v = tuneView ?: return
        if (accept) players[v.lane].settings = v.pick.settings
        decided += v.lane
        val round = rounds.last()
        val next = people.firstOrNull { it !in decided && round.scores[it].cost > 0 }
        if (next != null) showTune(round, next) else race(rematch = true)
    }

    // ---- results ----

    var roast by mutableStateOf<Spoken?>(null); private set
    var coach by mutableStateOf<Spoken?>(null); private set
    var coachBusy by mutableStateOf(false); private set
    var reelFrom by mutableStateOf<Round?>(null); private set

    fun narrate() {
        val round = rounds.lastOrNull() ?: return
        roast = null; coach = null
        sound.voiceOn = flags[Flag.VOICE]
        scope.launch { roast = narrator.roast(factsOf(round), flags[Flag.AI]).also { sound.say(it.text) } }
    }

    fun askCoach() {
        val round = rounds.lastOrNull() ?: return
        if (coachBusy) return
        coachBusy = true
        scope.launch {
            val lane = people.maxBy { round.scores[it].cost }
            val r = withContext(Dispatchers.Default) { bestRewind(round.log, lane, leads) }
            coach = narrator.coach(coachFacts(round, lane, r), flags[Flag.AI]).also { sound.say(it.text) }
            coachBusy = false
        }
    }

    // ---- room roar ----

    enum class RoarBy { HALL, CROWD, PRESENTER }
    var roarBy by mutableStateOf<RoarBy?>(null); private set
    var roarAt by mutableStateOf(0L); private set

    fun listen(useMic: Boolean) {
        roarBy = null; roarAt = 0
        sound.muted = true                                   // or the phone would trigger itself
        if (useMic) mic.start { scope.launch { roar(RoarBy.HALL) } }
        if (flags[Flag.SWARM]) swarm.start { scope.launch { roar(RoarBy.CROWD) } }
    }

    fun roar(by: RoarBy) {
        if (roarBy != null || screen != Screen.ROAR) return
        roarBy = by; roarAt = now()
        mic.stop(); sound.muted = false
        sound.play(Fx.HORN); buzz(200, 255)
        if (by != RoarBy.PRESENTER) scope.launch { kotlinx.coroutines.delay(900); if (screen == Screen.ROAR) sound.call(Call.ROAR) }
    }

    fun stopListening() { mic.stop(); swarm.stop(); sound.muted = false }

    companion object { const val RACE_HURDLES = 5; const val REMATCH_HURDLES = 3 }
}

// ---- facts for the commentator: only what the log says ----

internal fun Round.named(lane: Int) = if (kinds[lane] == InputKind.BOT) "The bot" else VEHICLES[lane]

internal fun factsOf(r: Round): Facts {
    val n = r.log.hurdles.size
    val people = r.kinds.indices
    val lines = ArrayList<String>()
    val w = r.winner
    lines += if (w == null) "The race is a draw." else "${r.named(w)} won."
    for (i in people) {
        lines += "${r.named(i)} cleared ${r.scores[i].cleared} of $n hurdles" +
            (if (r.kinds[i] == InputKind.FACE) " using the movement: ${r.log.lanes[i].input}." else ".")
    }
    val margins = simulate(r.log)
    val closest = margins.filterIsInstance<Clear>().minByOrNull { it.marginMs }
    val latest = margins.filterIsInstance<Crash>().filter { it.lateMs != null }.maxByOrNull { it.lateMs!! }
    closest?.let { lines += "Closest clear: ${r.named(it.lane)}, ${it.marginMs} ms to spare." }
    latest?.let { lines += "Latest jump: ${r.named(it.lane)}, ${it.lateMs} ms late." }
    val loser = w?.let { 1 - it }
    val line = when {
        w == null -> "Dono barabar! Rematch banta hai, boss!"
        r.scores[w].cleared == n && r.scores[loser!!].cleared == 0 -> "${r.named(w)} ne sab uda diye, ${r.named(loser)} ne sab tod diye!"
        r.scores[w].cleared == n -> "Perfect run! ${r.named(w)} ko aaj koi nahi rok sakta!"
        latest != null && latest.lane == loser -> "${r.named(loser)} ${latest.lateMs} ms late! Chai pe ruk gaye the kya?"
        r.scores[w].cleared == r.scores[loser!!].cleared -> "${r.named(w)} jeeta, kyunki ${r.named(loser)} bina hurdle ke bhi uchhal raha tha!"
        r.scores[w].cleared - r.scores[loser].cleared == 1 -> "Ek hurdle ka fark! ${r.named(w)} ne baazi maar li!"
        else -> "${r.named(w)} aage, ${r.named(loser)} abhi bhi signal pe khada hai!"
    }
    return Facts(lines, line)
}

internal fun coachFacts(r: Round, lane: Int, rewind: Rewind?): Facts {
    val who = r.named(lane); val s = r.scores[lane]
    val lines = ArrayList<String>()
    lines += "$who cleared ${s.cleared}, was late ${s.late} times, did not jump ${s.noJump} times and jumped by accident ${s.accidental} times."
    if (rewind == null) return Facts(lines + "$who cleared every hurdle.", if (s.accidental > 0) "Saare hurdle paar, bas ${s.accidental} extra jump. Thoda shaant raho!" else "Kuch galat nahi tha. Aise hi khelo!")
    lines += rewind.verdictLine()
    val line = when (rewind.kind) {
        MissKind.SETTING_LATE -> "Aap time pe the. Setting ${rewind.lateMs} ms late thi. Nayi setting try karo!"
        MissKind.SETTING_DEAF -> "Aap hile the, par setting ne suna nahi. Threshold kam karo!"
        MissKind.TOO_TIGHT -> "Bas thoda jaldi shuru karo. Setting isse nahi bacha sakti."
        MissKind.PLAYER_LATE -> "Is baar setting theek thi. Painted zone aate hi move karo!"
        MissKind.NO_MOVE -> "Zone dikhte hi apna movement karo. Is baar signal aaya hi nahi!"
    }
    return Facts(lines, line)
}
