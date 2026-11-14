package com.openpiano.transport

import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.Measure
import com.openpiano.domain.model.NoteEvent
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.Spelling
import com.openpiano.domain.model.TempoChange
import com.openpiano.domain.model.TempoMap
import com.openpiano.domain.model.TimeSignature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MS = 1_000_000L
private const val SECOND = 1_000_000_000L
private val FOUR_FOUR = TimeSignature(4, 4)

/** Records every call as text such as `on60R@500000000`, `off60R@…`, `click+@…` (+ = accent). */
private class RecordingSink : PlaybackSink {
    val calls = mutableListOf<String>()

    override fun noteOn(pitch: Int, velocity: Int, hand: Hand, atNanos: Long) {
        calls += "on$pitch${hand.name[0]}@$atNanos"
    }

    override fun noteOff(pitch: Int, hand: Hand, atNanos: Long) {
        calls += "off$pitch${hand.name[0]}@$atNanos"
    }

    override fun click(accent: Boolean, atNanos: Long) {
        calls += "click${if (accent) '+' else '-'}@$atNanos"
    }

    override fun allNotesOff() {
        calls += "allNotesOff"
    }
}

class PlaybackSchedulerTest {
    private val sink = RecordingSink()

    private fun note(
        id: Int,
        pitch: Int,
        start: Int,
        duration: Int,
        hand: Hand = Hand.RIGHT,
        tieStart: Boolean = false,
        tieStop: Boolean = false,
    ) = NoteEvent(
        id, pitch, Spelling.fromMidi(pitch, KeySignature(0)), start, duration, hand, voice = 1, tieStart, tieStop,
    )

    private fun measure(
        index: Int,
        start: Int,
        length: Int = FOUR_FOUR.ticksPerMeasure,
        time: TimeSignature = FOUR_FOUR,
        notes: List<NoteEvent> = emptyList(),
    ) = Measure(index, start, length, time, KeySignature(0), notes)

    private fun scoreOf(vararg measures: Measure, changes: List<TempoChange> = listOf(TempoChange(0, 120.0))) =
        Score("test", measures.toList(), TempoMap(changes))

    private class Rig(val clock: TransportClock, val scheduler: PlaybackScheduler)

    private fun rig(score: Score, metronome: Boolean = false, right: Boolean = true, left: Boolean = false): Rig {
        val clock = TransportClock(score.tempoMap)
        val scheduler = PlaybackScheduler(score, clock, sink)
        scheduler.metronomeEnabled = metronome
        scheduler.playRightHand = right
        scheduler.playLeftHand = left
        return Rig(clock, scheduler)
    }

    private fun Rig.pumpUntil(endNanos: Long, stepNanos: Long = 10 * MS) {
        var now = 0L
        while (now <= endNanos) {
            scheduler.pump(now)
            now += stepNanos
        }
    }

    /** Two 4/4 measures: C4 for a beat, then C3 (left hand) a beat later. */
    private val twoHands = scoreOf(
        measure(0, 0, notes = listOf(note(0, 60, 0, 480), note(1, 48, 480, 480, Hand.LEFT))),
        measure(1, 1920),
    )

    @Test
    fun notes_getExactTimesAtConstantTempo() {
        val rig = rig(twoHands)
        rig.clock.start(0)
        rig.pumpUntil(3 * SECOND)
        assertEquals(listOf("on60R@0", "off60R@${SECOND / 2}"), sink.calls)
    }

    @Test
    fun endTick_defaultChangesNothing() {
        val rig = rig(twoHands)
        assertEquals(Int.MAX_VALUE, rig.scheduler.endTick)
        rig.clock.start(0)
        rig.pumpUntil(3 * SECOND)
        assertEquals(listOf("on60R@0", "off60R@${SECOND / 2}"), sink.calls)
    }

    @Test
    fun endTick_blocksClicksAndNoteOnsAtOrAfterIt() {
        val score = scoreOf(measure(0, 0, notes = listOf(note(0, 60, 0, 480), note(1, 62, 960, 480))), measure(1, 1920))
        val rig = rig(score, metronome = true)
        rig.scheduler.endTick = 960
        rig.clock.start(0)
        rig.pumpUntil(3 * SECOND)
        assertEquals(listOf("click+@0", "on60R@0", "off60R@${SECOND / 2}", "click-@${SECOND / 2}"), sink.calls)
    }

    @Test
    fun endTick_releasesNoteSoundingAtItExactlyOnce() {
        val score = scoreOf(measure(0, 0, notes = listOf(note(0, 60, 0, 1920))))
        val rig = rig(score)
        rig.scheduler.endTick = 960
        rig.clock.start(0)
        rig.pumpUntil(3 * SECOND)
        assertEquals(listOf("on60R@0", "off60R@$SECOND"), sink.calls)
    }

    @Test
    fun tempoScale_stretchesNoteTimes() {
        val rig = rig(twoHands)
        rig.clock.setTempoScale(0.5, 0)
        rig.clock.start(0)
        rig.pumpUntil(3 * SECOND)
        assertEquals(listOf("on60R@0", "off60R@$SECOND"), sink.calls)
    }

    @Test
    fun onlyEnabledHandsPlay() {
        val rig = rig(twoHands, right = false, left = true)
        rig.clock.start(0)
        rig.pumpUntil(3 * SECOND)
        assertEquals(listOf("on48L@${SECOND / 2}", "off48L@$SECOND"), sink.calls)
    }

    @Test
    fun noHandEnabled_playsNothing() {
        val rig = rig(twoHands, right = false)
        rig.clock.start(0)
        rig.pumpUntil(3 * SECOND)
        assertTrue(sink.calls.isEmpty())
    }

    @Test
    fun tiedNotes_soundAsOneLongNote() {
        val tied = scoreOf(
            measure(
                0,
                0,
                notes = listOf(
                    note(0, 60, 0, 480, tieStart = true),
                    note(1, 60, 480, 480, tieStop = true),
                ),
            ),
        )
        val rig = rig(tied)
        rig.clock.start(0)
        rig.pumpUntil(3 * SECOND)
        assertEquals(listOf("on60R@0", "off60R@$SECOND"), sink.calls)
    }

    @Test
    fun metronome_accentsFirstBeatIn44() {
        val rig = rig(scoreOf(measure(0, 0)), metronome = true, right = false)
        rig.clock.start(0)
        rig.pumpUntil(3 * SECOND)
        val beat = SECOND / 2
        assertEquals(listOf("click+@0", "click-@$beat", "click-@${2 * beat}", "click-@${3 * beat}"), sink.calls)
    }

    @Test
    fun metronome_in34HasThreeBeats() {
        val time = TimeSignature(3, 4)
        val rig = rig(scoreOf(measure(0, 0, time.ticksPerMeasure, time)), metronome = true, right = false)
        rig.clock.start(0)
        rig.pumpUntil(3 * SECOND)
        val beat = SECOND / 2
        assertEquals(listOf("click+@0", "click-@$beat", "click-@${2 * beat}"), sink.calls)
    }

    @Test
    fun metronome_in68ClicksEveryEighth() {
        val time = TimeSignature(6, 8)
        val rig = rig(scoreOf(measure(0, 0, time.ticksPerMeasure, time)), metronome = true, right = false)
        rig.clock.start(0)
        rig.pumpUntil(3 * SECOND)
        val beat = SECOND / 4
        val expected = listOf("click+@0") + (1..5).map { "click-@${it * beat}" }
        assertEquals(expected, sink.calls)
    }

    @Test
    fun metronome_withPickup_alignsBeatsToThePickupEnd() {
        val pickup = scoreOf(measure(0, 0, 480), measure(1, 480))
        val rig = rig(pickup, metronome = true, right = false)
        rig.clock.start(0)
        rig.pumpUntil(4 * SECOND)
        val beat = SECOND / 2
        val expected = listOf("click-@0", "click+@$beat") + (2..4).map { "click-@${it * beat}" }
        assertEquals(expected, sink.calls)
    }

    @Test
    fun countIn_clicksOnTheBeatGridBeforeTheScoreAndNoNotes() {
        val rig = rig(scoreOf(measure(0, 0, notes = listOf(note(0, 60, 0, 480)))), metronome = true)
        rig.clock.seek(-1920.0, 0)
        rig.clock.start(0)
        rig.pumpUntil(5 * SECOND)
        val beat = SECOND / 2
        val expected = listOf("click+@0", "click-@$beat", "click-@${2 * beat}", "click-@${3 * beat}") +
            listOf("click+@${4 * beat}", "on60R@${4 * beat}", "off60R@${5 * beat}", "click-@${5 * beat}") +
            listOf("click-@${6 * beat}", "click-@${7 * beat}")
        assertEquals(expected, sink.calls)
    }

    @Test
    fun lateFirstPump_stillSchedulesTheNoteAtTheStart() {
        val rig = rig(twoHands)
        rig.clock.start(0)
        rig.scheduler.pump(30 * MS)
        assertEquals(listOf("on60R@0"), sink.calls)
    }

    @Test
    fun pumpInterval_doesNotChangeTheScheduledEvents() {
        val busy = scoreOf(
            measure(0, 0, notes = listOf(note(0, 60, 0, 480), note(1, 64, 480, 960), note(2, 48, 960, 480, Hand.LEFT))),
            measure(1, 1920, notes = listOf(note(3, 67, 1920, 1920))),
            changes = listOf(TempoChange(0, 120.0), TempoChange(960, 90.0)),
        )
        val results = listOf(1 * MS, 40 * MS).map { step ->
            val local = RecordingSink()
            val clock = TransportClock(busy.tempoMap)
            val scheduler = PlaybackScheduler(busy, clock, local)
            scheduler.playRightHand = true
            scheduler.playLeftHand = true
            clock.start(0)
            var now = 0L
            while (now <= 6 * SECOND) {
                scheduler.pump(now)
                now += step
            }
            local.calls
        }
        assertTrue(results[0].size > 10)
        assertEquals(results[0], results[1])
    }

    @Test
    fun pausedClock_schedulesNothing() {
        val rig = rig(twoHands, metronome = true)
        rig.pumpUntil(3 * SECOND)
        assertTrue(sink.calls.isEmpty())
    }

    @Test
    fun loop_repeatsEventsAndReleasesSoundingNotesAtTheWrap() {
        val looped = scoreOf(
            measure(0, 0, notes = listOf(note(0, 60, 0, 480), note(1, 62, 1440, 960))),
            measure(1, 1920),
        )
        for (step in listOf(1 * MS, 40 * MS)) {
            sink.calls.clear()
            val rig = rig(looped)
            rig.clock.setLoop(0, 1920, 0)
            rig.clock.start(0)
            rig.pumpUntil(3 * SECOND, step)
            val expected = listOf(
                "on60R@0", "off60R@${SECOND / 2}", "on62R@${SECOND * 3 / 2}",
                "off62R@${2 * SECOND}", "on60R@${2 * SECOND}", "off60R@${SECOND * 5 / 2}",
            )
            assertEquals("step $step", expected, sink.calls)
        }
    }

    @Test
    fun notesFromTick_skipsNotesOfTheCountInMeasureButKeepsItsClicks() {
        val midScore = scoreOf(
            measure(0, 0),
            measure(1, 1920, notes = listOf(note(0, 60, 1920, 480))),
            measure(2, 3840, notes = listOf(note(1, 62, 3840, 480))),
        )
        val rig = rig(midScore, metronome = true)
        rig.scheduler.notesFromTick = 3840
        rig.clock.seek(1920.0, 0)
        rig.clock.start(0)
        rig.pumpUntil(5 * SECOND)
        val beat = SECOND / 2
        val expected = listOf("click+@0", "click-@$beat", "click-@${2 * beat}", "click-@${3 * beat}") +
            listOf("click+@${4 * beat}", "on62R@${4 * beat}", "off62R@${5 * beat}", "click-@${5 * beat}") +
            listOf("click-@${6 * beat}", "click-@${7 * beat}")
        assertEquals(expected, sink.calls)
    }

    @Test
    fun notesFromTick_silencesATiedChainThatStartsBeforeIt() {
        val tied = scoreOf(
            measure(0, 0),
            measure(1, 1920, notes = listOf(note(0, 60, 1920, 1920, tieStart = true))),
            measure(2, 3840, notes = listOf(note(1, 60, 3840, 480, tieStop = true))),
        )
        val rig = rig(tied)
        rig.scheduler.notesFromTick = 3840
        rig.clock.seek(1920.0, 0)
        rig.clock.start(0)
        rig.pumpUntil(5 * SECOND)
        assertTrue(sink.calls.isEmpty())
    }

    @Test
    fun reset_silencesTheSink() {
        val rig = rig(twoHands)
        rig.clock.start(0)
        rig.scheduler.pump(0)
        rig.scheduler.reset()
        assertEquals("allNotesOff", sink.calls.last())
    }

    @Test
    fun afterReset_schedulingResumesFromTheNewPosition() {
        val rig = rig(twoHands)
        rig.clock.start(0)
        rig.scheduler.pump(0)
        rig.clock.seek(480.0, SECOND)
        rig.scheduler.reset()
        sink.calls.clear()
        rig.scheduler.pump(SECOND)
        assertEquals(listOf<String>(), sink.calls)
        rig.clock.seek(0.0, 2 * SECOND)
        rig.scheduler.reset()
        sink.calls.clear()
        rig.scheduler.pump(2 * SECOND)
        assertEquals(listOf("on60R@${2 * SECOND}"), sink.calls)
    }
}
