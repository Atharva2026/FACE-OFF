package com.faceoff.core

import kotlin.math.exp

/** Counts shouts, one after another, over a background that changes. Levels are in dB, pushed every few milliseconds. */
class ShoutGate {
    private var ground = Double.NaN
    private var lastT = 0L
    private var loudSince = -1L; private var quietSince = -1L
    private var armed = true
    val background: Double get() = ground

    fun push(tMs: Long, db: Double): Boolean {
        if (ground.isNaN()) { ground = db; lastT = tMs; return false }
        val dt = (tMs - lastT).coerceIn(0, 200); lastT = tMs
        val loud = db >= maxOf(ground + ABOVE, FLOOR)
        if (!loud) { loudSince = -1; ground += (db - ground) * (1 - exp(-dt / 3000.0)) }
        if (db < maxOf(ground + ABOVE / 2, FLOOR - ABOVE / 2)) { if (quietSince < 0) quietSince = tMs; if (tMs - quietSince >= 150) armed = true } else quietSince = -1
        if (!loud) return false
        if (loudSince < 0) loudSince = tMs
        // Nobody shouts this long without a breath: it is music, and music is the background.
        if (tMs - loudSince >= 1500) { ground = db; loudSince = -1; armed = true; return false }
        if (!armed || tMs - loudSince < 120) return false
        armed = false; return true
    }

    private companion object { const val ABOVE = 12.0; const val FLOOR = 62.0 }
}
