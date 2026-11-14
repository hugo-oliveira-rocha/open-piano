package com.openpiano.notation.layout

import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.Measure
import com.openpiano.domain.model.NoteEvent
import com.openpiano.domain.model.PPQ
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.Spelling
import com.openpiano.domain.model.TempoMap
import com.openpiano.domain.model.TimeSignature
import kotlin.math.abs

internal object Step {
    const val C = 0
    const val D = 1
    const val E = 2
    const val F = 3
    const val G = 4
    const val A = 5
    const val B = 6
}

internal class NoteSpec(
    val spelling: Spelling,
    val start: Int,
    val duration: Int,
    val hand: Hand,
    val voice: Int,
    val tieStart: Boolean,
    val tieStop: Boolean,
)

internal fun note(
    step: Int,
    octave: Int,
    start: Int,
    duration: Int = PPQ,
    alter: Int = 0,
    hand: Hand = Hand.RIGHT,
    voice: Int = 1,
    tieStart: Boolean = false,
    tieStop: Boolean = false,
) = NoteSpec(Spelling(step, alter, octave), start, duration, hand, voice, tieStart, tieStop)

/** Builds [measureCount] equal measures; every note must lie inside them. */
internal fun scoreOf(
    notes: List<NoteSpec>,
    measureCount: Int = 1,
    time: TimeSignature = TimeSignature(4, 4),
    key: KeySignature = KeySignature(0),
): Score {
    val events = notes.sortedWith(compareBy({ it.start }, { it.spelling.midiPitch })).mapIndexed { id, spec ->
        NoteEvent(
            id, spec.spelling.midiPitch, spec.spelling, spec.start, spec.duration,
            spec.hand, spec.voice, spec.tieStart, spec.tieStop,
        )
    }
    val length = time.ticksPerMeasure
    val measures = List(measureCount) { index ->
        val start = index * length
        Measure(index, start, length, time, key, events.filter { it.startTick in start until start + length })
    }
    return Score("Test", measures, TempoMap(emptyList()))
}

internal fun Score.withMeasure(index: Int, transform: (Measure) -> Measure) =
    Score(title, measures.mapIndexed { i, measure -> if (i == index) transform(measure) else measure }, tempoMap)

internal fun engraveWrapped(score: Score, width: Float) = Engraver.engrave(score, ScoreLayout.WRAPPED, width)

internal fun engraveSingleLine(score: Score) = Engraver.engrave(score, ScoreLayout.SINGLE_LINE, 0f)

internal fun EngravedSystem.noteIndex(noteId: Int): Int = noteIds.indexOf(noteId).also { check(it >= 0) { "note $noteId not drawn" } }

internal fun EngravedSystem.headX(noteId: Int): Float = noteX[noteIndex(noteId)]

internal fun EngravedSystem.headY(noteId: Int): Float = noteY[noteIndex(noteId)]

/** Glyphs of [char] that belong to a note (accidentals, flags, rests, dots, noteheads). */
internal fun EngravedSystem.countNoteGlyphs(char: Char): Int = glyphs.chars.indices.count { glyphs.chars[it] == char && glyphs.hand[it] >= 0 }

/** Glyphs of [char] that belong to no hand (clefs, signatures, measure numbers). */
internal fun EngravedSystem.countHeaderGlyphs(char: Char): Int = glyphs.chars.indices.count { glyphs.chars[it] == char && glyphs.hand[it] < 0 }

internal fun EngravedSystem.countNoteGlyphsIn(chars: CharRange): Int =
    glyphs.chars.indices.count { glyphs.chars[it] in chars && glyphs.hand[it] >= 0 }

private fun EngravedSystem.lines(predicate: (Int) -> Boolean): List<Int> = (0 until lines.size).filter(predicate)

internal fun EngravedSystem.beamIndices(): List<Int> =
    lines { lines.y1[it] == lines.y2[it] && lines.thickness[it] == 0.5f }

internal fun EngravedSystem.stemIndices(): List<Int> =
    lines { lines.x1[it] == lines.x2[it] && lines.thickness[it] == 0.12f }

/** Y positions of the ledger lines of [hand]. */
internal fun EngravedSystem.ledgerYs(hand: Hand): List<Float> =
    lines { lines.y1[it] == lines.y2[it] && lines.thickness[it] == 0.16f && lines.hand[it] == hand.ordinal }.map { lines.y1[it] }

/** -1 for a stem rising from the note, +1 for one hanging down, null when the note has no stem. */
internal fun EngravedSystem.stemDirection(noteId: Int): Int? {
    val x = headX(noteId)
    val y = headY(noteId)
    val stem = stemIndices().firstOrNull { abs(lines.y1[it] - y) < 1e-3f && abs(lines.x1[it] - x) < 0.7f } ?: return null
    return if (lines.y2[stem] < lines.y1[stem]) -1 else 1
}

internal fun EngravedSystem.allCoordinatesFinite(): Boolean {
    val floats = listOf(
        glyphs.x, glyphs.y, glyphs.scale, lines.x1, lines.y1, lines.x2, lines.y2, lines.thickness,
        ties.x1, ties.x2, ties.y, ties.bulge, measureX, noteX, noteY,
    )
    return floats.all { array -> array.all { it.isFinite() } } &&
        listOf(width, height, trebleTop, bassTop).all { it.isFinite() } && width > 0f && height > 0f
}
