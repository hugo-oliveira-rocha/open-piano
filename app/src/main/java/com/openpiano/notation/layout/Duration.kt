package com.openpiano.notation.layout

import com.openpiano.domain.model.PPQ

/** A notated rhythmic value. [value]: 0 = whole .. 5 = 32nd. A triplet is drawn as the plain [value] with a "3". */
internal class Duration private constructor(val value: Int, val dots: Int, val triplet: Boolean) {
    val beamCount: Int get() = maxOf(value - 2, 0)

    companion object {
        private const val WHOLE = PPQ * 4

        private val byTicks: List<Pair<Int, Duration>> = buildList {
            for (value in 0..5) {
                val ticks = WHOLE shr value
                add(ticks to Duration(value, 0, false))
                add(ticks * 3 / 2 to Duration(value, 1, false))
                add(ticks * 7 / 4 to Duration(value, 2, false))
                add(ticks * 2 / 3 to Duration(value, 0, true))
            }
        }.sortedByDescending { it.first }

        /** Exact matches (plain, dotted, double dotted, triplet) win; otherwise the largest plain or dotted value that fits. */
        fun fromTicks(ticks: Int): Duration {
            val exact = byTicks.firstOrNull { it.first == ticks }
            val fitting = byTicks.firstOrNull { !it.second.triplet && it.first <= ticks }
                ?: byTicks.last { !it.second.triplet }
            return (exact ?: fitting).second
        }
    }
}
