package com.openpiano.domain.model

/** Ticks per quarter note. */
const val PPQ = 480

/** RIGHT = treble / staff 1, LEFT = bass / staff 2. */
enum class Hand { RIGHT, LEFT }

enum class HandSelection {
    RIGHT, LEFT, BOTH;

    fun includes(hand: Hand): Boolean = when (this) {
        RIGHT -> hand == Hand.RIGHT
        LEFT -> hand == Hand.LEFT
        BOTH -> true
    }
}

data class TimeSignature(val beats: Int, val beatType: Int) {
    val ticksPerBeat: Int get() = PPQ * 4 / beatType
    val ticksPerMeasure: Int get() = beats * ticksPerBeat
}

/** [fifths] ranges from -7 to +7; 0 is C major / A minor. */
data class KeySignature(val fifths: Int)

data class NoteEvent(
    /** Unique within the Score, dense 0..n-1 in (startTick, pitch) order; used as the index for colour state. */
    val id: Int,
    /** MIDI note number. */
    val pitch: Int,
    val spelling: Spelling,
    /** Absolute, from the start of the score. */
    val startTick: Int,
    val durationTicks: Int,
    val hand: Hand,
    val voice: Int,
    /** Tied to a following note of the same pitch. */
    val tieStart: Boolean = false,
    /** Continuation of a previous note; must not be re-struck. */
    val tieStop: Boolean = false,
)

data class Measure(
    /** 0-based. */
    val index: Int,
    val startTick: Int,
    /** Actual length; pickup measures may be shorter than [TimeSignature.ticksPerMeasure]. */
    val lengthTicks: Int,
    val time: TimeSignature,
    val key: KeySignature,
    /** Notes whose startTick lies in this measure, sorted by (startTick, pitch). */
    val notes: List<NoteEvent>,
)

data class Score(
    val title: String,
    val measures: List<Measure>,
    val tempoMap: TempoMap,
    /** Clefs and 8va marks of the source; null when it has none (MIDI), so that they are derived automatically. */
    val staffMarks: StaffMarks? = null,
) {
    val totalTicks: Int = measures.lastOrNull()?.let { it.startTick + it.lengthTicks } ?: 0

    /** All notes flattened; each note's id equals its index. */
    val notes: List<NoteEvent> = measures.flatMap { it.notes }

    init {
        require(notes.indices.all { notes[it].id == it }) { "NoteEvent ids must equal their index in Score.notes" }
    }

    /** Clamps to the first / last measure for ticks outside the score. */
    fun measureAt(tick: Int): Measure {
        val found = measures.binarySearchBy(tick) { it.startTick }
        val index = if (found >= 0) found else -found - 2
        return measures[index.coerceAtLeast(0)]
    }
}
