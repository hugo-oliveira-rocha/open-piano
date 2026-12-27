package com.openpiano.domain.model

/** The part of a score that a session repeats. */
sealed interface LoopRange {
    /** Whole measures, by index. */
    data class Measures(val measures: IntRange) : LoopRange

    /** A segment from the chord at [firstTick] to the one at [lastTick], both onsets and both included. */
    data class Notes(val firstTick: Int, val lastTick: Int) : LoopRange
}
