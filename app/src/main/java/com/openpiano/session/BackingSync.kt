package com.openpiano.session

import com.openpiano.domain.model.TempoMap
import kotlin.math.roundToLong

private const val NANOS_PER_MILLI = 1_000_000L

/** Where a take enters the recording: seek to [positionMs], then wait [delayNanos] of wall-clock time before playing. */
data class BackingStart(val positionMs: Long, val delayNanos: Long)

/**
 * The recording is taken to be a performance of the score at its written tempo, so the position that belongs to a score
 * tick is its tempo-map time plus the offset the user dialled in.
 */
object BackingSync {
    const val MIN_SPEED = 0.25
    const val MAX_SPEED = 2.0

    /** Outside this range the player cannot stretch the recording, so a take plays without it. */
    fun isPlayable(tempoScale: Double): Boolean = tempoScale in MIN_SPEED..MAX_SPEED

    /**
     * A position before the start of the recording cannot be sought to: the recording starts at its beginning instead, as
     * late as it takes to play the missing part at [tempoScale].
     */
    fun startFor(tempoMap: TempoMap, offsetMs: Long, tick: Int, tempoScale: Double): BackingStart {
        val positionNanos = offsetMs * NANOS_PER_MILLI + tempoMap.tickToNanos(tick.toDouble())
        return if (positionNanos >= 0) {
            BackingStart(positionNanos / NANOS_PER_MILLI, delayNanos = 0)
        } else {
            BackingStart(positionMs = 0, delayNanos = (-positionNanos / tempoScale).roundToLong())
        }
    }
}
