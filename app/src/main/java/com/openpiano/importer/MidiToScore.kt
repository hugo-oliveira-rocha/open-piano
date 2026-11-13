package com.openpiano.importer

import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.Measure
import com.openpiano.domain.model.NoteEvent
import com.openpiano.domain.model.PPQ
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.Spelling
import com.openpiano.domain.model.TempoChange
import com.openpiano.domain.model.TempoMap
import com.openpiano.domain.model.TimeSignature

/** Converts a parsed MIDI file into a [Score], quantised to a 16th-note grid. */
object MidiToScore {
    private const val GRID = PPQ / 4
    private const val PERCUSSION_CHANNEL = 9
    private const val MIDDLE_C = 60
    private const val MICROS_PER_MINUTE = 60_000_000.0

    private class Span(val pitch: Int, val start: Int, val end: Int)

    fun convert(file: MidiFile, fallbackTitle: String): Score {
        val events = file.tracks.flatten()
        val perTrack = file.tracks.map { track -> pairNotes(track).map { file.quantise(it) } }.filter { it.isNotEmpty() }
        val handed = assignHands(perTrack).distinctBy { (_, span) -> span.pitch to span.start }

        val measures = buildMeasures(file, lastEnd = handed.maxOfOrNull { (_, span) -> span.end } ?: 0)
        val notes = handed
            .flatMap { (hand, span) -> splitAtBarlines(measures, hand, span) }
            .sortedWith(compareBy({ it.startTick }, { it.pitch }))
            .mapIndexed { id, note -> note.copy(id = id) }

        val tempoChanges = events.filterIsInstance<MidiEvent.Tempo>()
            .filter { it.microsPerQuarter > 0 }
            .map { TempoChange(file.rescale(it.tick), MICROS_PER_MINUTE / it.microsPerQuarter) }
        val title = events.filterIsInstance<MidiEvent.TrackName>()
            .map { it.name.trim() }
            .firstOrNull { it.isNotEmpty() } ?: fallbackTitle
        return Score(title, measures.withNotes(notes), TempoMap(tempoChanges))
    }

    /** Pairs each Note-On with the oldest open Note-On of the same channel and pitch; percussion is dropped. */
    private fun pairNotes(track: List<MidiEvent>): List<Span> {
        val open = HashMap<Pair<Int, Int>, ArrayDeque<Int>>()
        val spans = mutableListOf<Span>()
        for (event in track) {
            when (event) {
                is MidiEvent.NoteOn -> if (event.channel != PERCUSSION_CHANNEL) {
                    open.getOrPut(event.channel to event.pitch) { ArrayDeque() }.addLast(event.tick)
                }
                is MidiEvent.NoteOff -> if (event.channel != PERCUSSION_CHANNEL) {
                    open[event.channel to event.pitch]?.removeFirstOrNull()?.let { spans += Span(event.pitch, it, event.tick) }
                }
                is MidiEvent.Tempo, is MidiEvent.TimeSig, is MidiEvent.KeySig, is MidiEvent.TrackName -> Unit
            }
        }
        val trackEnd = track.lastOrNull()?.tick ?: 0
        for ((channelAndPitch, starts) in open) {
            starts.forEach { spans += Span(channelAndPitch.second, it, trackEnd) }
        }
        return spans
    }

    private fun MidiFile.rescale(tick: Int): Int = ((tick.toLong() * PPQ + ticksPerQuarter / 2) / ticksPerQuarter).toInt()

    private fun snapToGrid(tick: Int): Int = (tick + GRID / 2) / GRID * GRID

    private fun MidiFile.quantise(span: Span): Span {
        val start = snapToGrid(rescale(span.start))
        return Span(span.pitch, start, maxOf(snapToGrid(rescale(span.end)), start + GRID))
    }

    private fun assignHands(perTrack: List<List<Span>>): List<Pair<Hand, Span>> =
        if (perTrack.size == 2) {
            val (upper, lower) = perTrack.sortedByDescending { track -> track.map { it.pitch }.average() }
            upper.map { Hand.RIGHT to it } + lower.map { Hand.LEFT to it }
        } else {
            perTrack.flatten().map { (if (it.pitch >= MIDDLE_C) Hand.RIGHT else Hand.LEFT) to it }
        }

    /** Builds enough measures to contain [lastEnd]; signature changes apply from the first barline at or after them. */
    private fun buildMeasures(file: MidiFile, lastEnd: Int): List<Measure> {
        val events = file.tracks.flatten()
        val timeChanges = events.filterIsInstance<MidiEvent.TimeSig>().sortedBy { it.tick }
        val keyChanges = events.filterIsInstance<MidiEvent.KeySig>().sortedBy { it.tick }
        return buildList {
            var start = 0
            while (isEmpty() || start < lastEnd) {
                val time = timeChanges.lastOrNull { file.rescale(it.tick) <= start }
                    ?.let { TimeSignature(it.numerator, it.denominator) } ?: TimeSignature(4, 4)
                val key = KeySignature(keyChanges.lastOrNull { file.rescale(it.tick) <= start }?.fifths ?: 0)
                add(Measure(size, start, time.ticksPerMeasure, time, key, emptyList()))
                start += time.ticksPerMeasure
            }
        }
    }

    /** A note crossing a barline becomes tied notes so that none extends past its measure. */
    private fun splitAtBarlines(measures: List<Measure>, hand: Hand, span: Span): List<NoteEvent> = buildList {
        var start = span.start
        var index = measures.indexAt(start)
        do {
            val measure = measures[index++]
            val end = minOf(span.end, measure.startTick + measure.lengthTicks)
            add(
                NoteEvent(
                    id = 0, // Assigned once all notes are sorted.
                    pitch = span.pitch,
                    spelling = Spelling.fromMidi(span.pitch, measure.key),
                    startTick = start,
                    durationTicks = end - start,
                    hand = hand,
                    voice = 1,
                    tieStart = end < span.end,
                    tieStop = start > span.start,
                ),
            )
            start = end
        } while (start < span.end)
    }
}
