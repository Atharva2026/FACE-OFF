package com.faceoff.game

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faceoff.Flag
import com.faceoff.core.Reading
import com.faceoff.core.StraightFace
import com.faceoff.core.smileOf
import com.faceoff.input.SeatFace
import com.faceoff.voice.Fx
import com.faceoff.voice.JOKES
import com.faceoff.voice.tease
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/** Hasna mana hai: no laughing. The phone reads out nonsense, the masks get sillier, and the first to smile loses. */
class Hasna(private val game: Game) {
    enum class Stage(val ms: Long) { START(0), RELAX(3500), PLAY(0), OVER(0) }

    var stage by mutableStateOf(Stage.START); private set
    var progress by mutableFloatStateOf(0f); private set
    var left by mutableIntStateOf(0); private set
    /** Lanes already smiling during "straight face". The game waits for them. */
    var early by mutableStateOf<List<Int>>(emptyList()); private set
    var away by mutableStateOf(false); private set
    var joke by mutableStateOf(""); private set
    /** True when the model on this phone made up the joke on screen. */
    var fresh by mutableStateOf(false); private set
    var told by mutableIntStateOf(0); private set
    /** What the phone says to a player who is about to go. */
    var aside by mutableStateOf(""); private set
    /** Who laughed. Empty after a game that nobody lost. */
    var laughed by mutableStateOf<Set<Int>>(emptySet()); private set
    var seconds by mutableIntStateOf(0); private set
    var overAt by mutableStateOf(0L); private set
    /** Games survived in this sitting. */
    var wins by mutableStateOf(listOf(0, 0)); private set

    /** 0 is the player's own mask. Each joke makes both masks sillier. */
    val silly: Int get() = if (stage == Stage.PLAY || stage == Stage.OVER) told.coerceAtMost(4) else 0

    @Volatile private var refs = List(2) { StraightFace() }
    @Volatile private var live = Stage.START
    @Volatile private var hit = 0
    private val guard = Any()
    private val smiling = BooleanArray(2)
    private val caught = arrayOfNulls<SeatFace>(2)
    private val peak = FloatArray(2)
    private val best = FloatArray(2)
    private var hitAt = 0L
    @Volatile private var paused = false
    private var spent = 0L; private var waited = 0L; private var last = 0L; private var nextJoke = 0L
    private var quietFrom = 0L; private var teasedAt = 0; private var teases = 0

    private val scope = MainScope()
    private var stocking: Job? = null
    private val stock = ArrayDeque<String>()
    private var deck = ArrayDeque<String>()

    fun shown(lane: Int): Float = refs[lane].shown
    /** The moment a player gave in, as their mask. Only numbers are kept, never a picture. */
    fun proof(lane: Int): SeatFace? = caught[lane]

    private fun set(s: Stage) { stage = s; live = s; spent = 0; waited = 0; progress = 0f; early = emptyList(); smiling.fill(false); left = ((s.ms + 999) / 1000).toInt(); last = SystemClock.elapsedRealtime() }

    fun clear() { stocking?.cancel(); stocking = null; synchronized(guard) { refs = List(2) { StraightFace() }; caught.fill(null) }; hit = 0; laughed = emptySet(); told = 0; joke = ""; aside = ""; teasedAt = 0; teases = 0; fresh = false; away = false; set(Stage.START) }
    fun open() { wins = listOf(0, 0); clear(); gather() }

    fun begin(m: Mode) { game.seat(m); wins = listOf(0, 0); again() }

    fun again() {
        clear(); gather(); peak.fill(0f)
        set(Stage.RELAX); game.sound.play(Fx.TIN); say(if (game.people.size == 1) "Keep a straight face. If you smile, you lose." else "Keep a straight face. The first one to smile loses.")
    }

    /**
     * Ask the model for lines between games, so it never competes with the camera for the graphics chip.
     * Nobody waits for them, because written jokes fill every gap.
     */
    private fun gather() {
        if (stocking?.isActive == true || !game.flags[Flag.AI]) return
        stocking = scope.launch { var tries = 0; while (live != Stage.PLAY && stock.size < 4 && tries++ < 10) { kotlinx.coroutines.delay(300); game.narrator.excuse(true)?.let { stock += it } } }
    }

    private fun say(text: String) { game.sound.voiceOn = game.flags[Flag.VOICE]; game.sound.say(text) }

    /** From the camera. */
    fun face(lane: Int, t: Long, f: SeatFace) {
        if (game.screen != Screen.HASNA) return
        synchronized(guard) {
            val ref = refs[lane]
            when (live) {
                Stage.RELAX -> { ref.watch(f.shapes); smiling[lane] = smileOf(f.shapes) > StraightFace.ALREADY; if (!smiling[lane] || waited >= PATIENCE) ref.relax(f.shapes) }
                Stage.PLAY -> {
                    if (paused || hit != 0) return
                    peak[lane] = maxOf(peak[lane], ref.level(f.shapes))
                    if (ref.push(t, f.shapes)) { caught[lane] = f; best[lane] = ref.level(f.shapes); hitAt = t; hit = hit or (1 shl lane) }
                }
                // A laugh keeps growing after it is caught, so the proof is the biggest smile of the next second.
                Stage.OVER -> if (hit and (1 shl lane) != 0 && t - hitAt < 1000) { val l = ref.level(f.shapes); if (l > best[lane]) { best[lane] = l; caught[lane] = f } }
                else -> Unit
            }
        }
    }

    /** Once per display frame. The clock waits while somebody is out of the picture, so hiding does not help. */
    fun tick() {
        val s = stage; if (s == Stage.START || s == Stage.OVER) return
        val t = SystemClock.elapsedRealtime(); val dt = (t - last).coerceIn(0, 100); last = t
        away = game.people.any { !game.faceSeen(it) }; paused = away
        if (s == Stage.PLAY && hit != 0) return over()
        if (away) return
        if (s == Stage.RELAX) {
            early = if (waited < PATIENCE) game.people.filter { smiling[it] } else emptyList()
            if (early.isNotEmpty()) { waited += dt; return }
            if (game.sound.talking) return
            spent += dt; progress = (spent.toFloat() / s.ms).coerceIn(0f, 1f); left = ((s.ms - spent + 999) / 1000).toInt().coerceAtLeast(1)
            if (spent >= s.ms) { game.diary.note(TAG, "rest ${game.people.map { "%.2f".format(refs[it].rest) }}"); set(Stage.PLAY); nextJoke = 900; game.sound.play(Fx.DHA); game.buzz(40, 180) }
            return
        }
        spent += dt
        if (spent < nextJoke) {
            // The phone catches somebody holding it in, once the joke has been said.
            val near = game.people.firstOrNull { shown(it) > NEARLY }
            if (near != null && teasedAt != told && teases < 3 && spent > quietFrom) {
                teasedAt = told; aside = tease(if (game.people.size == 1) "Player" else "${side(near)} player", teases++); nextJoke = maxOf(nextJoke, spent + maxOf(3200, Reading.ms(aside) + 800))
                game.diary.note(TAG, "teased ${side(near)} at %.2f".format(shown(near))); say(aside)
            }
            return
        }
        if (told >= JOKES_A_GAME) return over()
        tell()
    }

    private fun tell() {
        // Two of the model's own lines a game. They are odd more than funny, so the written ones carry it.
        val own = if (told == 2 || told == 5) stock.removeFirstOrNull() else null
        if (deck.isEmpty()) deck = ArrayDeque(JOKES.shuffled())
        joke = own?.let { "$it." } ?: deck.removeFirst(); fresh = own != null; told++
        // Longer lines get longer, and everyone gets a silence afterwards. The silence does most of the work.
        val line = if (fresh) "Breaking news. $joke" else joke
        aside = ""; quietFrom = spent + maxOf(Reading.ms(line), 600 + line.length * 62L); nextJoke = quietFrom + 2600
        game.diary.note(TAG, "joke $told${if (fresh) " (model)" else ""}: $joke | camera %.0f fps".format(game.tracker.stats.cameraFps))
        game.sound.play(Fx.TIN, 0.7f); say(line)
    }

    private fun over() {
        val who = synchronized(guard) { game.people.filter { hit and (1 shl it) != 0 }.toSet() }
        laughed = who; seconds = (spent / 1000).toInt().coerceAtLeast(1)
        if (who.size < game.people.size) wins = wins.mapIndexed { i, w -> if (i in game.people && i !in who) w + 1 else w }
        game.diary.note(TAG, "over after $seconds s and $told jokes, laughed $who, most smile ${game.people.map { "%.2f".format(peak[it]) }}")
        overAt = SystemClock.elapsedRealtime(); set(Stage.OVER)
        game.sound.play(if (who.isEmpty()) Fx.HORN else Fx.CRASH); game.buzz(200, 255); say(verdict()); gather()
    }

    fun verdict(): String {
        val solo = game.people.size == 1
        return when {
            laughed.isEmpty() -> if (solo) "You didn't laugh once. Not one of $told jokes worked." else "Nobody laughed. Not one of $told jokes worked."
            solo -> "You laughed after $seconds seconds."
            laughed.size == 2 -> "You both laughed after $seconds seconds."
            else -> "${side(laughed.first())} player laughed after $seconds seconds."
        }
    }

    /** The presenter's corner. */
    fun skip(): Boolean = when (stage) { Stage.PLAY, Stage.RELAX -> { over(); true }; else -> false }

    companion object { const val JOKES_A_GAME = 8; private const val NEARLY = 0.5f; private const val PATIENCE = 8000L; private const val TAG = "Hasna"; fun side(lane: Int) = if (lane == 0) "Left" else "Right" }
}
