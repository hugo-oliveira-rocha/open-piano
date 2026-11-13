package com.openpiano.domain.model

import kotlin.math.floor
import kotlin.math.roundToLong

data class TempoChange(val tick: Int, val bpm: Double)

/**
 * Piecewise-constant tempo curve. If there is no change at tick 0, the first change's bpm
 * (or 120.0 when [changes] is empty) applies from tick 0.
 */
class TempoMap(changes: List<TempoChange>) {
    private val ticks: IntArray
    private val bpms: DoubleArray
    private val nanosAtChange: DoubleArray

    init {
        require(changes.all { it.tick >= 0 && it.bpm > 0.0 }) { "Tempo changes need tick >= 0 and bpm > 0" }
        val normalised = changes.sortedBy { it.tick }.associateBy { it.tick }.values.toMutableList()
        if (normalised.firstOrNull()?.tick != 0) {
            normalised.add(0, TempoChange(0, normalised.firstOrNull()?.bpm ?: DEFAULT_BPM))
        }
        ticks = IntArray(normalised.size) { normalised[it].tick }
        bpms = DoubleArray(normalised.size) { normalised[it].bpm }
        nanosAtChange = DoubleArray(normalised.size)
        for (i in 1 until normalised.size) {
            nanosAtChange[i] = nanosAtChange[i - 1] + (ticks[i] - ticks[i - 1]) * nanosPerTick(i - 1)
        }
    }

    val initialBpm: Double get() = bpms[0]

    /** Converts at tempo scale 1.0. */
    fun tickToNanos(tick: Double): Long {
        val i = floorIndex(ticks.binarySearch(floor(tick).toInt()))
        return (nanosAtChange[i] + (tick - ticks[i]) * nanosPerTick(i)).roundToLong()
    }

    fun nanosToTick(nanos: Long): Double {
        val i = floorIndex(nanosAtChange.binarySearch(nanos.toDouble()))
        return ticks[i] + (nanos - nanosAtChange[i]) / nanosPerTick(i)
    }

    fun bpmAt(tick: Int): Double = bpms[floorIndex(ticks.binarySearch(tick))]

    private fun nanosPerTick(segment: Int): Double = NANOS_PER_MINUTE / (bpms[segment] * PPQ)

    /** Maps a binarySearch result to the index of the last element <= the searched key. */
    private fun floorIndex(searchResult: Int): Int =
        (if (searchResult >= 0) searchResult else -searchResult - 2).coerceAtLeast(0)

    private companion object {
        const val DEFAULT_BPM = 120.0
        const val NANOS_PER_MINUTE = 60_000_000_000.0
    }
}
