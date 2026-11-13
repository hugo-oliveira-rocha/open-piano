package com.openpiano.domain.model

private val NATURAL_SEMITONES = intArrayOf(0, 2, 4, 5, 7, 9, 11)
private val SHARP_ORDER = intArrayOf(3, 0, 4, 1, 5, 2, 6) // F C G D A E B
private val FLAT_ORDER = intArrayOf(6, 2, 5, 1, 4, 0, 3) // B E A D G C F

/** Notated spelling: step 0..6 = C..B, alter -2..+2, octave in scientific pitch (C4 = middle C = MIDI 60). */
data class Spelling(val step: Int, val alter: Int, val octave: Int) {
    val midiPitch: Int get() = (octave + 1) * 12 + NATURAL_SEMITONES[step] + alter

    companion object {
        /**
         * Notes diatonic to [key] take the key's spelling; other notes use sharps for
         * sharp keys (fifths >= 0) and flats for flat keys.
         */
        fun fromMidi(pitch: Int, key: KeySignature): Spelling {
            val pitchClass = pitch.mod(12)
            val step = (0..6).firstOrNull { (NATURAL_SEMITONES[it] + keyAlter(it, key)).mod(12) == pitchClass }
            val (spelledStep, alter) = if (step != null) {
                step to keyAlter(step, key)
            } else {
                chromaticSpelling(pitchClass, key)
            }
            // floorDiv keeps edge cases like Cb4 (MIDI 59) and B#3 (MIDI 60) in the notated octave.
            val octave = (pitch - NATURAL_SEMITONES[spelledStep] - alter).floorDiv(12) - 1
            return Spelling(spelledStep, alter, octave)
        }

        private fun keyAlter(step: Int, key: KeySignature): Int = when {
            key.fifths > 0 && step in SHARP_ORDER.take(key.fifths) -> 1
            key.fifths < 0 && step in FLAT_ORDER.take(-key.fifths) -> -1
            else -> 0
        }

        private fun chromaticSpelling(pitchClass: Int, key: KeySignature): Pair<Int, Int> {
            val natural = NATURAL_SEMITONES.indexOf(pitchClass)
            return when {
                natural >= 0 -> natural to 0
                key.fifths >= 0 -> NATURAL_SEMITONES.indexOf(pitchClass - 1) to 1
                else -> NATURAL_SEMITONES.indexOf(pitchClass + 1) to -1
            }
        }
    }
}
