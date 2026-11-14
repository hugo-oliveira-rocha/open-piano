package com.openpiano.domain.learn

import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.Section
import com.openpiano.domain.model.SectionKind

private const val MINCED_MEASURES = 2
private const val CHOPPED_MEASURES = 8

/** Splits a piece into the automatic Learn sections: minced (2 measures), chopped (8 measures) and the whole piece. */
object SectionPartitioner {
    /**
     * Sections are ordered minced, chopped, whole. A trailing remainder forms a shorter section and a pickup measure joins
     * the first group. A coarser section covering the same measures as a finer one is dropped, so the finest kind is kept.
     * Labels count measures from 1, pickup included, like the results of a take.
     */
    fun partition(score: Score, pieceId: Long, targetBpm: Double): List<Section> {
        val measures = score.measures
        if (measures.isEmpty()) return emptyList()
        val firstFull = if (measures.first().lengthTicks < measures.first().time.ticksPerMeasure) 1 else 0
        val candidates = groups(measures.size, firstFull, MINCED_MEASURES).map { SectionKind.MINCED to it } +
            groups(measures.size, firstFull, CHOPPED_MEASURES).map { SectionKind.CHOPPED to it } +
            (SectionKind.WHOLE to 0..measures.lastIndex)
        val seen = mutableSetOf<IntRange>()
        return candidates
            .filter { (_, range) -> seen.add(range) }
            .mapIndexed { index, (kind, range) ->
                Section(
                    id = 0,
                    pieceId = pieceId,
                    label = label(kind, range),
                    kind = kind,
                    startMeasure = range.first,
                    endMeasure = range.last,
                    hands = HandSelection.BOTH,
                    targetBpm = targetBpm,
                    orderIndex = index,
                )
            }
    }

    private fun groups(measureCount: Int, firstFull: Int, size: Int): List<IntRange> =
        (firstFull until measureCount step size).map { start ->
            (if (start == firstFull) 0 else start)..minOf(start + size - 1, measureCount - 1)
        }

    private fun label(kind: SectionKind, range: IntRange): String =
        if (kind == SectionKind.WHOLE) "Whole piece" else barsLabel(range)
}

/** "Bar 3" or "Bars 3–4": the 0-based [range] is counted from 1, like the results of a take. */
internal fun barsLabel(range: IntRange): String =
    if (range.first == range.last) "Bar ${range.first + 1}" else "Bars ${range.first + 1}–${range.last + 1}"
