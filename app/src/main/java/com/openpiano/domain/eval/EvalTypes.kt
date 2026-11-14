package com.openpiano.domain.eval

enum class Verdict { CORRECT, WRONG_NOTE, EARLY, LATE }

/** Real-time (not musical) tolerances, so slowing the tempo does not widen them. */
class EvalConfig(
    /** Same-pitch presses within this distance are CORRECT; a wrong pitch pressed this close to a due note replaces it. */
    val onTimeWindowNanos: Long = 100_000_000,
    /** Same-pitch presses within this distance match a note (EARLY/LATE outside the on-time window); older unmatched notes are missed. */
    val matchWindowNanos: Long = 350_000_000,
)

/** [noteIds] is empty for an extra note; [offsetNanos] is press minus expected in real time (0 for extras and misses). */
class Judgement(val verdict: Verdict, val noteIds: IntArray, val offsetNanos: Long)

class PracticeReport(val totalChords: Int, val completedChords: Int, val wrongPresses: Int, val cleanChords: Int) {
    val accuracy: Float = if (totalChords == 0) 0f else cleanChords.toFloat() / totalChords
}

class PerformanceReport(
    val totalNotes: Int,
    val correct: Int,
    val wrongNotes: Int,
    val early: Int,
    val late: Int,
    val extraNotes: Int,
    /** Over notes judged CORRECT, EARLY or LATE by an actual press; misses are excluded. */
    val meanOffsetNanos: Long,
    private val noteVerdicts: Map<Int, Verdict>,
) {
    val accuracy: Float = if (totalNotes + extraNotes == 0) 0f else correct.toFloat() / (totalNotes + extraNotes)

    /** Null when the score note has no verdict yet. */
    fun verdictOf(noteId: Int): Verdict? = noteVerdicts[noteId]
}
