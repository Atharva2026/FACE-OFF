package com.faceoff

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Every feature has a switch. Turn one off mid-demo and the rest keeps working. */
enum class Flag(val title: String, val detail: String) {
    LEARN("Any-movement learning", "Off: everyone plays by raising their eyebrows"),
    DUEL("Face versus face", "Off: only solo and touch races"),
    EARLY("Early-fire", "Off: jumps wait for the full movement"),
    REWIND("Ghost rewind", "Off: races go straight to the results"),
    TUNE("Auto-tune", "Off: no new setting is offered"),
    VOICE("Live commentary", "Off: captions only"),
    AI("AI excuses", "A model on the phone makes up the loser's excuse"),
    ROAR("Room roar", "The hall shouts, the runner jumps"),
    REEL("Highlight reel", "Makes a 12-second video from the race log"),
    FAIR("Fair fight", "Gives the slower player a longer window in the rematch"),
    AWAAZ("Awaaz, speak by face", "Your movement picks a word and the phone says it"),
    TAALA("Taala, the face lock", "Copy a secret face in three tries"),
    HASNA("Hasna Mana Hai", "The first one to smile loses"),
    PATANG("Patang, the kite fight", "How far you move is how high your kite flies"),
    REAL_GAME("Khidki, play any game", "A floating window turns your face into swipes"),
    KAUNSA("Kaunsa Muh, the secret face", "Nobody says which face is the control"),
    CARD("Ishara Card", "Your movement on a card another phone can scan"),
    ROOM("Bina Taar, no wires", "Your movement works the fan, the TV or a laptop"),
    KATI("Kati Patang, send a kite", "A friend fights the kite you flew"),
    SHAKAL("Wahi Shakal, the same face", "Make a face and the photo with that face comes up"),
    SWARM("Phone swarm", "The crowd joins by QR code and taps"),
    DEBUG("Debug corner", "Frame rate, camera rate and measured delay"),
}

class Flags(context: Context) {
    private val prefs = context.getSharedPreferences("flags", Context.MODE_PRIVATE)
    private val state = Flag.entries.associateWith { mutableStateOf(prefs.getBoolean(it.name, it != Flag.DEBUG)) }
    operator fun get(f: Flag): Boolean = state.getValue(f).value
    operator fun set(f: Flag, on: Boolean) { state.getValue(f).value = on; prefs.edit().putBoolean(f.name, on).apply() }
}
