package com.openpiano.session

import com.openpiano.domain.model.TempoChange
import com.openpiano.domain.model.TempoMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SECOND_NANOS = 1_000_000_000L

class BackingSyncTest {
    /** 120 bpm: one second per 960 ticks. */
    private val constant = TempoMap(listOf(TempoChange(0, 120.0)))

    /** 120 bpm for the first 960 ticks (one second), then 60 bpm. */
    private val changing = TempoMap(listOf(TempoChange(0, 120.0), TempoChange(960, 60.0)))

    @Test
    fun whenOffsetIsZero_thenPositionIsTheTempoMapTimeOfTheTick() {
        assertEquals(BackingStart(2_000, 0), BackingSync.startFor(constant, 0, 1920, 1.0))
    }

    @Test
    fun whenOffsetIsPositive_thenPositionIsLaterByIt() {
        assertEquals(BackingStart(2_250, 0), BackingSync.startFor(constant, 250, 1920, 1.0))
    }

    @Test
    fun whenOffsetIsNegativeButPositionStaysAboveZero_thenPositionIsEarlierByIt() {
        assertEquals(BackingStart(1_750, 0), BackingSync.startFor(constant, -250, 1920, 1.0))
    }

    @Test
    fun whenTempoChanges_thenPositionFollowsTheTempoMap() {
        // One second at 120 bpm, then 480 ticks (a quarter note) at 60 bpm: one more second.
        assertEquals(BackingStart(2_000, 0), BackingSync.startFor(changing, 0, 1440, 1.0))
    }

    @Test
    fun whenPositionIsNegative_thenItStartsAtTheBeginningAfterADelay() {
        val start = BackingSync.startFor(constant, -500, 0, 1.0)

        assertEquals(BackingStart(0, SECOND_NANOS / 2), start)
    }

    @Test
    fun whenPositionIsNegativeAtASlowerSpeed_thenTheDelayIsStretched() {
        val start = BackingSync.startFor(constant, -500, 0, 0.5)

        assertEquals(SECOND_NANOS, start.delayNanos)
    }

    @Test
    fun whenPositionIsExactlyZero_thenThereIsNoDelay() {
        assertEquals(BackingStart(0, 0), BackingSync.startFor(constant, -1_000, 960, 1.0))
    }

    @Test
    fun whenSpeedIsOutsideWhatThePlayerCanStretch_thenTheBackingTrackIsNotPlayable() {
        assertFalse(BackingSync.isPlayable(0.2))
        assertTrue(BackingSync.isPlayable(0.25))
        assertTrue(BackingSync.isPlayable(1.0))
        assertTrue(BackingSync.isPlayable(2.0))
        assertFalse(BackingSync.isPlayable(2.5))
    }
}
