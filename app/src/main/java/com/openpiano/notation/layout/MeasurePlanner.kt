package com.openpiano.notation.layout

import com.openpiano.domain.model.Clef
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.Measure
import com.openpiano.domain.model.NoteEvent
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.max

/**
 * Decides everything about a measure that does not depend on where it ends up on the page: chords, stems, beam
 * groups, accidentals, rests and the width of its rhythmic columns.
 */
internal object MeasurePlanner {
    private const val STEM_LENGTH = 7 // half spaces, i.e. 3.5 spaces
    private const val BEAM_PITCH_HALF_SPACES = Metrics.BEAM_PITCH * 2
    private const val VOICE_REST_SHIFT = 4

    /** Between a small clef and the note or barline that follows it. */
    private const val CLEF_CHANGE_GAP = 0.4f

    /** Accidentals less than a sixth apart cannot share a column. */
    private const val ACCIDENTAL_CLEARANCE = 6
    private val REST_TICKS = intArrayOf(960, 480, 240, 120, 60)

    private const val BASE_SPACING = 3.4f // space of a quarter note
    private const val MIN_SPACING = 1.8f
    private const val QUARTER_TICKS = 480.0
    private const val NOTE_MARGIN = 0.3f
    private const val END_PAD = 0.8f
    private const val MIN_MEASURE_CONTENT = 6f

    private class StaffPlan(
        val chords: List<ChordPlan>,
        val beamGroups: List<List<ChordPlan>>,
        val rests: List<RestPlan>,
    )

    /** [nextTick] is where the following measure starts, or null for the last one. */
    fun plan(measure: Measure, marks: StaffMarkIndex, nextTick: Int?): MeasurePlan {
        val notesByHand = measure.notes.groupBy { it.hand }
        val staves = notesByHand.map { (hand, notes) -> planStaff(hand, notes, measure, marks) }
        val chords = staves.flatMap { it.chords }
        val rests = staves.flatMap { it.rests }
        val columnTicks = (chords.map { it.tick } + rests.map { it.tick })
            .distinct()
            .sorted()
            .ifEmpty { listOf(measure.startTick) }
            .toIntArray()
        val clefChanges = clefChanges(measure, columnTicks, marks, nextTick)
        val distances = columnDistances(measure, columnTicks, chords, rests, clefChanges)
        return MeasurePlan(
            measure = measure,
            chords = chords,
            beamGroups = staves.flatMap { it.beamGroups },
            rests = rests,
            measureRestHands = Hand.entries.filter { it !in notesByHand },
            columnTicks = columnTicks,
            columnDistances = distances.spacing,
            leadIn = distances.leadIn,
            clefMarks = distances.clefMarks,
            trailingRoom = distances.clefMarks.filter { it.column == columnTicks.size }.maxOfOrNull { it.offset } ?: 0f,
        )
    }

    private class ClefChangeAt(val hand: Hand, val clef: Clef, val column: Int)

    /**
     * The clef changes to announce: before the first column that reads another clef than the one before it, and
     * before the closing barline when the next measure starts in yet another one. Of several changes between two
     * columns only the outcome shows.
     */
    private fun clefChanges(measure: Measure, ticks: IntArray, marks: StaffMarkIndex, nextTick: Int?): List<ClefChangeAt> =
        buildList {
            for (hand in Hand.entries) {
                var inForce = marks.clefAt(hand, measure.startTick)
                for (column in 0..ticks.size) {
                    val tick = if (column < ticks.size) ticks[column] else nextTick ?: break
                    val clef = marks.clefAt(hand, tick)
                    if (clef != inForce) add(ClefChangeAt(hand, clef, column))
                    inForce = clef
                }
            }
        }

    private fun planStaff(hand: Hand, notes: List<NoteEvent>, measure: Measure, marks: StaffMarkIndex): StaffPlan {
        val end = measure.startTick + measure.lengthTicks
        val voices = notes.groupBy { it.voice }.toSortedMap().values.toList()
        val chords = ArrayList<ChordPlan>()
        val groups = ArrayList<List<ChordPlan>>()
        val rests = ArrayList<RestPlan>()
        voices.forEachIndexed { rank, voiceNotes ->
            val voiceChords = voiceNotes.groupBy { it.startTick }.toSortedMap()
                .map { (tick, group) -> chordOf(hand, tick, group, end, marks) }
            val voiceGroups = beamGroups(voiceChords, measure)
            assignStems(voiceChords, voiceGroups, rank.takeIf { voices.size > 1 })
            val shift = when {
                voices.size == 1 -> 0
                rank == 0 -> VOICE_REST_SHIFT
                else -> -VOICE_REST_SHIFT
            }
            rests += restsFor(hand, voiceChords, measure, shift)
            chords += voiceChords
            groups += voiceGroups
        }
        assignHeads(chords, measure.key, marks)
        return StaffPlan(chords, groups, rests)
    }

    private fun chordOf(hand: Hand, tick: Int, group: List<NoteEvent>, measureEnd: Int, marks: StaffMarkIndex): ChordPlan {
        fun positionOf(note: NoteEvent) = marks.position(hand, note.spelling, tick)
        val sorted = group.sortedWith(compareBy({ positionOf(it) }, { it.pitch }))
        val length = minOf(group.maxOf { it.durationTicks }, measureEnd - tick).coerceAtLeast(1)
        return ChordPlan(
            hand = hand,
            voice = group.first().voice,
            tick = tick,
            soundingEnd = tick + length,
            notes = sorted,
            positions = IntArray(sorted.size) { positionOf(sorted[it]) },
            duration = Duration.fromTicks(length),
        )
    }

    /** Beats group in compound meters (6/8, 9/8, 12/8, 3/8, ...) into dotted-quarter groups. */
    private fun beamGroups(chords: List<ChordPlan>, measure: Measure): List<List<ChordPlan>> {
        val beat = measure.time.ticksPerBeat
        val compound = measure.time.beatType >= 8 && measure.time.beats % 3 == 0
        val groupTicks = if (compound) beat * 3 else beat
        fun groupOf(chord: ChordPlan) = (chord.tick - measure.startTick) / groupTicks

        val groups = ArrayList<MutableList<ChordPlan>>()
        var current: MutableList<ChordPlan>? = null
        for (chord in chords) {
            val open = current
            when {
                chord.duration.beamCount == 0 -> current = null
                open != null && chord.tick <= open.last().soundingEnd && groupOf(chord) == groupOf(open.last()) ->
                    open += chord
                else -> current = mutableListOf(chord).also { groups += it }
            }
        }
        return groups.filter { it.size > 1 }
    }

    /**
     * Voices of a staff with several voices stem up for the lowest-numbered one and down for the others
     * ([voiceRank] is null for a single voice, which follows the chords' average position instead).
     */
    private fun assignStems(chords: List<ChordPlan>, groups: List<List<ChordPlan>>, voiceRank: Int?) {
        groups.flatten().forEach { it.beamed = true }
        val units = groups + chords.filterNot { it.beamed }.map { listOf(it) }
        for (unit in units) {
            val up = if (voiceRank != null) voiceRank == 0 else unit.flatMap { it.positions.asList() }.average() < Staff.MIDDLE_POSITION
            val extra = (unit.maxOf { it.duration.beamCount } - 1).coerceAtLeast(0) * BEAM_PITCH_HALF_SPACES
            val stemEnd = if (up) {
                maxOf(unit.maxOf { it.positions.last() } + STEM_LENGTH, Staff.MIDDLE_POSITION) + extra
            } else {
                minOf(unit.minOf { it.positions.first() } - STEM_LENGTH, Staff.MIDDLE_POSITION) - extra
            }
            unit.forEach {
                it.stemUp = up
                it.stemEnd = stemEnd
            }
        }
    }

    /**
     * Fills the gaps of one voice with rests. For scores that keep everything in one voice per hand this only
     * fills the time during which nothing of the staff sounds.
     */
    private fun restsFor(hand: Hand, chords: List<ChordPlan>, measure: Measure, shift: Int): List<RestPlan> {
        val rests = ArrayList<RestPlan>()
        var cursor = measure.startTick
        for (chord in chords) {
            if (chord.tick > cursor) rests += gapRests(hand, cursor, chord.tick, measure.startTick, shift)
            cursor = max(cursor, chord.soundingEnd)
        }
        rests += gapRests(hand, cursor, measure.startTick + measure.lengthTicks, measure.startTick, shift)
        return rests
    }

    /** Splits a gap into rests that start on a multiple of their own length, counted from the barline. */
    private fun gapRests(hand: Hand, from: Int, to: Int, measureStart: Int, shift: Int): List<RestPlan> {
        val rests = ArrayList<RestPlan>()
        var tick = from
        while (to - tick > 0) {
            val index = REST_TICKS.indexOfFirst { it <= to - tick && (tick - measureStart) % it == 0 }
            if (index < 0) break
            rests += RestPlan(hand, tick, value = index + 1, shift = shift)
            tick += REST_TICKS[index]
        }
        return rests
    }

    /** Walks the staff in time order so that accidentals follow the measure's running alteration state. */
    private fun assignHeads(chords: List<ChordPlan>, key: KeySignature, marks: StaffMarkIndex) {
        val alterations = HashMap<Int, Int>()
        for (chord in chords.sortedWith(compareBy({ it.tick }, { it.voice }))) {
            val octaves = marks.octavesAt(chord.hand, chord.tick)
            val accidentals = chord.notes.map { accidentalFor(it, octaves, alterations, key) }
            val slots = accidentalSlots(chord.positions, accidentals)
            val offsets = headOffsets(chord.positions, chord.stemUp)
            chord.heads = chord.notes.indices.map {
                HeadPlan(chord.notes[it], chord.positions[it], offsets[it], accidentals[it], slots[it])
            }
        }
    }

    /** A tied continuation shows no accidental, because the tie carries the pitch, and leaves the state alone. */
    private fun accidentalFor(note: NoteEvent, octaves: Int, alterations: MutableMap<Int, Int>, key: KeySignature): Int? {
        if (note.tieStop) return null
        val spelling = note.spelling
        // The written octave: under an 8va the same pitch sits elsewhere and needs its accidental again.
        val pitchId = (spelling.octave - octaves) * 7 + spelling.step
        val current = alterations[pitchId] ?: KeyAccidentals.alterOf(spelling.step, key)
        if (spelling.alter == current) return null
        alterations[pitchId] = spelling.alter
        return spelling.alter
    }

    /** Places accidentals from the top note down, moving left until they clear the ones already placed. */
    private fun accidentalSlots(positions: IntArray, accidentals: List<Int?>): IntArray {
        val slots = IntArray(positions.size)
        val lowestPlaced = ArrayList<Int>()
        for (i in positions.indices.reversed()) {
            if (accidentals[i] == null) continue
            var slot = lowestPlaced.indexOfFirst { it - positions[i] >= ACCIDENTAL_CLEARANCE }
            if (slot < 0) {
                slot = lowestPlaced.size
                lowestPlaced += positions[i]
            } else {
                lowestPlaced[slot] = positions[i]
            }
            slots[i] = slot
        }
        return slots
    }

    /** Notes a second apart move to the other side of the stem, starting from the stem's end of the chord. */
    private fun headOffsets(positions: IntArray, stemUp: Boolean): IntArray {
        val offsets = IntArray(positions.size)
        val order: Iterable<Int> = if (stemUp) positions.indices else positions.indices.reversed()
        var previous = -1
        for (i in order) {
            if (previous >= 0 && abs(positions[i] - positions[previous]) <= 1 && offsets[previous] == 0) {
                offsets[i] = if (stemUp) 1 else -1
            }
            previous = i
        }
        return offsets
    }

    private class Spacing(val spacing: FloatArray, val leadIn: Float, val clefMarks: List<ClefMark>)

    private fun columnDistances(
        measure: Measure,
        ticks: IntArray,
        chords: List<ChordPlan>,
        rests: List<RestPlan>,
        clefChanges: List<ClefChangeAt>,
    ): Spacing {
        val left = FloatArray(ticks.size)
        val right = FloatArray(ticks.size)
        for (chord in chords) {
            val column = ticks.binarySearch(chord.tick)
            left[column] = max(left[column], leftExtent(chord))
            right[column] = max(right[column], rightExtent(chord))
        }
        for (rest in rests) {
            val column = ticks.binarySearch(rest.tick)
            left[column] = max(left[column], Metrics.REST_WIDTH / 2)
            right[column] = max(right[column], Metrics.REST_WIDTH / 2)
        }
        // A clef goes left of what its own staff has in the column, which then has to make room for it.
        val clefMarks = clefChanges.map { change ->
            val column = change.column
            // How far left of the column's centre the staff's own notation reaches; nothing at the barline.
            var taken = 0f
            if (column < ticks.size) {
                for (chord in chords) {
                    if (chord.hand == change.hand && chord.tick == ticks[column]) taken = max(taken, leftExtent(chord))
                }
                if (rests.any { it.hand == change.hand && it.tick == ticks[column] }) taken = max(taken, Metrics.REST_WIDTH / 2)
            }
            ClefMark(change.hand, change.clef, column, taken + CLEF_CHANGE_GAP + Smufl.clefChangeWidth(change.clef))
        }
        for (mark in clefMarks) {
            if (mark.column < ticks.size) left[mark.column] = max(left[mark.column], mark.offset)
        }
        val end = measure.startTick + measure.lengthTicks
        val leadIn = MeasurePlan.PAD_START + left[0]
        val spacing = FloatArray(ticks.size) { i ->
            val last = i == ticks.lastIndex
            val gap = ((if (last) end else ticks[i + 1]) - ticks[i]).coerceAtLeast(1)
            val clearance = right[i] + (if (last) END_PAD else left[i + 1]) + NOTE_MARGIN
            max(max(MIN_SPACING, BASE_SPACING + log2(gap / QUARTER_TICKS).toFloat()), clearance)
        }
        spacing[spacing.lastIndex] += (MIN_MEASURE_CONTENT - leadIn - spacing.sum()).coerceAtLeast(0f)
        return Spacing(spacing, leadIn, clefMarks)
    }

    /** Distance from the column centre to the left end of the chord including its accidentals. */
    private fun leftExtent(chord: ChordPlan): Float {
        val width = Metrics.headWidth(chord.duration.value)
        val displaced = if (chord.heads.any { it.offset < 0 }) width else 0f
        val accidentalSlots = chord.heads.filter { it.accidental != null }.maxOfOrNull { it.accidentalSlot + 1 } ?: 0
        val accidentals = if (accidentalSlots > 0) Metrics.ACCIDENTAL_GAP + accidentalSlots * Metrics.ACCIDENTAL_SLOT else 0f
        return width / 2 + displaced + accidentals
    }

    /** Distance from the column centre to the right end of the chord including dots and a flag. */
    private fun rightExtent(chord: ChordPlan): Float {
        val width = Metrics.headWidth(chord.duration.value)
        val displaced = if (chord.heads.any { it.offset > 0 }) width else 0f
        val dots = if (chord.duration.dots > 0) Metrics.DOT_GAP + chord.duration.dots * Metrics.DOT_STEP else 0f
        val flag = if (chord.duration.beamCount > 0 && !chord.beamed && chord.stemUp) Metrics.FLAG_WIDTH else 0f
        return width / 2 + displaced + dots + flag
    }
}
