package com.openpiano.importer

import com.openpiano.domain.model.Clef
import com.openpiano.domain.model.ClefChange
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.Measure
import com.openpiano.domain.model.NoteEvent
import com.openpiano.domain.model.OctaveShift
import com.openpiano.domain.model.PPQ
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.Spelling
import com.openpiano.domain.model.StaffMarks
import com.openpiano.domain.model.TempoChange
import com.openpiano.domain.model.TempoMap
import com.openpiano.domain.model.TimeSignature
import com.openpiano.domain.model.defaultClef
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import java.io.InputStream
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToInt

private val STEPS = listOf("C", "D", "E", "F", "G", "A", "B")

internal fun parseXml(input: InputStream): Document {
    val builder = DocumentBuilderFactory.newInstance().newDocumentBuilder()
    // MusicXML files declare a DOCTYPE with a remote DTD; resolving it would hit the network.
    builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
    return try {
        builder.parse(input)
    } catch (e: SAXException) {
        throw ImportException("The file is not valid XML", e)
    }
}

/** Parses `score-partwise` MusicXML; repeats are not unrolled. */
object MusicXmlParser {
    fun parse(input: InputStream, fallbackTitle: String): Score {
        val root = parseXml(input).documentElement
        when (root.tagName) {
            "score-partwise" -> Unit
            "score-timewise" -> throw ImportException("Time-wise MusicXML (score-timewise) is not supported")
            else -> throw ImportException("The file is not a MusicXML score")
        }
        val parts = root.children("part")
        val first = parts.firstOrNull() ?: throw ImportException("The score contains no parts")
        val twoStaves = (first.descendantTexts("staves") + first.descendantTexts("staff"))
            .any { (it.toIntOrNull() ?: 0) >= 2 }

        val primary = PartParser(first, Hand.RIGHT, splitStaves = twoStaves).parse()
        if (primary.measures.isEmpty()) throw ImportException("The score contains no measures")
        val secondary = if (twoStaves) null else parts.getOrNull(1)?.let { PartParser(it, Hand.LEFT).parse() }

        val notes = (primary.notes + secondary?.notes.orEmpty())
            .sortedWith(compareBy({ it.startTick }, { it.pitch }))
            .mapIndexed { id, note -> note.copy(id = id) }
        val measures = primary.measures.withNotes(notes)
        val scoreEnd = measures.last().let { it.startTick + it.lengthTicks }
        return Score(
            title = title(root, fallbackTitle),
            measures = measures,
            tempoMap = TempoMap(primary.tempos),
            staffMarks = StaffMarks(
                clefs = clefChanges(primary.clefs + secondary?.clefs.orEmpty()),
                octaveShifts = disjointShifts(primary.shifts + secondary?.shifts.orEmpty(), scoreEnd),
            ),
        )
    }

    /** Drops clefs that change nothing; of several at one tick the last written wins. */
    private fun clefChanges(clefs: List<ClefChange>): List<ClefChange> =
        clefs.groupBy { it.hand }.flatMap { (hand, changes) ->
            var inForce = hand.defaultClef
            changes.associateBy { it.tick }.values.sortedBy { it.tick }.filter { change ->
                // A clef at the very start is the staff's clef rather than a change, so it is always kept.
                val keep = change.tick == 0 || change.clef != inForce
                inForce = change.clef
                keep
            }
        }.sortedWith(compareBy({ it.tick }, { it.hand }))

    /** Cuts each shift off where the next one of its hand starts or the score ends, and drops empty spans. */
    private fun disjointShifts(shifts: List<OctaveShift>, scoreEnd: Int): List<OctaveShift> =
        shifts.groupBy { it.hand }.values.flatMap { ofHand ->
            val sorted = ofHand.sortedBy { it.startTick }
            sorted.mapIndexed { i, shift ->
                val nextStart = sorted.getOrNull(i + 1)?.startTick ?: scoreEnd
                shift.copy(endTick = minOf(shift.endTick, nextStart, scoreEnd))
            }.filter { it.startTick < it.endTick }
        }.sortedWith(compareBy({ it.startTick }, { it.hand }))

    private fun title(root: Element, fallbackTitle: String): String =
        listOfNotNull(root.child("work")?.childText("work-title"), root.childText("movement-title"))
            .firstOrNull { it.isNotBlank() } ?: fallbackTitle
}

private class ParsedPart(
    val measures: List<Measure>,
    val notes: List<NoteEvent>,
    val tempos: List<TempoChange>,
    val clefs: List<ClefChange>,
    val shifts: List<OctaveShift>,
)

/** An `<octave-shift>` that has started and not yet stopped. */
private data class ShiftId(val number: Int, val hand: Hand)

/** Walks one `<part>`; [hand] is used for every note unless [splitStaves] maps staff 1 / 2 to RIGHT / LEFT. */
private class PartParser(
    private val part: Element,
    private val hand: Hand,
    private val splitStaves: Boolean = false,
) {
    private val measures = mutableListOf<Measure>()
    private val notes = mutableListOf<NoteEvent>()
    private val tempos = mutableListOf<TempoChange>()
    private val clefs = mutableListOf<ClefChange>()
    private val shifts = mutableListOf<OctaveShift>()

    /** Open shifts, each holding its span with a still unknown end. */
    private val openShifts = mutableMapOf<ShiftId, OctaveShift>()

    // MusicXML requires <divisions> before the first note; 1 only guards against dividing by zero in broken files.
    private var divisions = 1
    private var time = TimeSignature(4, 4)
    private var key = KeySignature(0)

    // Positions are kept in divisions since [anchorTick] so that rounding never accumulates across notes.
    private var anchorTick = 0
    private var cursor = 0
    private var chordStart = 0
    private var furthestTick = 0

    fun parse(): ParsedPart {
        var measureStart = 0
        for (element in part.children("measure")) {
            val measure = readMeasure(element, measures.size, measureStart)
            measures += measure
            measureStart += measure.lengthTicks
        }
        // Shifts that never stop run to the end of the score.
        shifts += openShifts.values
        return ParsedPart(measures, notes, tempos, clefs, shifts)
    }

    private fun readMeasure(element: Element, index: Int, startTick: Int): Measure {
        anchorTick = startTick
        cursor = 0
        chordStart = 0
        furthestTick = startTick
        for (child in element.elements()) {
            when (child.tagName) {
                "attributes" -> readAttributes(child)
                "note" -> readNote(child)
                "backup" -> cursor -= child.requireInt("duration")
                "forward" -> {
                    cursor += child.requireInt("duration")
                    reach(cursor)
                }
                "direction" -> readDirection(child)
                "sound" -> readSound(child)
            }
        }
        val nominal = time.ticksPerMeasure
        val content = furthestTick - startTick
        val mayBeShort = index == 0 || element.getAttribute("implicit") == "yes"
        val length = if (mayBeShort && content in 1 until nominal) content else maxOf(content, nominal)
        return Measure(index, startTick, length, time, key, emptyList())
    }

    private fun readAttributes(attributes: Element) {
        attributes.childText("divisions")?.let { text ->
            val newDivisions = text.toIntOrNull()?.takeIf { it > 0 } ?: throw ImportException("Invalid <divisions> value")
            anchorTick = tickAt(cursor)
            cursor = 0
            chordStart = 0
            divisions = newDivisions
        }
        attributes.child("key")?.childText("fifths")?.toIntOrNull()?.takeIf { it in -7..7 }?.let { key = KeySignature(it) }
        attributes.child("time")?.let { element ->
            val beats = element.childText("beats")?.toIntOrNull()?.takeIf { it > 0 }
            val beatType = element.childText("beat-type")?.toIntOrNull()?.takeIf { it > 0 }
            if (beats != null && beatType != null) time = TimeSignature(beats, beatType)
        }
        attributes.children("clef").forEach(::readClef)
    }

    /** Only G and F clefs are drawn; any other sign leaves the clef in force. */
    private fun readClef(element: Element) {
        val clef = when (element.childText("sign")) {
            "G" -> Clef.TREBLE
            "F" -> Clef.BASS
            else -> return
        }
        val staff = element.getAttribute("number").toIntOrNull() ?: 1
        clefs += ClefChange(tickAt(cursor), handFor(staff), clef)
    }

    private fun readDirection(direction: Element) {
        direction.child("sound")?.let(::readSound)
        val offset = direction.childText("offset")?.toDoubleOrNull()?.roundToInt() ?: 0
        val tick = tickAt(cursor + offset).coerceAtLeast(0)
        direction.children("direction-type")
            .flatMap { it.children("octave-shift") }
            .forEach { readOctaveShift(it, tick, direction.intChild("staff")) }
    }

    /** `down` means the notes are written below their sounding pitch (8va), `up` above it (8vb). */
    private fun readOctaveShift(element: Element, tick: Int, staff: Int?) {
        val number = element.getAttribute("number").toIntOrNull() ?: 1
        val octaves = if (element.getAttribute("size") == "15") 2 else 1
        val id = ShiftId(number, handFor(staff ?: 1))
        fun start(signedOctaves: Int) {
            close(id, tick)
            openShifts[id] = OctaveShift(tick, Int.MAX_VALUE, id.hand, signedOctaves)
        }
        when (element.getAttribute("type")) {
            "down" -> start(octaves)
            "up" -> start(-octaves)
            "stop" -> {
                // Some exporters omit or misplace <staff> on the stop; the number then identifies the shift.
                val stopped = id.takeIf { staff != null && it in openShifts }
                    ?: openShifts.keys.filter { it.number == number }.minByOrNull { it.hand }
                stopped?.let { close(it, tick) }
            }
        }
    }

    private fun close(id: ShiftId, tick: Int) {
        openShifts.remove(id)?.let { shifts += it.copy(endTick = tick) }
    }

    private fun readSound(sound: Element) {
        sound.getAttribute("tempo").toDoubleOrNull()?.takeIf { it > 0.0 }?.let {
            tempos += TempoChange(tickAt(cursor), it)
        }
    }

    private fun readNote(note: Element) {
        if (note.child("grace") != null) return
        val duration = note.requireInt("duration")
        val isChord = note.child("chord") != null
        val start = if (isChord) chordStart else cursor
        if (!isChord) {
            chordStart = start
            cursor += duration
        }
        reach(start + duration)

        // Rests and unpitched notes only advance time.
        val pitch = note.child("pitch") ?: return
        val spelling = readSpelling(pitch)
        val startTick = tickAt(start)
        notes += NoteEvent(
            id = 0, // Assigned once all parts are merged and sorted.
            pitch = spelling.midiPitch,
            spelling = spelling,
            startTick = startTick,
            durationTicks = tickAt(start + duration) - startTick,
            hand = handFor(note.intChild("staff") ?: 1),
            voice = note.intChild("voice") ?: 1,
            tieStart = note.hasTie("start"),
            tieStop = note.hasTie("stop"),
        )
    }

    private fun readSpelling(pitch: Element): Spelling {
        val step = pitch.childText("step")?.let(STEPS::indexOf)?.takeIf { it >= 0 }
            ?: throw ImportException("Invalid <step> in <pitch>")
        val alter = pitch.childText("alter")?.toDoubleOrNull()?.roundToInt() ?: 0
        return Spelling(step, alter, pitch.requireInt("octave"))
    }

    private fun handFor(staff: Int): Hand = when {
        !splitStaves -> hand
        staff == 1 -> Hand.RIGHT
        else -> Hand.LEFT
    }

    private fun reach(position: Int) {
        furthestTick = maxOf(furthestTick, tickAt(position))
    }

    private fun tickAt(position: Int): Int = anchorTick + (position * PPQ + divisions / 2).floorDiv(divisions)
}

private fun Element.elements(): List<Element> =
    (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<Element>()

private fun Element.children(name: String): List<Element> = elements().filter { it.tagName == name }

private fun Element.child(name: String): Element? = elements().firstOrNull { it.tagName == name }

private fun Element.childText(name: String): String? = child(name)?.textContent?.trim()

private fun Element.intChild(name: String): Int? = childText(name)?.toIntOrNull()

private fun Element.requireInt(name: String): Int =
    intChild(name) ?: throw ImportException("Missing or invalid <$name> in <$tagName>")

private fun Element.hasTie(type: String): Boolean = children("tie").any { it.getAttribute("type") == type }

private fun Element.descendantTexts(name: String): List<String> =
    getElementsByTagName(name).let { nodes -> (0 until nodes.length).map { nodes.item(it).textContent.trim() } }
