package com.openpiano.transport

import com.openpiano.domain.model.TempoChange
import com.openpiano.domain.model.TempoMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SECOND = 1_000_000_000L

class TransportClockTest {
    /** 120 bpm: 960 ticks per second. */
    private val clock = TransportClock(TempoMap(listOf(TempoChange(0, 120.0))))

    @Test
    fun paused_positionIsConstant() {
        assertFalse(clock.isRunning)
        assertEquals(0.0, clock.tickAt(0), 1e-6)
        assertEquals(0.0, clock.tickAt(5 * SECOND), 1e-6)
    }

    @Test
    fun running_advances480TicksPerHalfSecondAt120Bpm() {
        clock.start(0)
        assertTrue(clock.isRunning)
        assertEquals(480.0, clock.tickAt(SECOND / 2), 1e-6)
    }

    @Test
    fun tempoScale_halvesTheSpeed() {
        clock.setTempoScale(0.5, 0)
        clock.start(0)
        assertEquals(0.5, clock.tempoScale, 0.0)
        assertEquals(480.0, clock.tickAt(SECOND), 1e-6)
    }

    @Test
    fun changingTempoScaleWhileRunning_keepsPositionContinuous() {
        clock.start(0)
        clock.setTempoScale(0.5, SECOND)
        assertEquals(960.0, clock.tickAt(SECOND), 1e-6)
        assertEquals(1440.0, clock.tickAt(2 * SECOND), 1e-6)
    }

    @Test
    fun pauseAndResume_continueFromTheFrozenPosition() {
        clock.start(0)
        clock.pause(SECOND / 2)
        assertFalse(clock.isRunning)
        assertEquals(480.0, clock.tickAt(10 * SECOND), 1e-6)
        clock.start(10 * SECOND)
        assertEquals(960.0, clock.tickAt(10 * SECOND + SECOND / 2), 1e-6)
    }

    @Test
    fun seek_worksWhilePaused() {
        clock.seek(100.0, 0)
        assertEquals(100.0, clock.tickAt(9 * SECOND), 1e-6)
    }

    @Test
    fun seek_worksWhileRunning() {
        clock.start(0)
        clock.seek(2000.0, SECOND)
        assertEquals(2480.0, clock.tickAt(SECOND + SECOND / 2), 1e-6)
    }

    @Test
    fun seek_toNegativeTick_countsUpToZero() {
        clock.seek(-1920.0, 0)
        clock.start(0)
        assertEquals(-960.0, clock.tickAt(SECOND), 1e-6)
        assertEquals(0.0, clock.tickAt(2 * SECOND), 1e-6)
    }

    @Test
    fun tempoChanges_areRespected() {
        val changing = TransportClock(TempoMap(listOf(TempoChange(0, 120.0), TempoChange(960, 60.0))))
        changing.start(0)
        assertEquals(960.0, changing.tickAt(SECOND), 1e-6)
        assertEquals(1440.0, changing.tickAt(2 * SECOND), 1e-6)
    }

    @Test
    fun loop_wrapsPositionAndCountsIterations() {
        clock.setLoop(1920, 3840, 0)
        clock.seek(1920.0, 0)
        clock.start(0)
        assertEquals(3360.0, clock.tickAt(SECOND * 3 / 2), 1e-6)
        assertEquals(0, clock.iterationAt(SECOND * 3 / 2))
        assertEquals(2400.0, clock.tickAt(SECOND * 5 / 2), 1e-6)
        assertEquals(1, clock.iterationAt(SECOND * 5 / 2))
        assertEquals(2400.0, clock.tickAt(SECOND * 9 / 2), 1e-6)
        assertEquals(2, clock.iterationAt(SECOND * 9 / 2))
    }

    @Test
    fun positionBeforeLoopStart_playsIntoTheLoopThenWraps() {
        clock.setLoop(1920, 3840, 0)
        clock.start(0)
        assertEquals(960.0, clock.tickAt(SECOND), 1e-6)
        assertEquals(2400.0, clock.tickAt(SECOND * 5 / 2), 1e-6)
        assertEquals(0, clock.iterationAt(SECOND * 5 / 2))
        assertEquals(2880.0, clock.tickAt(5 * SECOND), 1e-6)
        assertEquals(1, clock.iterationAt(5 * SECOND))
    }

    @Test
    fun pausingAfterAWrap_keepsPositionAndIteration() {
        clock.setLoop(0, 960, 0)
        clock.start(0)
        clock.pause(SECOND * 5 / 2)
        assertEquals(480.0, clock.tickAt(10 * SECOND), 1e-6)
        assertEquals(2, clock.iterationAt(10 * SECOND))
    }

    @Test
    fun clearLoop_letsThePositionRunOn() {
        clock.setLoop(0, 960, 0)
        clock.start(0)
        clock.clearLoop(SECOND * 3 / 2)
        assertEquals(480.0, clock.tickAt(SECOND * 3 / 2), 1e-6)
        assertEquals(1440.0, clock.tickAt(SECOND * 5 / 2), 1e-6)
        assertEquals(0, clock.iterationAt(SECOND * 5 / 2))
    }
}
