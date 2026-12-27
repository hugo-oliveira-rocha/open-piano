package com.openpiano.notation.layout

import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.NoteEvent
import com.openpiano.domain.model.Spelling
import kotlin.math.abs

/**
 * Vertical geometry of the grand staff before a system is normalised: the treble top line is at y = 0.
 * Staff positions count half spaces upwards from the bottom line of a staff (E4 in treble, G2 in bass).
 */
internal object Staff {
    const val TREBLE_TOP = 0f
    const val BASS_TOP = 12f
    const val BOTTOM = BASS_TOP + 4f
    const val MIDDLE_POSITION = 4

    private const val TREBLE_BOTTOM_LINE = 4 * 7 + 2
    private const val BASS_BOTTOM_LINE = 2 * 7 + 4

    fun top(hand: Hand): Float = if (hand == Hand.RIGHT) TREBLE_TOP else BASS_TOP

    fun y(hand: Hand, position: Float): Float = top(hand) + 4f - position / 2f

    fun y(hand: Hand, position: Int): Float = y(hand, position.toFloat())

    fun position(spelling: Spelling, hand: Hand): Int =
        spelling.octave * 7 + spelling.step - if (hand == Hand.RIGHT) TREBLE_BOTTOM_LINE else BASS_BOTTOM_LINE

    fun position(note: NoteEvent): Int = position(note.spelling, note.hand)
}

internal object KeyAccidentals {
    private val SHARP_STEPS = intArrayOf(3, 0, 4, 1, 5, 2, 6) // F C G D A E B
    private val FLAT_STEPS = intArrayOf(6, 2, 5, 1, 4, 0, 3) // B E A D G C F
    private val TREBLE_SHARP_POSITIONS = intArrayOf(8, 5, 9, 6, 3, 7, 4)
    private val TREBLE_FLAT_POSITIONS = intArrayOf(4, 7, 3, 6, 2, 5, 1)
    private const val BASS_OFFSET = 2

    fun alterOf(step: Int, key: KeySignature): Int = when {
        key.fifths > 0 && SHARP_STEPS.indexOf(step) in 0 until key.fifths -> 1
        key.fifths < 0 && FLAT_STEPS.indexOf(step) in 0 until -key.fifths -> -1
        else -> 0
    }

    /** Number of accidentals drawn for [fifths]. */
    fun count(fifths: Int): Int = abs(fifths).coerceAtMost(7)

    fun position(hand: Hand, fifths: Int, index: Int): Int {
        val trebleTable = if (fifths > 0) TREBLE_SHARP_POSITIONS else TREBLE_FLAT_POSITIONS
        return trebleTable[index] - if (hand == Hand.RIGHT) 0 else BASS_OFFSET
    }
}
