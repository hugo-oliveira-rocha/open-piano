package com.openpiano.domain.learn

import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.LearnStep
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.Section
import kotlin.math.max

/** The best result of a step; [passed] stays true once a pass met the threshold. */
data class StepRecord(val bestAccuracy: Float, val passed: Boolean)

/** [unlocked] is true when every earlier step of the section is passed. */
data class StepStatus(val step: LearnStep, val bestAccuracy: Float?, val passed: Boolean, val unlocked: Boolean)

class SectionSteps(val section: Section, val statuses: List<StepStatus>) {
    val passedCount: Int get() = statuses.count { it.passed }
    val isMastered: Boolean get() = statuses.all { it.passed }
}

data class PathPosition(val section: Section, val step: LearnStep)

/** What happens when a pass of a step in Learn mode ends. */
sealed interface PassDecision {
    /** The step is not passed: the loop plays on. */
    data object Repeat : PassDecision

    /** Moves straight on to [next]. */
    data class Advance(val next: PathPosition) : PassDecision

    /** Stops with the result; [next] is null when every step of the path is mastered. */
    data class Finish(val next: PathPosition?) : PassDecision
}

/** The fixed progression that masters a section: each speed tier with the right hand, the left hand, then both. */
object LearnPath {
    const val PASS_ACCURACY = 0.9f
    val SPEED_TIERS = listOf(60, 80, 100)

    private val HAND_ORDER = listOf(HandSelection.RIGHT, HandSelection.LEFT, HandSelection.BOTH)

    fun isPass(accuracy: Float) = accuracy >= PASS_ACCURACY

    /**
     * A section assigned to one hand has only that hand's steps. A step is skipped when its hands have no note to strike
     * in the section, so a section without any notes has no steps and counts as mastered.
     */
    fun stepsFor(section: Section, score: Score): List<LearnStep> {
        val struck = score.measures.subList(section.startMeasure, section.endMeasure + 1)
            .flatMap { it.notes }
            .filterNot { it.tieStop }
        val hands = HAND_ORDER.filter { candidate ->
            (section.hands == HandSelection.BOTH || section.hands == candidate) && struck.any { candidate.includes(it.hand) }
        }
        return SPEED_TIERS.flatMap { speed -> hands.map { LearnStep(it, speed) } }
    }

    fun statuses(steps: List<LearnStep>, progress: Map<LearnStep, StepRecord>): List<StepStatus> {
        var unlocked = true
        return steps.map { step ->
            val record = progress[step]
            val passed = record?.passed == true
            StepStatus(step, record?.bestAccuracy, passed, unlocked).also { unlocked = unlocked && passed }
        }
    }

    /** The step to work on next in a section, or null when it is mastered. */
    fun nextStep(statuses: List<StepStatus>): LearnStep? = statuses.firstOrNull { it.unlocked && !it.passed }?.step

    /**
     * The next step to work on: in [after] if it has one left, else in the sections that follow it in order and then, so
     * that null means everything is mastered, in those before it. Without [after] the search starts at the first section.
     */
    fun nextPosition(path: List<SectionSteps>, after: Section? = null): PathPosition? {
        val from = path.indexOfFirst { it.section.id == after?.id }.coerceAtLeast(0)
        return (path.drop(from) + path.take(from)).firstNotNullOfOrNull { steps ->
            nextStep(steps.statuses)?.let { PathPosition(steps.section, it) }
        }
    }

    fun recordResult(previous: StepRecord?, accuracy: Float) = StepRecord(
        bestAccuracy = max(previous?.bestAccuracy ?: 0f, accuracy),
        passed = previous?.passed == true || isPass(accuracy),
    )

    /** [next] is the position that follows the step the pass belongs to, with the pass already recorded. */
    fun afterPass(accuracy: Float, autoAdvance: Boolean, next: PathPosition?): PassDecision = when {
        !isPass(accuracy) -> PassDecision.Repeat
        autoAdvance && next != null -> PassDecision.Advance(next)
        else -> PassDecision.Finish(next)
    }
}

/** The records of a piece's sections, with the questions the Learn screen and a Learn session ask of them. */
class LearnProgress(
    private val score: Score,
    sections: List<Section>,
    private val records: Map<Long, Map<LearnStep, StepRecord>>,
) {
    /** In section order. */
    val path: List<SectionSteps> = sections.sortedBy { it.orderIndex }.map {
        SectionSteps(it, LearnPath.statuses(LearnPath.stepsFor(it, score), records[it.id].orEmpty()))
    }

    fun next(after: Section? = null): PathPosition? = LearnPath.nextPosition(path, after)

    /** Null when the section does not exist or does not have the step. */
    fun positionOf(sectionId: Long, step: LearnStep): PathPosition? =
        path.firstOrNull { it.section.id == sectionId && it.statuses.any { status -> status.step == step } }
            ?.let { PathPosition(it.section, step) }

    /** The first unlocked step after the given one, in section order, or null if there is none. */
    fun nextUnlocked(section: Section, step: LearnStep): PathPosition? = path
        .flatMap { steps -> steps.statuses.map { PathPosition(steps.section, it.step) to it.unlocked } }
        .dropWhile { (position, _) -> position.section.id != section.id || position.step != step }
        .drop(1)
        .firstOrNull { (_, unlocked) -> unlocked }
        ?.first

    fun recordOf(section: Section, step: LearnStep): StepRecord? = records[section.id]?.get(step)

    fun withRecord(section: Section, step: LearnStep, record: StepRecord) = LearnProgress(
        score,
        path.map { it.section },
        records + (section.id to records[section.id].orEmpty() + (step to record)),
    )

    fun withTargetBpm(sectionId: Long, targetBpm: Double) = LearnProgress(
        score,
        path.map { if (it.section.id == sectionId) it.section.copy(targetBpm = targetBpm) else it.section },
        records,
    )
}
