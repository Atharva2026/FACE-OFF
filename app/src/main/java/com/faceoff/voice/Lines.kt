package com.faceoff.voice

/** Higher wins. A lower call never interrupts a higher one: it is dropped, not queued. */
enum class Call(val priority: Int) { CLEAR(0), BOTH_CLEAR(1), NEAR_MISS(2), CRASH(3), NO_MOVE(3), START(4), FINISH(5), ROAR(5) }

class Line(val id: String, val call: Call, val text: String)

/**
 * 44 lines. Each is spoken by the phone until someone records it: put a WAV called <id>.wav in
 * app/src/main/assets/clips and it is used instead. None of them mentions looks, faces or disability.
 */
val LINES: List<Line> = buildList {
    fun all(call: Call, vararg text: String) = text.forEachIndexed { i, t -> add(Line("${call.name.lowercase()}_${i + 1}", call, t)) }
    all(Call.START, "Gaadi number ek aur gaadi number do, taiyaar!", "Race shuru! Horn OK please!", "Chalo bhai, gear daalo!", "Road khaali hai, race chaalu hai!")
    all(Call.CLEAR, "Kya jump hai!", "Ekdum smooth!", "Waah, pilot sahab!", "Full mileage!", "Hawa mein gaadi!", "Arre waah!", "Paisa vasool!", "Top gear!")
    all(Call.BOTH_CLEAR, "Dono paar! Kya takkar hai!", "Barabar ki race!", "Dono hawa mein!", "Yeh race garam hai!")
    all(Call.NEAR_MISS, "Baal baal bache!", "Bas ek second aur, toh gaye the!", "Itna close? Dil ruk gaya!", "Last moment pe jump!", "Brake nahi, kismat thi!", "Uff! Kaan ke paas se gaya!")
    all(Call.CRASH, "Arre! Late ho gaye!", "Dhadaam!", "Signal tod diya bhai!", "Yeh toh seedha garage jaayega!", "Insurance hai na?", "Hurdle ek, gaadi zero!", "Thoda jaldi, bhai!", "Bumper gaya!")
    all(Call.NO_MOVE, "Hello? Koi chala raha hai?", "Driver so gaya kya?", "Jump karna tha, boss!", "Hurdle dikha nahi kya?")
    all(Call.FINISH, "Race khatam! Kya race thi!", "Finish line paar!", "Aur yeh gaadi pahunch gayi!", "Khel khatam, chai shuru!")
    all(Call.ROAR, "Kya awaaz hai! Truck paar!", "Poore hall ne uda diya!", "Yeh hui na baat!", "Public ne race jeet li!")
}
