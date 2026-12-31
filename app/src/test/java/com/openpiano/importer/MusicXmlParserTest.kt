package com.openpiano.importer

import com.openpiano.domain.model.Clef
import com.openpiano.domain.model.ClefChange
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.NoteEvent
import com.openpiano.domain.model.OctaveShift
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.Spelling
import com.openpiano.domain.model.StaffMarks
import com.openpiano.domain.model.TimeSignature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.InputStream

class MusicXmlParserTest {
    private data class N(
        val pitch: Int,
        val start: Int,
        val duration: Int,
        val hand: Hand,
        val tieStart: Boolean = false,
        val tieStop: Boolean = false,
    )

    private fun NoteEvent.summary() = N(pitch, startTick, durationTicks, hand, tieStart, tieStop)

    private fun partwise(body: String, doctype: String = ""): InputStream =
        """<?xml version="1.0" encoding="UTF-8"?>$doctype<score-partwise version="4.0">$body</score-partwise>"""
            .byteInputStream()

    private fun part(id: String, vararg measures: String) = """<part id="$id">${measures.joinToString("")}</part>"""

    private fun measure(number: Int, content: String, attributes: String = "") =
        """<measure number="$number"$attributes>$content</measure>"""

    private fun attributes(divisions: Int? = null, fifths: Int? = null, time: String? = null, staves: Int? = null) =
        buildString {
            append("<attributes>")
            if (divisions != null) append("<divisions>$divisions</divisions>")
            if (fifths != null) append("<key><fifths>$fifths</fifths></key>")
            if (time != null) {
                val (beats, beatType) = time.split("/")
                append("<time><beats>$beats</beats><beat-type>$beatType</beat-type></time>")
            }
            if (staves != null) append("<staves>$staves</staves>")
            append("</attributes>")
        }

    private fun note(
        step: String,
        octave: Int,
        duration: Int,
        alter: Int = 0,
        chord: Boolean = false,
        tie: String? = null,
        voice: Int = 1,
        staff: Int = 1,
    ) = buildString {
        append("<note>")
        if (chord) append("<chord/>")
        append("<pitch><step>$step</step>")
        if (alter != 0) append("<alter>$alter</alter>")
        append("<octave>$octave</octave></pitch><duration>$duration</duration>")
        if (tie != null) append("""<tie type="$tie"/>""")
        append("<voice>$voice</voice><staff>$staff</staff></note>")
    }

    private fun rest(duration: Int) = "<note><rest/><duration>$duration</duration></note>"

    private fun backup(duration: Int) = "<backup><duration>$duration</duration></backup>"

    private fun clef(sign: String, number: Int? = null): String {
        val numbered = if (number != null) """ number="$number"""" else ""
        return "<clef$numbered><sign>$sign</sign></clef>"
    }

    private fun clefs(vararg clefs: String) = "<attributes>${clefs.joinToString("")}</attributes>"

    private fun shift(type: String, number: Int? = null, size: Int? = null, staff: Int? = null, offset: Int? = null) =
        buildString {
            append("""<direction><direction-type><octave-shift type="$type"""")
            if (number != null) append(""" number="$number"""")
            if (size != null) append(""" size="$size"""")
            append("/></direction-type>")
            if (offset != null) append("<offset>$offset</offset>")
            if (staff != null) append("<staff>$staff</staff>")
            append("</direction>")
        }

    /** A 4/4 measure of two staves with a quarter note per division. */
    private fun opening(content: String) = measure(1, attributes(divisions = 1, time = "4/4", staves = 2) + content)

    private fun quarters(count: Int, staff: Int = 1) = note("C", 5, 1, staff = staff).repeat(count)

    private fun parse(input: InputStream, title: String = "Fallback") = MusicXmlParser.parse(input, title)

    private fun singlePart(vararg measures: String) = parse(partwise(part("P1", *measures)))

    // Two-staff piano piece: pickup, chord, backup, tie over a barline, key change, 3/4, divisions change and tempos.
    private val piano: Score by lazy {
        parse(
            partwise(
                body = """
                    <work><work-title>Etude</work-title></work>
                    <part-list><score-part id="P1"><part-name>Piano</part-name></score-part></part-list>
                """ + part(
                    "P1",
                    measure(
                        0,
                        attributes(divisions = 2, fifths = 0, time = "4/4", staves = 2) +
                            """<direction><sound tempo="90"/></direction>""" +
                            note("G", 4, 2),
                        """ implicit="yes"""",
                    ),
                    measure(
                        1,
                        note("C", 5, 4) + note("E", 5, 4, chord = true) + note("G", 5, 4, tie = "start") +
                            backup(8) + note("C", 3, 8, voice = 2, staff = 2),
                    ),
                    measure(
                        2,
                        attributes(fifths = 1, time = "3/4") + """<sound tempo="60"/>""" +
                            note("G", 5, 6, tie = "stop") + backup(6) +
                            note("B", 2, 2, voice = 2, staff = 2) + note("D", 3, 2, voice = 2, staff = 2) +
                            note("G", 3, 2, voice = 2, staff = 2),
                    ),
                    measure(
                        3,
                        attributes(divisions = 3) +
                            note("A", 4, 1) + note("B", 4, 1) + note("C", 5, 1) + rest(6) + backup(9) +
                            note("A", 2, 9, voice = 2, staff = 2),
                    ),
                ),
                doctype = """<!DOCTYPE score-partwise PUBLIC "-//Recordare//DTD MusicXML 4.0 Partwise//EN" "http://127.0.0.1:1/partwise.dtd">""",
            ),
        )
    }

    @Test
    fun pianoPart_hasExactNotes() {
        val expected = listOf(
            N(67, 0, 480, Hand.RIGHT),
            N(48, 480, 1920, Hand.LEFT),
            N(72, 480, 960, Hand.RIGHT),
            N(76, 480, 960, Hand.RIGHT),
            N(79, 1440, 960, Hand.RIGHT, tieStart = true),
            N(47, 2400, 480, Hand.LEFT),
            N(79, 2400, 1440, Hand.RIGHT, tieStop = true),
            N(50, 2880, 480, Hand.LEFT),
            N(55, 3360, 480, Hand.LEFT),
            N(45, 3840, 1440, Hand.LEFT),
            N(69, 3840, 160, Hand.RIGHT),
            N(71, 4000, 160, Hand.RIGHT),
            N(72, 4160, 160, Hand.RIGHT),
        )

        assertEquals(expected, piano.notes.map { it.summary() })
    }

    @Test
    fun pianoPart_idsAreDenseAndSorted() {
        assertEquals(piano.notes.indices.toList(), piano.notes.map { it.id })
        assertEquals(
            piano.notes.sortedWith(compareBy({ it.startTick }, { it.pitch })),
            piano.notes,
        )
    }

    @Test
    fun pianoPart_voicesAreKept() {
        assertEquals(listOf(1, 2, 1, 1, 1, 2, 1, 2, 2, 2, 1, 1, 1), piano.notes.map { it.voice })
    }

    @Test
    fun pianoPart_measuresCarryTimingKeyAndTime() {
        val four = TimeSignature(4, 4)
        val three = TimeSignature(3, 4)

        assertEquals(
            listOf(
                listOf(0, 480, four, KeySignature(0), 1),
                listOf(480, 1920, four, KeySignature(0), 4),
                listOf(2400, 1440, three, KeySignature(1), 4),
                listOf(3840, 1440, three, KeySignature(1), 4),
            ),
            piano.measures.map { listOf(it.startTick, it.lengthTicks, it.time, it.key, it.notes.size) },
        )
        assertEquals(listOf(0, 1, 2, 3), piano.measures.map { it.index })
    }

    @Test
    fun pianoPart_tempoComesFromSoundElements() {
        assertEquals(90.0, piano.tempoMap.bpmAt(0), 0.0)
        assertEquals(90.0, piano.tempoMap.bpmAt(2399), 0.0)
        assertEquals(60.0, piano.tempoMap.bpmAt(2400), 0.0)
    }

    @Test
    fun pianoPart_titleComesFromWork() {
        assertEquals("Etude", piano.title)
    }

    @Test
    fun remoteDoctype_isNeverFetched() {
        // Port 1 refuses connections: an attempted DTD fetch would surface as an IOException.
        val doctype = """<!DOCTYPE score-partwise PUBLIC "-//Recordare//DTD MusicXML 4.0 Partwise//EN" "http://127.0.0.1:1/partwise.dtd">"""
        val body = part("P1", measure(1, attributes(divisions = 1, time = "4/4") + note("C", 4, 4)))

        assertEquals(1, parse(partwise(body, doctype)).notes.size)
    }

    @Test
    fun utf16EncodedScore_isParsed() {
        val xml = """<?xml version="1.0" encoding="UTF-16"?><score-partwise>""" +
            part("P1", measure(1, attributes(divisions = 1, time = "4/4") + note("C", 4, 4))) + "</score-partwise>"

        assertEquals(listOf(60), parse(xml.toByteArray(Charsets.UTF_16).inputStream()).notes.map { it.pitch })
    }

    @Test
    fun keySignatureOutsideSevenAccidentals_keepsPreviousKey() {
        val score = singlePart(
            measure(1, attributes(divisions = 1, fifths = 2, time = "4/4") + note("C", 4, 4)),
            measure(2, attributes(fifths = 9) + note("C", 4, 4)),
        )

        assertEquals(listOf(2, 2), score.measures.map { it.key.fifths })
    }

    @Test
    fun unevenDivisions_doNotDrift() {
        val notes = (0 until 7).joinToString("") { note("C", 4, 4) }
        val score = singlePart(measure(1, attributes(divisions = 7, time = "4/4") + notes))

        assertEquals(listOf(0, 274, 549, 823, 1097, 1371, 1646), score.notes.map { it.startTick })
        assertEquals(1920, score.notes.sumOf { it.durationTicks })
        assertEquals(1920, score.measures.single().lengthTicks)
    }

    @Test
    fun noTempo_leavesTempoMapAtDefault() {
        val score = singlePart(measure(1, attributes(divisions = 1) + note("C", 4, 4)))

        assertEquals(120.0, score.tempoMap.initialBpm, 0.0)
    }

    @Test
    fun twoSingleStaffParts_areRightAndLeft_andOthersIgnored() {
        val score = parse(
            partwise(
                part("P1", measure(1, attributes(divisions = 1, time = "4/4") + note("C", 5, 4))) +
                    part("P2", measure(1, attributes(divisions = 1, time = "4/4") + note("C", 3, 4))) +
                    part("P3", measure(1, attributes(divisions = 1, time = "4/4") + note("E", 4, 4))),
            ),
        )

        assertEquals(listOf(N(48, 0, 1920, Hand.LEFT), N(72, 0, 1920, Hand.RIGHT)), score.notes.map { it.summary() })
    }

    @Test
    fun partWithStaffTwoNotes_usesOnlyThatPart() {
        val score = parse(
            partwise(
                part(
                    "P1",
                    measure(
                        1,
                        attributes(divisions = 1, time = "4/4") + note("C", 5, 2) + note("D", 5, 2) + backup(4) +
                            note("C", 3, 4, staff = 2),
                    ),
                ) + part("P2", measure(1, attributes(divisions = 1, time = "4/4") + note("E", 4, 4))),
            ),
        )

        assertEquals(
            listOf(N(48, 0, 1920, Hand.LEFT), N(72, 0, 960, Hand.RIGHT), N(74, 960, 960, Hand.RIGHT)),
            score.notes.map { it.summary() },
        )
    }

    @Test
    fun graceUnpitchedAndRests_areSkipped_withoutAdvancingGraceTime() {
        val unpitched = "<note><unpitched><display-step>E</display-step><display-octave>4</display-octave></unpitched><duration>1</duration></note>"
        val grace = "<note><grace/><pitch><step>D</step><octave>4</octave></pitch></note>"
        val score = singlePart(
            measure(1, attributes(divisions = 1, time = "4/4") + grace + rest(1) + unpitched + note("C", 4, 2)),
        )

        assertEquals(listOf(N(60, 960, 960, Hand.RIGHT)), score.notes.map { it.summary() })
    }

    @Test
    fun forward_advancesPosition() {
        val score = singlePart(
            measure(1, attributes(divisions = 1, time = "4/4") + "<forward><duration>2</duration></forward>" + note("C", 4, 2)),
        )

        assertEquals(960, score.notes.single().startTick)
    }

    @Test
    fun alterAndMissingVoiceAndStaff_areRead() {
        val sharp = "<note><pitch><step>F</step><alter>1</alter><octave>4</octave></pitch><duration>2</duration></note>"
        val flat = "<note><pitch><step>B</step><alter>-1</alter><octave>3</octave></pitch><duration>2</duration></note>"
        val score = singlePart(measure(1, attributes(divisions = 1, time = "4/4") + sharp + flat))

        assertEquals(listOf(66, 58), score.notes.map { it.pitch })
        assertEquals(listOf(1, -1), score.notes.map { it.spelling.alter })
        assertEquals(listOf(1, 1), score.notes.map { it.voice })
        assertEquals(listOf(Hand.RIGHT, Hand.RIGHT), score.notes.map { it.hand })
    }

    @Test
    fun implicitMeasureAfterTheFirst_usesContentLength() {
        val score = singlePart(
            measure(1, attributes(divisions = 1, time = "4/4") + note("C", 4, 4)),
            measure(2, note("D", 4, 1), """ implicit="yes""""),
        )

        assertEquals(listOf(1920, 480), score.measures.map { it.lengthTicks })
    }

    @Test
    fun shortMeasureThatIsNotImplicitOrFirst_keepsNominalLength() {
        val score = singlePart(
            measure(1, attributes(divisions = 1, time = "4/4") + note("C", 4, 4)),
            measure(2, note("D", 4, 1)),
        )

        assertEquals(listOf(1920, 1920), score.measures.map { it.lengthTicks })
    }

    @Test
    fun overfullMeasure_usesContentLength() {
        val score = singlePart(measure(1, attributes(divisions = 1, time = "4/4") + note("C", 4, 5)))

        assertEquals(2400, score.measures.single().lengthTicks)
    }

    @Test
    fun scoreTimewise_throws() {
        val input = """<?xml version="1.0"?><score-timewise><measure number="1"/></score-timewise>""".byteInputStream()

        assertThrows(ImportException::class.java) { parse(input) }
    }

    @Test
    fun unparseableInput_throws() {
        assertThrows(ImportException::class.java) { parse("not xml at all".byteInputStream()) }
        assertThrows(ImportException::class.java) { parse(ByteArray(0).inputStream()) }
        assertThrows(ImportException::class.java) { parse("<html/>".byteInputStream()) }
    }

    @Test
    fun scoreWithoutPartsOrMeasures_throws() {
        assertThrows(ImportException::class.java) { parse(partwise("")) }
        assertThrows(ImportException::class.java) { parse(partwise(part("P1"))) }
    }

    @Test
    fun title_prefersWorkThenMovementThenFallback() {
        val body = part("P1", measure(1, attributes(divisions = 1) + note("C", 4, 4)))

        assertEquals("Work", parse(partwise("<work><work-title>Work</work-title></work><movement-title>Move</movement-title>$body")).title)
        assertEquals("Move", parse(partwise("<movement-title>Move</movement-title>$body")).title)
        assertEquals("Fallback", parse(partwise(body)).title)
    }

    @Test
    fun scoreWithoutMarks_hasEmptyStaffMarks() {
        val score = singlePart(measure(1, attributes(divisions = 1) + note("C", 4, 4)))

        assertEquals(StaffMarks(emptyList(), emptyList()), score.staffMarks)
    }

    @Test
    fun clefs_areReadPerStaff() {
        val score = singlePart(
            opening(clefs(clef("G", 1), clef("G", 2)) + quarters(4) + backup(4) + quarters(4, staff = 2)),
            measure(2, clefs(clef("F", 2)) + quarters(4)),
        )

        assertEquals(
            listOf(
                ClefChange(0, Hand.RIGHT, Clef.TREBLE),
                ClefChange(0, Hand.LEFT, Clef.TREBLE),
                ClefChange(1920, Hand.LEFT, Clef.BASS),
            ),
            score.staffMarks?.clefs,
        )
    }

    @Test
    fun clefInTheMiddleOfAMeasure_startsAtTheCursor() {
        val score = singlePart(opening(quarters(2) + clefs(clef("F", 1)) + quarters(2)))

        assertEquals(listOf(ClefChange(960, Hand.RIGHT, Clef.BASS)), score.staffMarks?.clefs)
    }

    @Test
    fun clefWithoutNumberIsTheFirstStaff_andUnsupportedSignsAreIgnored() {
        val score = singlePart(
            opening(clefs(clef("F")) + quarters(2) + clefs(clef("C", 1), clef("percussion", 2)) + quarters(2)),
        )

        assertEquals(listOf(ClefChange(0, Hand.RIGHT, Clef.BASS)), score.staffMarks?.clefs)
    }

    @Test
    fun redundantClefsAreDropped_andTheLastAtATickWins() {
        val score = singlePart(
            opening(
                quarters(1) + clefs(clef("G", 1)) + quarters(1) + clefs(clef("G", 1), clef("F", 1)) + quarters(1) +
                    clefs(clef("F", 1)) + quarters(1),
            ),
        )

        assertEquals(listOf(ClefChange(960, Hand.RIGHT, Clef.BASS)), score.staffMarks?.clefs)
    }

    @Test
    fun twoParts_mergeTheirMarks() {
        val start = attributes(divisions = 1, time = "4/4")
        val score = parse(
            partwise(
                part("P1", measure(1, start + clefs(clef("G")) + shift("down") + quarters(4) + shift("stop"))) +
                    part("P2", measure(1, start + quarters(2) + clefs(clef("G")) + shift("up") + quarters(2))),
            ),
        )

        assertEquals(
            listOf(ClefChange(0, Hand.RIGHT, Clef.TREBLE), ClefChange(960, Hand.LEFT, Clef.TREBLE)),
            score.staffMarks?.clefs,
        )
        assertEquals(
            listOf(OctaveShift(0, 1920, Hand.RIGHT, 1), OctaveShift(960, 1920, Hand.LEFT, -1)),
            score.staffMarks?.octaveShifts,
        )
    }

    @Test
    fun octaveShiftDown_isAnOttavaThatLeavesPitchesSounding() {
        val score = singlePart(opening(quarters(1) + shift("down", size = 8) + quarters(2) + shift("stop") + quarters(1)))

        assertEquals(listOf(OctaveShift(480, 1440, Hand.RIGHT, 1)), score.staffMarks?.octaveShifts)
        assertEquals(List(4) { 72 }, score.notes.map { it.pitch })
        assertEquals(List(4) { Spelling(0, 0, 5) }, score.notes.map { it.spelling })
    }

    @Test
    fun octaveShiftUpAndSizeFifteen_giveTheOtherDirectionAndTwoOctaves() {
        val score = singlePart(
            opening(
                shift("up", staff = 2) + quarters(2, staff = 2) + shift("stop", staff = 2) +
                    shift("down", size = 15, staff = 2) + quarters(2, staff = 2) + shift("stop", staff = 2),
            ),
        )

        assertEquals(
            listOf(OctaveShift(0, 960, Hand.LEFT, -1), OctaveShift(960, 1920, Hand.LEFT, 2)),
            score.staffMarks?.octaveShifts,
        )
    }

    @Test
    fun stops_areMatchedByNumberAcrossStaves() {
        val score = singlePart(
            opening(
                shift("down", number = 1, staff = 1) + shift("up", number = 2, staff = 2) + quarters(1) +
                    // Without <staff> the number alone tells which shift ends.
                    shift("stop", number = 2) + quarters(2) + shift("stop", number = 1, staff = 1) + quarters(1),
            ),
        )

        assertEquals(
            listOf(OctaveShift(0, 1440, Hand.RIGHT, 1), OctaveShift(0, 480, Hand.LEFT, -1)),
            score.staffMarks?.octaveShifts,
        )
    }

    @Test
    fun directionOffset_movesTheShift() {
        val score = singlePart(
            opening(shift("down", offset = 1) + quarters(4) + shift("stop", offset = -1)),
        )

        assertEquals(listOf(OctaveShift(480, 1440, Hand.RIGHT, 1)), score.staffMarks?.octaveShifts)
    }

    @Test
    fun unclosedShift_endsWithTheScore() {
        val score = singlePart(
            opening(quarters(2) + shift("down") + quarters(2)),
            measure(2, quarters(4)),
        )

        assertEquals(listOf(OctaveShift(960, 3840, Hand.RIGHT, 1)), score.staffMarks?.octaveShifts)
    }

    @Test
    fun restartedShiftClosesThePreviousOne_andEmptySpansAreDropped() {
        val score = singlePart(
            opening(
                shift("down") + quarters(2) + shift("down", size = 15) + quarters(1) + shift("stop") +
                    shift("up") + shift("stop") + quarters(1),
            ),
        )

        assertEquals(
            listOf(OctaveShift(0, 960, Hand.RIGHT, 1), OctaveShift(960, 1440, Hand.RIGHT, 2)),
            score.staffMarks?.octaveShifts,
        )
    }
}
