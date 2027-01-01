package com.faceoff.input

/** The 52 face signals, in the model's order, in words a player would use. Left and right are the player's own. */
val SIGNAL_NAMES = listOf(
    "Still face", "Left brow down", "Right brow down", "Brows up", "Left brow up", "Right brow up", "Cheek puff",
    "Left cheek squint", "Right cheek squint", "Left wink", "Right wink", "Left eye down", "Right eye down",
    "Left eye in", "Right eye in", "Left eye out", "Right eye out", "Left eye up", "Right eye up",
    "Left eye squint", "Right eye squint", "Left eye wide", "Right eye wide", "Jaw forward", "Jaw left",
    "Mouth open", "Jaw right", "Lips closed", "Left dimple", "Right dimple", "Left frown", "Right frown",
    "Lip funnel", "Mouth left", "Left lip down", "Right lip down", "Left lip press", "Right lip press", "Pout",
    "Mouth right", "Lower lip roll", "Upper lip roll", "Lower lip shrug", "Upper lip shrug", "Left smile",
    "Right smile", "Left mouth stretch", "Right mouth stretch", "Left lip up", "Right lip up", "Left nose wrinkle",
    "Right nose wrinkle",
)
const val BROWS_UP = 3

/** A short name for a taught movement, from its two strongest signals. */
fun movementName(top: List<Int>): String {
    val names = top.map { SIGNAL_NAMES.getOrElse(it) { "Movement" } }
    val first = names.firstOrNull() ?: return "Movement"
    val twin = names.getOrNull(1)
    fun bare(s: String) = s.removePrefix("Left ").removePrefix("Right ")
    return if (twin != null && first != twin && bare(first) == bare(twin)) bare(first).replaceFirstChar { it.uppercase() } else first
}
