package com.faceoff

import com.faceoff.game.Hasna
import com.faceoff.voice.JOKES
import com.faceoff.voice.LineCheck
import org.junit.Assert.*
import org.junit.Test

class JokesTest {
    /** The written jokes go through the same gate as the model's. */
    @Test fun everyJokeIsFitToSayOutLoud() = JOKES.forEach { assertEquals(it, LineCheck.accept(it, "")) }
    @Test fun noJokeComesTwiceInAGame() { assertEquals(JOKES.size, JOKES.toSet().size); assertTrue(JOKES.size >= Hasna.JOKES_A_GAME * 2) }
    @Test fun theyFitThePanel() = JOKES.forEach { assertTrue(it, it.length <= 100) }
}
