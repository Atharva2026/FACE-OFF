package com.faceoff.core

/** What another game can be sent. */
enum class Act(val label: String, /** Which of the game's own buttons it presses, in joystick games. */ val button: Int = 0) {
    NONE("Nothing"), LEFT("Swipe left"), RIGHT("Swipe right"), UP("Swipe up"), DOWN("Swipe down"), TAP("Tap"), DOUBLE("Double tap"),
    ONE("Button 1", 1), TWO("Button 2", 2), THREE("Button 3", 3),
}

/** One finger going from one place to another, in screen pixels. */
class Touch(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val startMs: Long, val ms: Long)
class Area(val left: Float, val top: Float, val right: Float, val bottom: Float)

private const val SWIPE_MS = 70L
private const val TAP_MS = 40L
private const val SECOND_TAP_AT = 120L
private const val MARGIN = 24f

/** The finger for [act] on a [w] x [h] screen. [spot] is where taps land. Nothing starts on the floating [window]. */
fun touchesFor(act: Act, w: Float, h: Float, spot: Pair<Float, Float>?, window: Area?): List<Touch> {
    val reach = minOf(w, h) * 0.28f
    val dx = when (act) { Act.LEFT -> -reach; Act.RIGHT -> reach; else -> 0f }
    val dy = when (act) { Act.UP -> -reach; Act.DOWN -> reach; else -> 0f }
    if (act == Act.NONE || act.button > 0) return emptyList()          // buttons are pressed while the joysticks are held, see Fingers
    val from = if (spot != null && dx == 0f && dy == 0f) spot else w / 2 - dx / 2 to h * 0.58f - dy / 2
    val (x, y) = free(from.first, from.second, dx, dy, w, h, window)
    fun tap(at: Long) = Touch(x, y, x, y, at, TAP_MS)
    return when (act) { Act.TAP -> listOf(tap(0)); Act.DOUBLE -> listOf(tap(0), tap(SECOND_TAP_AT)); else -> listOf(Touch(x, y, x + dx, y + dy, 0, SWIPE_MS)) }
}

/** The nearest start that is clear of the window, with the whole swipe away from the edges of the screen. */
private fun free(x: Float, y: Float, dx: Float, dy: Float, w: Float, h: Float, box: Area?): Pair<Float, Float> {
    if (box == null) return x to y
    val l = box.left - MARGIN; val t = box.top - MARGIN; val r = box.right + MARGIN; val b = box.bottom + MARGIN
    if (x < l || x > r || y < t || y > b) return x to y
    fun ok(p: Pair<Float, Float>) = listOf(p.first, p.first + dx).all { it in w * 0.06f..w * 0.94f } && listOf(p.second, p.second + dy).all { it in h * 0.06f..h * 0.94f }
    return listOf(l - 1 to y, r + 1 to y, x to t - 1, x to b + 1).filter(::ok).minByOrNull { (px, py) -> (px - x) * (px - x) + (py - y) * (py - y) } ?: (x to y)
}

/** Which move does what. With [sticks] the hands hold two joysticks, and the moves press buttons. */
data class Controls(val map: Map<BodyMove, Act>, val firm: Firm = Firm.NORMAL, val sticks: Boolean = false) {
    /** What a move can be set to. */
    val acts: List<Act> get() = Act.entries.filter { it == Act.NONE || (it.button > 0) == sticks }
    /** The moves worth watching for. */
    val moves: Set<BodyMove> get() = map.filterValues { it != Act.NONE }.keys
    fun set(m: BodyMove, a: Act) = copy(map = if (a == Act.NONE) map - m else map + (m to a))
    val byBody: Boolean get() = map.keys.any { it == BodyMove.LEAN_LEFT || it == BodyMove.LEAN_RIGHT }

    /** Steer with the head, or with the whole upper body. */
    fun steer(body: Boolean): Controls = copy(map = map.mapKeys { (m, _) -> if (body) HEAD_TO_BODY[m] ?: m else HEAD_TO_BODY.entries.firstOrNull { it.value == m }?.key ?: m })

    fun encode() = firm.name + ";" + map.entries.joinToString(",") { "${it.key}=${it.value}" } + if (sticks) ";STICKS" else ""

    companion object {
        private val HEAD_TO_BODY = mapOf(BodyMove.TILT_LEFT to BodyMove.LEAN_LEFT, BodyMove.TILT_RIGHT to BodyMove.LEAN_RIGHT)
        val SWIPES = Controls(mapOf(BodyMove.TILT_LEFT to Act.LEFT, BodyMove.TILT_RIGHT to Act.RIGHT, BodyMove.BROWS to Act.UP, BodyMove.MOUTH to Act.DOWN))
        val ONE_TAP = Controls(mapOf(BodyMove.BROWS to Act.TAP))
        val STICKS = Controls(mapOf(BodyMove.MOUTH to Act.ONE, BodyMove.BROWS to Act.TWO), sticks = true)

        /** Anything it can't read becomes [SWIPES]. */
        fun decode(s: String?): Controls = runCatching {
            val parts = s!!.split(';'); val (firm, moves) = parts
            Controls(moves.split(',').filter { it.isNotEmpty() }.associate { val (m, a) = it.split('='); BodyMove.valueOf(m) to Act.valueOf(a) }, Firm.valueOf(firm), parts.getOrNull(2) == "STICKS")
        }.getOrDefault(SWIPES)
    }
}
