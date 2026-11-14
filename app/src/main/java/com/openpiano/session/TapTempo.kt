package com.openpiano.session

import kotlin.math.roundToInt

const val MIN_BPM = 20
const val MAX_BPM = 240

private const val MAX_TAPS = 5
private const val RESET_AFTER_NANOS = 2_000_000_000L
private const val NANOS_PER_MINUTE = 60_000_000_000.0

/** Derives a tempo from the average interval of the last few taps; a pause of over 2 s starts a new count. */
class TapTempo {
    private val taps = ArrayDeque<Long>()

    /** Returns the tempo after this tap, or null while there is only one tap. */
    fun tap(nowNanos: Long): Int? {
        if (taps.isNotEmpty() && nowNanos - taps.last() > RESET_AFTER_NANOS) taps.clear()
        taps.addLast(nowNanos)
        if (taps.size > MAX_TAPS) taps.removeFirst()
        if (taps.size < 2) return null
        val averageInterval = (taps.last() - taps.first()).toDouble() / (taps.size - 1)
        return (NANOS_PER_MINUTE / averageInterval).roundToInt().coerceIn(MIN_BPM, MAX_BPM)
    }
}
