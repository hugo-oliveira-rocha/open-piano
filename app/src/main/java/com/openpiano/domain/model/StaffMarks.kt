package com.openpiano.domain.model

enum class Clef { TREBLE, BASS }

/** The clef a hand reads when nothing says otherwise. */
val Hand.defaultClef: Clef get() = if (this == Hand.RIGHT) Clef.TREBLE else Clef.BASS

/** [clef] is in force for [hand] from [tick] until that hand's next change. */
data class ClefChange(val tick: Int, val hand: Hand, val clef: Clef)

/**
 * A span, [endTick] exclusive, whose notes sound [octaves] above where they are written: +1 is 8va, -1 is 8vb,
 * +2 is 15ma and -2 is 15mb.
 */
data class OctaveShift(val startTick: Int, val endTick: Int, val hand: Hand, val octaves: Int)

/**
 * Display-only marks, both lists sorted by tick; [NoteEvent.pitch] and [NoteEvent.spelling] stay at sounding pitch.
 * A hand with no clef at the start reads its [defaultClef].
 */
data class StaffMarks(val clefs: List<ClefChange>, val octaveShifts: List<OctaveShift>)
