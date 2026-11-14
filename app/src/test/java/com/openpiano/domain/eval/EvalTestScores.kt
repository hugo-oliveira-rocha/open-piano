package com.openpiano.domain.eval

import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.Measure
import com.openpiano.domain.model.NoteEvent
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.Spelling
import com.openpiano.domain.model.TempoChange
import com.openpiano.domain.model.TempoMap
import com.openpiano.domain.model.TimeSignature

internal class NoteSpec(
    val pitch: Int,
    val start: Int,
    val duration: Int = 480,
    val hand: Hand = Hand.RIGHT,
    val voice: Int = 1,
    val tieStart: Boolean = false,
    val tieStop: Boolean = false,
)

internal val TEMPO_120 = TempoMap(listOf(TempoChange(0, 120.0)))

/** Ids are assigned in (startTick, pitch) order, as in a real [Score]; equal keys keep their argument order. */
internal fun scoreOf(vararg specs: NoteSpec, tempoMap: TempoMap = TEMPO_120): Score {
    val key = KeySignature(0)
    val notes = specs.sortedWith(compareBy({ it.start }, { it.pitch })).mapIndexed { id, spec ->
        NoteEvent(
            id, spec.pitch, Spelling.fromMidi(spec.pitch, key), spec.start, spec.duration,
            spec.hand, spec.voice, spec.tieStart, spec.tieStop,
        )
    }
    val length = notes.maxOf { it.startTick + it.durationTicks }
    return Score("Test", listOf(Measure(0, 0, length, TimeSignature(4, 4), key, notes)), tempoMap)
}
