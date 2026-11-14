package com.openpiano.midi

import org.junit.Assert.assertEquals
import org.junit.Test

class MidiMessageParserTest {
    private val events = mutableListOf<String>()
    private val parser = MidiMessageParser(object : MidiInputListener {
        override fun onNoteOn(pitch: Int, velocity: Int, timestampNanos: Long) {
            events += "on $pitch $velocity @$timestampNanos"
        }

        override fun onNoteOff(pitch: Int, timestampNanos: Long) {
            events += "off $pitch @$timestampNanos"
        }

        override fun onSustain(down: Boolean, timestampNanos: Long) {
            events += "sustain $down @$timestampNanos"
        }
    })

    private fun feed(vararg bytes: Int, timestamp: Long = 0) {
        val data = ByteArray(bytes.size) { bytes[it].toByte() }
        parser.feed(data, 0, data.size, timestamp)
    }

    @Test
    fun noteOnAndOffOnSeveralChannels() {
        feed(0x90, 60, 100, 0x83, 61, 20, 0x9F, 62, 5, 0x80, 63, 0)

        assertEquals(listOf("on 60 100 @0", "off 61 @0", "on 62 5 @0", "off 63 @0"), events)
    }

    @Test
    fun noteOnWithZeroVelocityIsNoteOff() {
        feed(0x90, 60, 0)

        assertEquals(listOf("off 60 @0"), events)
    }

    @Test
    fun runningStatusAcrossSeveralNotes() {
        feed(0x90, 60, 100, 62, 90, 64, 0)

        assertEquals(listOf("on 60 100 @0", "on 62 90 @0", "off 64 @0"), events)
    }

    @Test
    fun realTimeBytesBetweenStatusAndDataAreIgnored() {
        feed(0x90, 0xFE, 60, 0xF8, 100, 0xFE, 62, 0xF8, 90)

        assertEquals(listOf("on 60 100 @0", "on 62 90 @0"), events)
    }

    @Test
    fun messageSplitAcrossTwoFeeds() {
        feed(0x90, 60)
        feed(100)

        assertEquals(listOf("on 60 100 @0"), events)
    }

    @Test
    fun messageSplitAcrossThreeFeeds() {
        feed(0x90)
        feed(60)
        feed(100)

        assertEquals(listOf("on 60 100 @0"), events)
    }

    @Test
    fun severalMessagesInOneFeed() {
        feed(0x90, 60, 100, 0x80, 60, 0, 0xB0, 64, 127)

        assertEquals(listOf("on 60 100 @0", "off 60 @0", "sustain true @0"), events)
    }

    @Test
    fun offsetAndCountAreHonoured() {
        val data = byteArrayOf(0x90.toByte(), 1, 2, 0x90.toByte(), 60, 100, 0x90.toByte(), 3, 4)

        parser.feed(data, offset = 3, count = 3, timestampNanos = 7)

        assertEquals(listOf("on 60 100 @7"), events)
    }

    @Test
    fun sustainReportsOnlyChangesOfThePedalState() {
        listOf(0, 127, 100, 20, 0).forEach { feed(0xB0, 64, it) }

        assertEquals(listOf("sustain true @0", "sustain false @0"), events)
    }

    @Test
    fun sustainThresholdIs64() {
        feed(0xB0, 64, 63)
        feed(0xB0, 64, 64)

        assertEquals(listOf("sustain true @0"), events)
    }

    @Test
    fun otherControllersAreIgnored() {
        feed(0xB0, 7, 127, 1, 127)

        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun programChangeConsumesOneDataByte() {
        feed(0xC0, 5, 0x90, 60, 100)
        feed(0xC0, 5, 6)

        assertEquals(listOf("on 60 100 @0"), events)
    }

    @Test
    fun noteAfterProgramChangeUsesNewStatus() {
        feed(0x90, 60, 100, 0xC0, 9, 0x80, 60, 0)

        assertEquals(listOf("on 60 100 @0", "off 60 @0"), events)
    }

    @Test
    fun otherTwoByteChannelMessagesAreConsumed() {
        feed(0xE0, 1, 2, 0xA0, 60, 50, 0x90, 60, 100)

        assertEquals(listOf("on 60 100 @0"), events)
    }

    @Test
    fun sysExIsSkipped() {
        feed(0xF0, 0x41, 0x10, 0x42, 0xF7, 0x90, 60, 100)

        assertEquals(listOf("on 60 100 @0"), events)
    }

    @Test
    fun sysExSplitAcrossFeedsIsSkipped() {
        feed(0x90, 60, 100)
        feed(0xF0, 0x41, 60)
        feed(0x10, 0xF7, 0x90, 62, 90)

        assertEquals(listOf("on 60 100 @0", "on 62 90 @0"), events)
    }

    @Test
    fun runningStatusIsResetBySysEx() {
        feed(0x90, 60, 100, 0xF0, 0xF7, 62, 90)

        assertEquals(listOf("on 60 100 @0"), events)
    }

    @Test
    fun systemCommonMessageResetsRunningStatus() {
        feed(0x90, 60, 100, 0xF1, 0x10, 62, 90)

        assertEquals(listOf("on 60 100 @0"), events)
    }

    @Test
    fun strayDataBytesAreIgnored() {
        feed(60, 100, 0x90, 62, 90)

        assertEquals(listOf("on 62 90 @0"), events)
    }

    @Test
    fun newStatusDiscardsIncompleteMessage() {
        feed(0x90, 60, 0x80, 62, 0)

        assertEquals(listOf("off 62 @0"), events)
    }

    @Test
    fun timestampIsPassedThrough() {
        feed(0x90, 60, 100, 0xB0, 64, 127, 0x80, 60, 0, timestamp = 123_456_789L)

        assertEquals(
            listOf("on 60 100 @123456789", "sustain true @123456789", "off 60 @123456789"),
            events,
        )
    }
}
