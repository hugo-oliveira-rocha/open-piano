package com.openpiano.notation.view

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.LoopRange
import com.openpiano.domain.model.Measure
import com.openpiano.domain.model.NoteEvent
import com.openpiano.domain.model.PPQ
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.Spelling
import com.openpiano.domain.model.TempoMap
import com.openpiano.domain.model.TimeSignature
import com.openpiano.notation.render.NoteColor
import com.openpiano.notation.render.NoteColorState

private class SampleNote(
    val step: Int,
    val alter: Int,
    val octave: Int,
    val start: Int,
    val duration: Int,
    val hand: Hand,
    val tieStart: Boolean = false,
    val tieStop: Boolean = false,
)

private const val C = 0
private const val D = 1
private const val E = 2
private const val F = 3
private const val G = 4
private const val A = 5
private const val B = 6
private const val EIGHTH = PPQ / 2
private const val MEASURE = PPQ * 4

/** Four measures of G major: chords, beams, an accidental, a tie and both hands. */
private val sampleScore: Score = run {
    val key = KeySignature(1)
    val time = TimeSignature(4, 4)
    val specs = listOf(
        SampleNote(G, 0, 4, 0, PPQ, Hand.RIGHT),
        SampleNote(B, 0, 4, 0, PPQ, Hand.RIGHT),
        SampleNote(D, 0, 5, 0, PPQ, Hand.RIGHT),
        SampleNote(B, 0, 4, PPQ, EIGHTH, Hand.RIGHT),
        SampleNote(C, 0, 5, PPQ + EIGHTH, EIGHTH, Hand.RIGHT),
        SampleNote(D, 0, 5, PPQ * 2, EIGHTH, Hand.RIGHT),
        SampleNote(E, 0, 5, PPQ * 2 + EIGHTH, EIGHTH, Hand.RIGHT),
        SampleNote(F, 0, 5, PPQ * 3, PPQ, Hand.RIGHT), // F natural against the key signature
        SampleNote(G, 0, 3, 0, PPQ * 2, Hand.LEFT),
        SampleNote(D, 0, 3, PPQ * 2, PPQ * 2, Hand.LEFT),
        SampleNote(G, 0, 5, MEASURE, PPQ * 2, Hand.RIGHT, tieStart = true),
        SampleNote(G, 0, 5, MEASURE + PPQ * 2, PPQ, Hand.RIGHT, tieStop = true),
        SampleNote(A, 0, 5, MEASURE + PPQ * 3, PPQ, Hand.RIGHT),
        SampleNote(G, 0, 2, MEASURE, MEASURE, Hand.LEFT),
        SampleNote(D, 0, 3, MEASURE, MEASURE, Hand.LEFT),
        SampleNote(B, 0, 4, MEASURE * 2, PPQ, Hand.RIGHT),
        SampleNote(D, 0, 5, MEASURE * 2 + PPQ, PPQ, Hand.RIGHT),
        SampleNote(G, 0, 5, MEASURE * 2 + PPQ * 2, PPQ * 2, Hand.RIGHT),
        SampleNote(C, 0, 3, MEASURE * 2, MEASURE, Hand.LEFT),
        SampleNote(G, 0, 4, MEASURE * 3, MEASURE, Hand.RIGHT),
        SampleNote(G, 0, 2, MEASURE * 3, MEASURE, Hand.LEFT),
    ).sortedWith(compareBy({ it.start }, { Spelling(it.step, it.alter, it.octave).midiPitch }))
    val events = specs.mapIndexed { id, note ->
        val spelling = Spelling(note.step, note.alter, note.octave)
        NoteEvent(id, spelling.midiPitch, spelling, note.start, note.duration, note.hand, 1, note.tieStart, note.tieStop)
    }
    val measures = List(4) { i ->
        val start = i * MEASURE
        Measure(i, start, MEASURE, time, key, events.filter { it.startTick in start until start + MEASURE })
    }
    Score("Sample", measures, TempoMap(emptyList()))
}

@Composable
private fun SamplePreview(mode: ScoreViewMode, loop: LoopRange? = null) {
    val noteColors = remember {
        NoteColorState(sampleScore.notes.size).apply {
            set(0, NoteColor.CORRECT)
            set(1, NoteColor.WRONG)
        }
    }
    ScoreView(
        score = sampleScore,
        mode = mode,
        noteColors = noteColors,
        cursorTick = { PPQ * 1.5 },
        followCursor = false,
        turnPagesAhead = true,
        activeHands = HandSelection.RIGHT,
        loop = loop,
        onLoopChange = {},
        onMeasureTap = {},
        modifier = Modifier.fillMaxSize(),
    )
}

@Preview(showBackground = true, widthDp = 360, heightDp = 360)
@Composable
private fun VerticalScoreViewPreview() = SamplePreview(ScoreViewMode.VERTICAL, loop = LoopRange.Measures(1..2))

@Preview(showBackground = true, widthDp = 640, heightDp = 240)
@Composable
private fun HorizontalScoreViewPreview() = SamplePreview(ScoreViewMode.HORIZONTAL)

@Preview(showBackground = true, widthDp = 360, heightDp = 360)
@Composable
private fun PagedScoreViewPreview() = SamplePreview(ScoreViewMode.PAGED)
