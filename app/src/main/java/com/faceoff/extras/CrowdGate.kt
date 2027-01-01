package com.faceoff.extras

import kotlin.math.ceil

/** Fires when at least 40% of the connected phones tap within 400 ms of each other. */
class CrowdGate(private val share: Double = 0.4, private val windowMs: Long = 400) {
    private val phones = HashSet<Int>()
    private val taps = HashMap<Int, Long>()
    val connected: Int @Synchronized get() = phones.size
    val needed: Int @Synchronized get() = ceil(phones.size * share).toInt().coerceAtLeast(1)

    @Synchronized fun join(id: Int) { phones += id }
    @Synchronized fun leave(id: Int) { phones -= id; taps -= id }

    @Synchronized fun tap(id: Int, t: Long): Boolean {
        if (id !in phones) return false
        taps[id] = t
        taps.values.removeAll { t - it > windowMs }
        return taps.size >= ceil(phones.size * share).toInt().coerceAtLeast(1)
    }

    @Synchronized fun reset() { phones.clear(); taps.clear() }
}
