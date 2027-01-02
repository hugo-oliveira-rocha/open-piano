package com.openpiano.domain.eval

sealed interface WaitEvent {
    /** The pressed pitch satisfied the current chord; [chordCompleted] means the engine has advanced. */
    class Matched(val noteIds: IntArray, val chordCompleted: Boolean) : WaitEvent

    /** The pressed pitch is not in the current chord; [pendingNoteIds] are its unsatisfied notes. */
    class Wrong(val pitch: Int, val pendingNoteIds: IntArray) : WaitEvent

    /** A satisfied key of the incomplete current chord was released. */
    class Released(val noteIds: IntArray) : WaitEvent

    data object Ignored : WaitEvent
}

/**
 * Practice mode: waits at each chord until all its pitches are held at once; no rhythm judgement. A key whose release
 * the engine is not told of stays satisfied, which is how the keys of the on-screen piano are latched.
 */
class WaitModeEngine(private val timeline: ChordTimeline) {
    private var index = 0
    private val satisfied = mutableSetOf<Int>()
    private var wrongInCurrent = false
    private var wrongPresses = 0
    private var cleanChords = 0

    val currentChord: ExpectedChord? get() = timeline.chords.getOrNull(index)

    val isFinished: Boolean get() = index >= timeline.chords.size

    val currentTick: Int? get() = currentChord?.tick

    /** The pitches of the current chord that no key satisfies yet; empty once finished. */
    val pendingPitches: Set<Int>
        get() = currentChord?.notes.orEmpty().map { it.pitch }.filterNot { it in satisfied }.toSet()

    fun isSatisfied(pitch: Int): Boolean = pitch in satisfied

    fun onNoteOn(pitch: Int): WaitEvent {
        val chord = currentChord ?: return WaitEvent.Ignored
        val expected = chord.notes.firstOrNull { it.pitch == pitch }
        if (expected == null) {
            wrongPresses++
            wrongInCurrent = true
            val pending = chord.notes.filter { it.pitch !in satisfied }.flatMap { it.noteIds.asList() }
            return WaitEvent.Wrong(pitch, pending.toIntArray())
        }
        if (!satisfied.add(pitch)) return WaitEvent.Ignored
        val completed = satisfied.size == chord.notes.size
        if (completed) advance()
        return WaitEvent.Matched(expected.noteIds, completed)
    }

    fun onNoteOff(pitch: Int): WaitEvent {
        val expected = currentChord?.notes?.firstOrNull { it.pitch == pitch } ?: return WaitEvent.Ignored
        return if (satisfied.remove(pitch)) WaitEvent.Released(expected.noteIds) else WaitEvent.Ignored
    }

    fun reset() {
        index = 0
        satisfied.clear()
        wrongInCurrent = false
        wrongPresses = 0
        cleanChords = 0
    }

    fun report() = PracticeReport(timeline.chords.size, index, wrongPresses, cleanChords)

    private fun advance() {
        if (!wrongInCurrent) cleanChords++
        wrongInCurrent = false
        satisfied.clear()
        index++
    }
}
