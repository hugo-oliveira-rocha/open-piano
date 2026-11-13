package com.openpiano.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SpellingTest {
    @Test
    fun midiPitch_middleCIs60() {
        assertEquals(60, Spelling(step = 0, alter = 0, octave = 4).midiPitch)
    }

    @Test
    fun midiPitch_appliesAlterAndOctave() {
        assertEquals(61, Spelling(step = 0, alter = 1, octave = 4).midiPitch)
        assertEquals(63, Spelling(step = 2, alter = -1, octave = 4).midiPitch)
        assertEquals(59, Spelling(step = 0, alter = -1, octave = 4).midiPitch)
        assertEquals(69, Spelling(step = 5, alter = 0, octave = 4).midiPitch)
    }

    @Test
    fun fromMidi_roundTripsEveryPitchInEveryKey() {
        for (fifths in -7..7) {
            for (pitch in 21..108) {
                assertEquals(pitch, Spelling.fromMidi(pitch, KeySignature(fifths)).midiPitch)
            }
        }
    }

    @Test
    fun fromMidi_cMajorUsesNaturalsAndSharps() {
        val key = KeySignature(0)

        assertEquals(Spelling(0, 0, 4), Spelling.fromMidi(60, key))
        assertEquals(Spelling(0, 1, 4), Spelling.fromMidi(61, key))
        assertEquals(Spelling(6, 0, 4), Spelling.fromMidi(71, key))
    }

    @Test
    fun fromMidi_dMajorSpellsC61AsCSharp() {
        val key = KeySignature(2)

        assertEquals(Spelling(0, 1, 4), Spelling.fromMidi(61, key))
        assertEquals(Spelling(3, 1, 4), Spelling.fromMidi(66, key))
        assertEquals(Spelling(0, 0, 4), Spelling.fromMidi(60, key))
    }

    @Test
    fun fromMidi_eFlatMajorSpellsWithFlats() {
        val key = KeySignature(-3)

        assertEquals(Spelling(2, -1, 4), Spelling.fromMidi(63, key))
        assertEquals(Spelling(1, -1, 4), Spelling.fromMidi(61, key))
        assertEquals(Spelling(6, -1, 4), Spelling.fromMidi(70, key))
    }

    @Test
    fun fromMidi_keepsNotatedOctaveForCFlat() {
        assertEquals(Spelling(0, -1, 4), Spelling.fromMidi(59, KeySignature(-7)))
    }
}
