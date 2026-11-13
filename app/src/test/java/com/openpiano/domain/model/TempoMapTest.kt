package com.openpiano.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class TempoMapTest {
    private val constant = TempoMap(listOf(TempoChange(0, 120.0)))
    private val multiple = TempoMap(
        listOf(TempoChange(0, 120.0), TempoChange(960, 60.0), TempoChange(1920, 240.0)),
    )

    @Test
    fun constantTempo_quarterNoteIsHalfSecondAt120Bpm() {
        assertEquals(500_000_000L, constant.tickToNanos(480.0))
        assertEquals(480.0, constant.nanosToTick(500_000_000L), 1e-9)
    }

    @Test
    fun multipleChanges_accumulateNanosAcrossSegments() {
        assertEquals(1_000_000_000L, multiple.tickToNanos(960.0))
        assertEquals(2_000_000_000L, multiple.tickToNanos(1440.0))
        assertEquals(3_000_000_000L, multiple.tickToNanos(1920.0))
        assertEquals(3_250_000_000L, multiple.tickToNanos(2400.0))
    }

    @Test
    fun multipleChanges_bpmAtReturnsTempoInEffect() {
        assertEquals(120.0, multiple.bpmAt(0), 0.0)
        assertEquals(120.0, multiple.bpmAt(959), 0.0)
        assertEquals(60.0, multiple.bpmAt(960), 0.0)
        assertEquals(240.0, multiple.bpmAt(100_000), 0.0)
    }

    @Test
    fun roundTrip_isExactAcrossBoundariesAndBetweenThem() {
        for (tick in listOf(0.0, 479.5, 959.0, 960.0, 960.25, 1440.0, 1919.0, 1920.0, 2000.75, 50_000.0)) {
            assertEquals(tick, multiple.nanosToTick(multiple.tickToNanos(tick)), 1e-5)
        }
    }

    @Test
    fun emptyList_defaultsTo120Bpm() {
        val map = TempoMap(emptyList())

        assertEquals(120.0, map.initialBpm, 0.0)
        assertEquals(120.0, map.bpmAt(0), 0.0)
        assertEquals(500_000_000L, map.tickToNanos(480.0))
    }

    @Test
    fun firstChangeAfterTickZero_appliesFromTickZero() {
        val map = TempoMap(listOf(TempoChange(480, 90.0), TempoChange(960, 180.0)))

        assertEquals(90.0, map.initialBpm, 0.0)
        assertEquals(90.0, map.bpmAt(0), 0.0)
        assertEquals(90.0, map.bpmAt(480), 0.0)
        assertEquals(180.0, map.bpmAt(960), 0.0)
    }

    @Test
    fun unsortedChanges_areOrderedByTick() {
        val map = TempoMap(listOf(TempoChange(960, 60.0), TempoChange(0, 120.0)))

        assertEquals(1_000_000_000L, map.tickToNanos(960.0))
    }
}
