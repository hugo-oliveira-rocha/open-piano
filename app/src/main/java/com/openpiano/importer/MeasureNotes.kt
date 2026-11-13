package com.openpiano.importer

import com.openpiano.domain.model.Measure
import com.openpiano.domain.model.NoteEvent

/** Index of the measure containing [tick]; ticks outside the score clamp to the first / last measure. */
internal fun List<Measure>.indexAt(tick: Int): Int {
    val found = binarySearchBy(tick) { it.startTick }
    return (if (found >= 0) found else -found - 2).coerceAtLeast(0)
}

/** Distributes [notes], already sorted by (startTick, pitch), into the measure containing each start. */
internal fun List<Measure>.withNotes(notes: List<NoteEvent>): List<Measure> {
    val byMeasure = notes.groupBy { indexAt(it.startTick) }
    return mapIndexed { index, measure -> measure.copy(notes = byMeasure[index].orEmpty()) }
}
