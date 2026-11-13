package com.openpiano.domain.model

enum class SectionKind { MINCED, CHOPPED, WHOLE, CUSTOM }

/** A measure range of a piece used for looping / Learn mode. Measures are 0-based, [endMeasure] inclusive. */
data class Section(
    val id: Long,
    val pieceId: Long,
    val label: String,
    val kind: SectionKind,
    val startMeasure: Int,
    val endMeasure: Int,
    val hands: HandSelection,
    val targetBpm: Double,
    val orderIndex: Int,
)

/** One step of the Learn progression for a section. [speedPercent] is 60, 80 or 100. */
data class LearnStep(val hands: HandSelection, val speedPercent: Int)
