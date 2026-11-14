package com.openpiano.domain.learn

import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.Section
import com.openpiano.domain.model.SectionKind

private const val DEFAULT_SELECTION_MEASURES = 4

/** The measure selection and ordering rules of the section slicer. Measures are 0-based. */
object SectionEditor {
    fun defaultRange(measureCount: Int): IntRange = clamp(0 until DEFAULT_SELECTION_MEASURES, measureCount)

    /** Keeps [range] inside the piece; a reversed range collapses to its start. */
    fun clamp(range: IntRange, measureCount: Int): IntRange {
        val first = range.first.coerceIn(0, measureCount - 1)
        return first..range.last.coerceIn(first, measureCount - 1)
    }

    /** A tap starts the selection at the tapped measure and keeps its length, cut off at the end of the piece. */
    fun moveSelection(range: IntRange, tappedMeasure: Int, measureCount: Int): IntRange =
        clamp(tappedMeasure..tappedMeasure + (range.last - range.first), measureCount)

    /** New sections go after all existing ones, so that they come last on the Learn path. */
    fun nextOrderIndex(sections: List<Section>): Int = (sections.maxOfOrNull { it.orderIndex } ?: -1) + 1
}

/** The custom section being composed: a new one, or an edit of the saved section [editing]. */
data class SectionDraft(
    val range: IntRange,
    val label: String,
    val hands: HandSelection,
    val targetBpm: Double,
    val editing: Section? = null,
    /** While true the label is the default one for [range] and changes with it. */
    val labelFollowsRange: Boolean = true,
) {
    /** The progress of a section is bound to its measures and hands, so changing either makes it describe another task. */
    val resetsProgress: Boolean
        get() = editing != null && (range.first != editing.startMeasure || range.last != editing.endMeasure || hands != editing.hands)

    fun withRange(range: IntRange) = copy(range = range, label = if (labelFollowsRange) barsLabel(range) else label)

    fun withLabel(label: String) = copy(label = label, labelFollowsRange = false)

    fun isValid(measureCount: Int): Boolean =
        label.isNotBlank() && !range.isEmpty() && range.first >= 0 && range.last < measureCount

    /** The section to save, or null when the draft is not [isValid]. A new section goes at [nextOrderIndex]. */
    fun toSection(pieceId: Long, measureCount: Int, nextOrderIndex: Int): Section? =
        takeIf { isValid(measureCount) }?.let {
            Section(
                id = editing?.id ?: 0,
                pieceId = pieceId,
                label = label.trim(),
                kind = SectionKind.CUSTOM,
                startMeasure = range.first,
                endMeasure = range.last,
                hands = hands,
                targetBpm = targetBpm,
                orderIndex = editing?.orderIndex ?: nextOrderIndex,
            )
        }

    companion object {
        fun forNew(range: IntRange, targetBpm: Double) = SectionDraft(range, barsLabel(range), HandSelection.BOTH, targetBpm)

        fun forEditing(section: Section): SectionDraft {
            val range = section.startMeasure..section.endMeasure
            return SectionDraft(
                range = range,
                label = section.label,
                hands = section.hands,
                targetBpm = section.targetBpm,
                editing = section,
                labelFollowsRange = section.label == barsLabel(range),
            )
        }
    }
}
