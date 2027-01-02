package com.faceoff.game

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faceoff.core.BadParcel
import com.faceoff.core.Flight
import com.faceoff.core.MoveCard
import com.faceoff.core.Parcel
import com.faceoff.voice.Fx

/**
 * Ishara Card. The movement somebody taught one phone, as a card another phone can scan. The other phone uses it at
 * once, without a lesson, and keeps its own owner's movement unless it is told to swap.
 */
class Card(private val game: Game, context: Context) {
    private val prefs = context.getSharedPreferences("card", Context.MODE_PRIVATE)

    /** The movement saved on this phone, ready to go on a card. null: nothing taught yet. */
    var mine by mutableStateOf<MoveCard?>(null); private set
    var owner by mutableStateOf(prefs.getString("owner", "").orEmpty()); private set
    var scanning by mutableStateOf(false); private set
    /** A card that came from outside the app. It waits for a yes. */
    var offered by mutableStateOf<MoveCard?>(null); private set
    /** What was wrong with the last code, in words. */
    var trouble by mutableStateOf<String?>(null); private set

    fun open() { scanning = false; offered = null; trouble = null; refresh() }
    fun scan(on: Boolean) { scanning = on; trouble = null }

    private fun refresh() { mine = game.gestures.load(0)?.let { (name, model) -> MoveCard(name, owner, model, game.gestures.settings(0)) }?.takeIf { runCatching { it.code() }.isSuccess } }

    fun owner(name: String) { owner = Parcel.tidy(name, MoveCard.OWNER); prefs.edit().putString("owner", owner).apply(); refresh() }

    /** From the scanner or a picture of a code. True when the code was one of ours and was used. */
    fun read(text: String?): Boolean {
        if (text == null) { trouble = "No code in that picture"; return false }
        return try { use(MoveCard.read(text)); true } catch (e: BadParcel) {
            if (e.why == BadParcel.Why.OTHER_KIND) runCatching { Flight.read(text) }.getOrNull()?.let { game.meet(it); return true }
            trouble = words(e); false
        }
    }

    fun use(card: MoveCard) { offered = null; scanning = false; game.sound.play(Fx.BELL); game.buzz(60, 200); game.borrow(card) }

    /** Someone opened a faceoff: address from another app. */
    fun offer(text: String) {
        open()
        try { offered = MoveCard.read(text) } catch (e: BadParcel) {
            val kite = if (e.why == BadParcel.Why.OTHER_KIND) runCatching { Flight.read(text) }.getOrNull() else null
            if (kite != null) game.meet(kite) else trouble = words(e)
        }
    }
    fun refuse() { offered = null }

    companion object {
        fun words(e: BadParcel) = when (e.why) {
            BadParcel.Why.NOT_OURS -> "That code belongs to something else"
            BadParcel.Why.OTHER_KIND -> "That one is a kite, not a card"
            BadParcel.Why.NEWER -> "It was made with a newer FaceOff. Update this one first"
            BadParcel.Why.DAMAGED -> "Part of the code is missing. Ask for a fresh one"
        }

        /** What the person on the card does, in their own voice. */
        fun cue(movement: String): String = when (movement) {
            "Brows up" -> "I raise my eyebrows"; "Mouth open" -> "I open my mouth"; "Pout" -> "I push my lips out"
            "Left wink", "Right wink" -> "I close my ${movement.substringBefore(' ').lowercase()} eye"; "Wink" -> "I close my eyes"
            "Smile" -> "I smile"; "Cheek puff" -> "I puff my cheeks"; "Mouth left" -> "I pull my mouth left"; "Mouth right" -> "I pull my mouth right"
            else -> "My movement: ${movement.lowercase()}"
        }
        fun address(card: MoveCard) = "faceoff:" + card.code()
    }
}
