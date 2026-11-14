package com.openpiano.domain.eval

import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.NoteEvent
import com.openpiano.domain.model.Score

/** One key press the player is expected to make; [noteIds] are all score notes coloured by it (tied chain, merged voices). */
class ExpectedNote(val pitch: Int, val noteIds: IntArray)

class ExpectedChord(val tick: Int, val notes: List<ExpectedNote>)

/** The key presses a performance of a score range requires, grouped by onset. */
class ChordTimeline(val chords: List<ExpectedChord>) {
    val noteCount: Int = chords.sumOf { it.notes.size }

    companion object {
        private data class TieKey(val pitch: Int, val hand: Hand, val tick: Int)

        /** Expected presses for notes of [hands] starting in `[startTick, endTick)`; tied continuations are never struck. */
        fun build(score: Score, hands: HandSelection, startTick: Int, endTick: Int): ChordTimeline {
            val continuations = score.notes.filter { it.tieStop }.associateBy { TieKey(it.pitch, it.hand, it.startTick) }

            fun chainIds(note: NoteEvent): List<Int> = buildList {
                var current = note
                add(current.id)
                while (current.tieStart) {
                    current = continuations[TieKey(current.pitch, current.hand, current.startTick + current.durationTicks)] ?: break
                    add(current.id)
                }
            }

            val chords = score.notes
                .filter { !it.tieStop && hands.includes(it.hand) && it.startTick in startTick until endTick }
                .groupBy { it.startTick }
                .toSortedMap()
                .map { (tick, onset) ->
                    val notes = onset.groupBy { it.pitch }.toSortedMap().map { (pitch, struck) ->
                        ExpectedNote(pitch, struck.flatMap(::chainIds).toIntArray())
                    }
                    ExpectedChord(tick, notes)
                }
            return ChordTimeline(chords)
        }
    }
}
