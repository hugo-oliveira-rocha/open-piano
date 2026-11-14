package com.openpiano.notation.layout

import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.PPQ
import com.openpiano.domain.model.Score
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EngraverStructureTest {
    /** Four quarter notes per measure in the right hand and a half note per half measure in the left. */
    private fun twelveMeasures(): Score {
        val notes = (0 until 12).flatMap { m ->
            val start = m * 1920
            List(4) { note(Step.C + it, 5, start + it * PPQ) } +
                List(2) { note(Step.C + it, 3, start + it * 960, duration = 960, hand = Hand.LEFT) }
        }
        return scoreOf(notes, measureCount = 12)
    }

    @Test
    fun everyNoteIdAppearsExactlyOnceAsNotehead() {
        val score = twelveMeasures()
        val engraved = engraveWrapped(score, 60f)

        val drawn = engraved.systems.flatMap { it.noteIds.asList() }
        assertEquals(score.notes.indices.toList(), drawn.sorted())
        val glyphIds = engraved.systems.flatMap { system -> system.glyphs.noteId.filter { it >= 0 } }
        assertEquals(score.notes.indices.toList(), glyphIds.sorted())
    }

    @Test
    fun noteheadsMoveRightWithOnsetAndShareColumnsAcrossStaves() {
        val notes = List(4) { note(Step.C, 5, it * PPQ) } +
            listOf(note(Step.C, 3, 0, duration = 960, hand = Hand.LEFT), note(Step.G, 2, 960, duration = 960, hand = Hand.LEFT))
        val score = scoreOf(notes)
        val system = engraveSingleLine(score).systems.single()

        val xByTick = score.notes.groupBy { it.startTick }.mapValues { (_, group) -> group.map { system.headX(it.id) } }
        xByTick.values.forEach { xs -> assertEquals("one column per onset", 1, xs.distinct().size) }
        val columns = xByTick.toSortedMap().values.map { it.first() }
        assertEquals(columns.sorted(), columns)
        assertEquals(columns.size, columns.distinct().size)
    }

    @Test
    fun measuresDoNotOverlapAndBarlinesIncrease() {
        val system = engraveWrapped(twelveMeasures(), 200f).systems.first()

        for (i in 0 until system.measureCount) {
            assertTrue("measure $i has positive width", system.measureX[i + 1] - system.measureX[i] > 1f)
        }
        assertTrue(system.measureX.last() < system.width)
    }

    @Test
    fun wrappedSystemsFitTheWidthAndAllButTheLastAreJustified() {
        val engraved = engraveWrapped(twelveMeasures(), 60f)

        assertTrue(engraved.systems.size > 1)
        engraved.systems.forEach { assertTrue(it.measureCount == 1 || it.width <= 60f + 1e-3f) }
        engraved.systems.dropLast(1).forEach { assertEquals(60f, it.width, 1e-3f) }
        assertEquals((0 until 12).toList(), engraved.systems.flatMap { it.firstMeasure until it.endMeasure })
    }

    @Test
    fun anOverlongMeasureGetsASystemOfItsOwn() {
        val notes = List(32) { note(Step.C + it % 7, 5, it * 60, duration = 60) }
        val engraved = engraveWrapped(scoreOf(notes, measureCount = 2), 20f)

        assertEquals(2, engraved.systems.size)
        assertTrue(engraved.systems.all { it.measureCount == 1 })
        assertTrue(engraved.systems.first().width > 20f)
    }

    @Test
    fun singleLineLayoutYieldsOneSystemRegardlessOfWidth() {
        val score = twelveMeasures()

        for (width in listOf(0f, 30f, 1000f)) {
            val engraved = Engraver.engrave(score, ScoreLayout.SINGLE_LINE, width)
            assertEquals(1, engraved.systems.size)
            assertEquals(12, engraved.systems.single().measureCount)
        }
    }

    @Test
    fun xAtTickIsMonotonicAndHitsColumnsAndTheFinalBarline() {
        val score = twelveMeasures()
        val system = engraveSingleLine(score).systems.single()

        var previous = Float.NEGATIVE_INFINITY
        var tick = 0.0
        while (tick <= score.totalTicks) {
            val x = system.xAtTick(tick)
            assertTrue("x at $tick went backwards", x >= previous)
            previous = x
            tick += 7.0
        }
        score.notes.filter { it.hand == Hand.RIGHT }.forEach {
            assertEquals(system.headX(it.id), system.xAtTick(it.startTick.toDouble()), 1e-3f)
        }
        assertEquals(system.measureX.last(), system.xAtTick(score.totalTicks.toDouble()), 1e-3f)
    }

    @Test
    fun xAtTickIsContinuousAcrossBarlinesEvenWhereSignaturesSit() {
        val score = scoreOf(List(4) { note(Step.C, 5, it * 1920) }, measureCount = 4)
            .withMeasure(2) { it.copy(key = KeySignature(3)) }
        val system = engraveSingleLine(score).systems.single()

        score.measures.drop(1).forEach {
            val boundary = it.startTick.toDouble()
            assertEquals(system.xAtTick(boundary - 1e-3), system.xAtTick(boundary), 1e-2f)
            assertEquals(system.xAtTick(boundary + 1e-3), system.xAtTick(boundary), 1e-2f)
        }
    }

    @Test
    fun xAtTickInterpolatesBetweenColumns() {
        val system = engraveSingleLine(scoreOf(listOf(note(Step.C, 5, 0), note(Step.D, 5, PPQ)))).systems.single()

        val first = system.xAtTick(0.0)
        val second = system.xAtTick(PPQ.toDouble())
        assertEquals((first + second) / 2, system.xAtTick(PPQ / 2.0), 1e-3f)
    }

    @Test
    fun xAtTickClampsOutsideTheSystem() {
        val system = engraveSingleLine(twelveMeasures()).systems.single()

        assertEquals(system.xAtTick(0.0), system.xAtTick(-500.0), 0f)
        assertEquals(system.measureX.last(), system.xAtTick(1e9), 0f)
    }

    @Test
    fun measureAndSystemLookupsAreConsistent() {
        val score = twelveMeasures()
        val engraved = engraveWrapped(score, 60f)

        engraved.systems.forEachIndexed { systemIndex, system ->
            for (measure in system.firstMeasure until system.endMeasure) {
                val local = measure - system.firstMeasure
                val middle = (system.measureX[local] + system.measureX[local + 1]) / 2
                assertEquals(measure, system.measureAtX(middle))
                assertEquals(systemIndex, engraved.systemIndexForMeasure(measure))
                assertEquals(systemIndex, engraved.systemIndexForTick(score.measures[measure].startTick.toDouble()))
            }
            assertEquals(system.firstMeasure, system.measureAtX(-10f))
            assertEquals(system.endMeasure - 1, system.measureAtX(system.width + 10f))
        }
    }

    @Test
    fun barlineAtXSnapsToTheNearestBarline() {
        val system = engraveWrapped(twelveMeasures(), 60f).systems.first()
        val left = system.measureX[1]
        val right = system.measureX[2]

        assertEquals(system.firstMeasure + 1, system.barlineAtX(left + 0.1f))
        assertEquals(system.firstMeasure + 2, system.barlineAtX(right - 0.1f))
        assertEquals(system.firstMeasure, system.barlineAtX(-5f))
        assertEquals(system.endMeasure, system.barlineAtX(system.width + 5f))
    }

    @Test
    fun paginateGroupsSystemsByHeightWithAtLeastOneSystemPerPage() {
        val engraved = engraveWrapped(twelveMeasures(), 60f)
        val systemHeight = engraved.systems.first().height

        assertEquals(listOf(engraved.systems.indices), engraved.paginate(systemHeight * engraved.systems.size))
        assertEquals(listOf(0..1, 2..3), engraved.paginate(systemHeight * 2.5f))
        assertEquals(engraved.systems.indices.map { it..it }, engraved.paginate(1f))
    }

    @Test
    fun lookupsClampOutsideTheScore() {
        val engraved = engraveWrapped(twelveMeasures(), 60f)

        assertEquals(0, engraved.systemIndexForTick(-1.0))
        assertEquals(engraved.systems.lastIndex, engraved.systemIndexForTick(1e9))
        assertEquals(engraved.systems.lastIndex, engraved.systemIndexForMeasure(500))
    }
}
