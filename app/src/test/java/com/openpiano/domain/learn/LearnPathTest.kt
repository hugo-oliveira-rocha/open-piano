package com.openpiano.domain.learn

import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.LearnStep
import com.openpiano.domain.model.Measure
import com.openpiano.domain.model.NoteEvent
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.Section
import com.openpiano.domain.model.SectionKind
import com.openpiano.domain.model.Spelling
import com.openpiano.domain.model.TempoChange
import com.openpiano.domain.model.TempoMap
import com.openpiano.domain.model.TimeSignature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MEASURE_TICKS = 1920

private val RIGHT = HandSelection.RIGHT
private val LEFT = HandSelection.LEFT
private val BOTH = HandSelection.BOTH

private fun step(hands: HandSelection, speed: Int) = LearnStep(hands, speed)

/** One quarter note per listed hand in each measure; a measure listing no hand is a rest. */
private fun scoreWith(vararg handsPerMeasure: List<Hand>, tieStopInFirst: Boolean = false): Score {
    val key = KeySignature(0)
    var id = 0
    val measures = handsPerMeasure.mapIndexed { index, hands ->
        val start = index * MEASURE_TICKS
        val notes = hands.map { hand ->
            val pitch = if (hand == Hand.RIGHT) 60 else 48
            NoteEvent(id++, pitch, Spelling.fromMidi(pitch, key), start, 480, hand, voice = 1, tieStop = tieStopInFirst && index == 0)
        }
        Measure(index, start, MEASURE_TICKS, TimeSignature(4, 4), key, notes)
    }
    return Score("Test", measures, TempoMap(listOf(TempoChange(0, 120.0))))
}

private val bothHands = listOf(Hand.RIGHT, Hand.LEFT)

private fun section(
    id: Long,
    orderIndex: Int = id.toInt(),
    hands: HandSelection = BOTH,
    start: Int = 0,
    end: Int = 0,
) = Section(id, 1, "Section $id", SectionKind.MINCED, start, end, hands, 100.0, orderIndex)

private fun passed(accuracy: Float = 0.95f) = StepRecord(accuracy, passed = true)

class LearnPathStepsTest {
    @Test
    fun whenSectionIsForBothHands_thenEachSpeedTierHasRightLeftThenBoth() {
        val steps = LearnPath.stepsFor(section(1), scoreWith(bothHands))

        assertEquals(
            listOf(
                step(RIGHT, 60), step(LEFT, 60), step(BOTH, 60),
                step(RIGHT, 80), step(LEFT, 80), step(BOTH, 80),
                step(RIGHT, 100), step(LEFT, 100), step(BOTH, 100),
            ),
            steps,
        )
    }

    @Test
    fun whenSectionIsAssignedToOneHand_thenOnlyThatHandsStepsRemain() {
        val score = scoreWith(bothHands)

        assertEquals(listOf(60, 80, 100), LearnPath.stepsFor(section(1, hands = RIGHT), score).map { it.speedPercent })
        assertEquals(setOf(RIGHT), LearnPath.stepsFor(section(1, hands = RIGHT), score).map { it.hands }.toSet())
        assertEquals(setOf(LEFT), LearnPath.stepsFor(section(1, hands = LEFT), score).map { it.hands }.toSet())
    }

    @Test
    fun whenAHandHasNoNotesInTheSection_thenItsStepsAreSkippedButBothRemains() {
        val score = scoreWith(listOf(Hand.RIGHT), listOf(Hand.RIGHT, Hand.LEFT))

        val steps = LearnPath.stepsFor(section(1, start = 0, end = 0), score)

        assertEquals(listOf(step(RIGHT, 60), step(BOTH, 60), step(RIGHT, 80), step(BOTH, 80), step(RIGHT, 100), step(BOTH, 100)), steps)
    }

    @Test
    fun whenNotesOfAHandLieOutsideTheSection_thenTheyDoNotCount() {
        val score = scoreWith(listOf(Hand.RIGHT), listOf(Hand.LEFT))

        val steps = LearnPath.stepsFor(section(1, start = 1, end = 1), score)

        assertEquals(setOf(LEFT, BOTH), steps.map { it.hands }.toSet())
    }

    @Test
    fun whenTheOnlyNoteOfAHandIsATiedContinuation_thenThereIsNothingToStrikeForIt() {
        val score = scoreWith(listOf(Hand.RIGHT), tieStopInFirst = true)

        assertTrue(LearnPath.stepsFor(section(1), score).isEmpty())
    }

    @Test
    fun whenSectionHasOnlyRests_thenThereAreNoSteps() {
        assertTrue(LearnPath.stepsFor(section(1), scoreWith(emptyList())).isEmpty())
    }
}

class LearnPathStatusTest {
    private val steps = listOf(step(RIGHT, 60), step(LEFT, 60), step(BOTH, 60))

    @Test
    fun whenNothingIsPassed_thenOnlyTheFirstStepIsUnlocked() {
        val statuses = LearnPath.statuses(steps, emptyMap())

        assertEquals(listOf(true, false, false), statuses.map { it.unlocked })
        assertTrue(statuses.none { it.passed })
        assertTrue(statuses.all { it.bestAccuracy == null })
    }

    @Test
    fun whenAStepIsPassed_thenTheNextOneUnlocks() {
        val statuses = LearnPath.statuses(steps, mapOf(step(RIGHT, 60) to passed(0.93f)))

        assertEquals(listOf(true, true, false), statuses.map { it.unlocked })
        assertEquals(listOf(true, false, false), statuses.map { it.passed })
        assertEquals(0.93f, statuses.first().bestAccuracy)
    }

    @Test
    fun whenAnEarlierStepIsNotPassed_thenLaterPassedStepsStayLockedBehindIt() {
        val statuses = LearnPath.statuses(
            steps,
            mapOf(step(RIGHT, 60) to StepRecord(0.5f, passed = false), step(LEFT, 60) to passed()),
        )

        assertEquals(listOf(true, false, false), statuses.map { it.unlocked })
        assertEquals(0.5f, statuses.first().bestAccuracy)
    }

    @Test
    fun whenNothingIsPassed_thenTheNextStepIsTheFirst() {
        assertEquals(step(RIGHT, 60), LearnPath.nextStep(LearnPath.statuses(steps, emptyMap())))
    }

    @Test
    fun whenSomeStepsArePassed_thenTheNextStepIsTheFirstUnpassed() {
        val progress = mapOf(step(RIGHT, 60) to passed(), step(LEFT, 60) to passed())

        assertEquals(step(BOTH, 60), LearnPath.nextStep(LearnPath.statuses(steps, progress)))
    }

    @Test
    fun whenEveryStepIsPassed_thenTheSectionIsMasteredAndThereIsNoNextStep() {
        val progress = steps.associateWith { passed() }

        val statuses = LearnPath.statuses(steps, progress)

        assertNull(LearnPath.nextStep(statuses))
        assertTrue(SectionSteps(section(1), statuses).isMastered)
        assertEquals(3, SectionSteps(section(1), statuses).passedCount)
    }

    @Test
    fun whenAccuracyIsNinetyPercent_thenItPassesButJustBelowDoesNot() {
        assertTrue(LearnPath.isPass(0.9f))
        assertFalse(LearnPath.isPass(0.899f))
    }
}

class LearnPathNextPositionTest {
    private val steps = listOf(step(RIGHT, 60), step(LEFT, 60))

    private fun sectionSteps(section: Section, vararg passedSteps: LearnStep) =
        SectionSteps(section, LearnPath.statuses(steps, passedSteps.associateWith { passed() }))

    private val first = section(1)
    private val second = section(2)
    private val third = section(3)

    @Test
    fun whenNoSectionIsGiven_thenTheFirstUnmasteredSectionsFirstUnpassedStepIsNext() {
        val path = listOf(sectionSteps(first, *steps.toTypedArray()), sectionSteps(second, step(RIGHT, 60)), sectionSteps(third))

        assertEquals(PathPosition(second, step(LEFT, 60)), LearnPath.nextPosition(path))
    }

    @Test
    fun whenTheCurrentSectionHasAnUnpassedStepLeft_thenItIsNextInThatSection() {
        val path = listOf(sectionSteps(first), sectionSteps(second, step(RIGHT, 60)), sectionSteps(third))

        assertEquals(PathPosition(second, step(LEFT, 60)), LearnPath.nextPosition(path, after = second))
    }

    @Test
    fun whenTheCurrentSectionIsMastered_thenTheNextUnmasteredSectionFollowsSkippingMasteredOnes() {
        val path = listOf(
            sectionSteps(first),
            sectionSteps(second, *steps.toTypedArray()),
            sectionSteps(third, *steps.toTypedArray()),
            sectionSteps(section(4)),
        )

        assertEquals(PathPosition(section(4), step(RIGHT, 60)), LearnPath.nextPosition(path, after = second))
    }

    @Test
    fun whenNoLaterSectionIsLeft_thenTheSearchWrapsToEarlierUnmasteredSections() {
        val path = listOf(sectionSteps(first), sectionSteps(second, *steps.toTypedArray()))

        assertEquals(PathPosition(first, step(RIGHT, 60)), LearnPath.nextPosition(path, after = second))
    }

    @Test
    fun whenEverySectionIsMastered_thenThereIsNoNextPosition() {
        val path = listOf(sectionSteps(first, *steps.toTypedArray()), sectionSteps(second, *steps.toTypedArray()))

        assertNull(LearnPath.nextPosition(path))
        assertNull(LearnPath.nextPosition(path, after = second))
    }

    @Test
    fun whenThereIsNoSection_thenThereIsNoNextPosition() {
        assertNull(LearnPath.nextPosition(emptyList()))
    }
}

class LearnPathRecordTest {
    @Test
    fun whenFirstResultFails_thenBestAccuracyIsKeptAndStepIsNotPassed() {
        assertEquals(StepRecord(0.6f, passed = false), LearnPath.recordResult(null, 0.6f))
    }

    @Test
    fun whenResultIsWorseThanBefore_thenBestAccuracyStays() {
        assertEquals(StepRecord(0.8f, passed = false), LearnPath.recordResult(StepRecord(0.8f, passed = false), 0.5f))
    }

    @Test
    fun whenResultMeetsThreshold_thenStepIsPassed() {
        assertEquals(StepRecord(0.9f, passed = true), LearnPath.recordResult(StepRecord(0.8f, passed = false), 0.9f))
    }

    @Test
    fun whenStepWasPassedBefore_thenItStaysPassedAfterAWorsePass() {
        assertEquals(StepRecord(0.95f, passed = true), LearnPath.recordResult(passed(0.95f), 0.3f))
    }
}

class LearnPathAfterPassTest {
    private val next = PathPosition(section(2), step(RIGHT, 60))

    @Test
    fun whenPassFails_thenTheLoopRepeatsWhateverTheAutoAdvanceSetting() {
        assertEquals(PassDecision.Repeat, LearnPath.afterPass(0.5f, autoAdvance = true, next = next))
        assertEquals(PassDecision.Repeat, LearnPath.afterPass(0.5f, autoAdvance = false, next = next))
    }

    @Test
    fun whenPassSucceedsWithAutoAdvance_thenItMovesOnToTheNextStep() {
        assertEquals(PassDecision.Advance(next), LearnPath.afterPass(0.95f, autoAdvance = true, next = next))
    }

    @Test
    fun whenPassSucceedsWithoutAutoAdvance_thenItFinishesAndOffersTheNextStep() {
        assertEquals(PassDecision.Finish(next), LearnPath.afterPass(0.95f, autoAdvance = false, next = next))
    }

    @Test
    fun whenPassSucceedsAtTheEndOfThePath_thenItFinishesWithoutANextStepEvenWithAutoAdvance() {
        assertEquals(PassDecision.Finish(null), LearnPath.afterPass(0.95f, autoAdvance = true, next = null))
        assertEquals(PassDecision.Finish(null), LearnPath.afterPass(0.95f, autoAdvance = false, next = null))
    }
}

class LearnProgressTest {
    private val score = scoreWith(bothHands, bothHands)
    private val first = section(1, start = 0, end = 0)
    private val second = section(2, start = 1, end = 1)

    private fun progress(records: Map<Long, Map<LearnStep, StepRecord>> = emptyMap()) =
        LearnProgress(score, listOf(second, first), records)

    @Test
    fun whenSectionsAreGivenOutOfOrder_thenThePathFollowsTheOrderIndex() {
        assertEquals(listOf(1L, 2L), progress().path.map { it.section.id })
    }

    @Test
    fun whenNothingIsRecorded_thenNextIsTheFirstStepOfTheFirstSection() {
        assertEquals(PathPosition(first, step(RIGHT, 60)), progress().next())
    }

    @Test
    fun whenAResultIsRecorded_thenItUnlocksTheFollowingStepAndMovesNextOn() {
        val updated = progress().withRecord(first, step(RIGHT, 60), passed())

        assertEquals(PathPosition(first, step(LEFT, 60)), updated.next(after = first))
        assertEquals(PathPosition(first, step(LEFT, 60)), updated.nextUnlocked(first, step(RIGHT, 60)))
        assertEquals(passed(), updated.recordOf(first, step(RIGHT, 60)))
    }

    @Test
    fun whenNothingIsPassed_thenSkippingAheadLeadsToTheNextSectionsFirstStep() {
        assertEquals(PathPosition(second, step(RIGHT, 60)), progress().nextUnlocked(first, step(RIGHT, 60)))
    }

    @Test
    fun whenAStepIsPassed_thenSkippingLeadsToTheStepItUnlockedAndNothingFollowsTheLastStep() {
        val records = mapOf(2L to mapOf(step(RIGHT, 60) to passed()))

        assertEquals(PathPosition(second, step(LEFT, 60)), progress(records).nextUnlocked(second, step(RIGHT, 60)))
        assertNull(progress().nextUnlocked(second, step(BOTH, 100)))
    }

    @Test
    fun whenStepOrSectionDoesNotExist_thenThereIsNoPosition() {
        assertEquals(PathPosition(first, step(BOTH, 80)), progress().positionOf(1, step(BOTH, 80)))
        assertNull(progress().positionOf(1, step(RIGHT, 70)))
        assertNull(progress().positionOf(99, step(RIGHT, 60)))
    }

    @Test
    fun whenTargetTempoChanges_thenOnlyThatSectionIsUpdated() {
        val updated = progress().withTargetBpm(2, 72.0)

        assertEquals(listOf(100.0, 72.0), updated.path.map { it.section.targetBpm })
    }
}
