package com.openpiano.domain.learn

import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.Measure
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.Section
import com.openpiano.domain.model.SectionKind
import com.openpiano.domain.model.TempoChange
import com.openpiano.domain.model.TempoMap
import com.openpiano.domain.model.TimeSignature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MEASURE_TICKS = 1920
private const val PIECE_ID = 7L
private const val BPM = 96.0

/** [measureCount] 4/4 measures without notes; with [pickup] the first one is a quarter note long. */
private fun scoreWithMeasures(measureCount: Int, pickup: Boolean = false): Score {
    val time = TimeSignature(4, 4)
    var start = 0
    val measures = List(measureCount) { index ->
        val length = if (pickup && index == 0) MEASURE_TICKS / 4 else MEASURE_TICKS
        Measure(index, start, length, time, KeySignature(0), emptyList()).also { start += length }
    }
    return Score("Test", measures, TempoMap(listOf(TempoChange(0, 120.0))))
}

private fun partition(measureCount: Int, pickup: Boolean = false) =
    SectionPartitioner.partition(scoreWithMeasures(measureCount, pickup), PIECE_ID, BPM)

private fun List<Section>.summary() = map { Triple(it.kind, it.startMeasure, it.endMeasure) }

class SectionPartitionerTest {
    @Test
    fun whenPieceHasSixteenMeasures_thenEightMincedTwoChoppedAndOneWhole() {
        val sections = partition(16)

        assertEquals(11, sections.size)
        assertEquals((0 until 8).map { Triple(SectionKind.MINCED, it * 2, it * 2 + 1) }, sections.summary().take(8))
        assertEquals(
            listOf(Triple(SectionKind.CHOPPED, 0, 7), Triple(SectionKind.CHOPPED, 8, 15), Triple(SectionKind.WHOLE, 0, 15)),
            sections.summary().drop(8),
        )
    }

    @Test
    fun whenPieceHasSixteenMeasures_thenLabelsCountFromOneAndOrderIndexAscends() {
        val sections = partition(16)

        assertEquals("Bars 1–2", sections.first().label)
        assertEquals("Bars 15–16", sections[7].label)
        assertEquals("Bars 9–16", sections[9].label)
        assertEquals("Whole piece", sections.last().label)
        assertEquals((0..10).toList(), sections.map { it.orderIndex })
    }

    @Test
    fun whenSectionsAreCreated_thenTheyAreNewForBothHandsAtTheGivenTempo() {
        val sections = partition(4)

        assertTrue(sections.all { it.id == 0L && it.pieceId == PIECE_ID })
        assertTrue(sections.all { it.hands == HandSelection.BOTH && it.targetBpm == BPM })
    }

    @Test
    fun whenMeasuresDoNotFillTheLastGroup_thenTheRemainderIsItsOwnShorterSection() {
        val sections = partition(11)

        assertEquals(
            listOf(0 to 1, 2 to 3, 4 to 5, 6 to 7, 8 to 9, 10 to 10),
            sections.filter { it.kind == SectionKind.MINCED }.map { it.startMeasure to it.endMeasure },
        )
        assertEquals(
            listOf(0 to 7, 8 to 10),
            sections.filter { it.kind == SectionKind.CHOPPED }.map { it.startMeasure to it.endMeasure },
        )
        assertEquals("Bar 11", sections[5].label)
        assertEquals("Bars 9–11", sections[7].label)
    }

    @Test
    fun whenFirstMeasureIsAPickup_thenItJoinsTheFirstGroupInsteadOfCounting() {
        val sections = partition(11, pickup = true)

        assertEquals(
            listOf(0 to 2, 3 to 4, 5 to 6, 7 to 8, 9 to 10),
            sections.filter { it.kind == SectionKind.MINCED }.map { it.startMeasure to it.endMeasure },
        )
        // The remainder of the chopped groups, 9..10, duplicates the last minced section.
        assertEquals(
            listOf(0 to 8),
            sections.filter { it.kind == SectionKind.CHOPPED }.map { it.startMeasure to it.endMeasure },
        )
        assertEquals("Bars 1–3", sections.first().label)
    }

    @Test
    fun whenPieceHasOneMeasure_thenOnlyTheMincedSectionRemains() {
        assertEquals(listOf(Triple(SectionKind.MINCED, 0, 0)), partition(1).summary())
        assertEquals("Bar 1", partition(1).single().label)
    }

    @Test
    fun whenPieceHasTwoMeasures_thenTheFinestKindIsKept() {
        assertEquals(listOf(Triple(SectionKind.MINCED, 0, 1)), partition(2).summary())
    }

    @Test
    fun whenPieceHasThreeMeasures_thenTheWholeIsDroppedAsDuplicateOfTheChoppedSection() {
        assertEquals(
            listOf(Triple(SectionKind.MINCED, 0, 1), Triple(SectionKind.MINCED, 2, 2), Triple(SectionKind.CHOPPED, 0, 2)),
            partition(3).summary(),
        )
    }

    @Test
    fun whenPieceHasNineMeasures_thenWholeStaysAndTheLastChoppedSectionIsDroppedAsDuplicate() {
        val sections = partition(9)

        assertEquals(Triple(SectionKind.WHOLE, 0, 8), sections.summary().last())
        assertEquals(listOf(Triple(SectionKind.CHOPPED, 0, 7)), sections.summary().filter { it.first == SectionKind.CHOPPED })
        assertEquals(7, sections.size)
    }

    @Test
    fun whenPieceIsOnlyAPickup_thenTheWholeIsTheOnlySection() {
        assertEquals(listOf(Triple(SectionKind.WHOLE, 0, 0)), partition(1, pickup = true).summary())
    }

    @Test
    fun whenScoreHasNoMeasures_thenThereAreNoSections() {
        assertTrue(partition(0).isEmpty())
    }
}
