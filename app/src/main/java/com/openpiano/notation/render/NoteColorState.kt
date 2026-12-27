package com.openpiano.notation.render

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.Spelling
import com.openpiano.notation.layout.KeyAccidentals
import com.openpiano.notation.layout.Staff

private const val TREBLE_LOWEST_PITCH = 60 // middle C

enum class NoteColor { DEFAULT, CORRECT, WRONG }

/**
 * The wrongly pressed key of [pitch], drawn as a red notehead while held on [hand]'s staff at [position]
 * (see [Staff]) at [tick]. [accidental] is the alter to draw in front of the head, null when the key
 * signature already implies it.
 */
internal class WrongPress(val pitch: Int, val tick: Double, val hand: Hand, val position: Int, val accidental: Int?)

/**
 * Feedback colour of every notehead, indexed by note id, and the keys pressed wrongly. Write from the main
 * thread; the score is only invalidated in the draw phase, so feedback changes cost neither a recomposition
 * nor a re-layout.
 */
@Stable
class NoteColorState(noteCount: Int) {
    private val colors = ByteArray(noteCount)

    private val presses = mutableListOf<WrongPress>()

    private var version by mutableIntStateOf(0)

    internal val wrongPresses: List<WrongPress> get() = presses

    fun colorOf(noteId: Int): NoteColor = NoteColor.entries[colors[noteId].toInt()]

    /** Call from the draw phase once per draw so that later changes invalidate it. */
    internal fun observeChanges(): Int = version

    fun set(noteId: Int, color: NoteColor) {
        colors[noteId] = color.ordinal.toByte()
        version++
    }

    fun setAll(noteIds: IntArray, color: NoteColor) {
        noteIds.forEach { colors[it] = color.ordinal.toByte() }
        version++
    }

    /** Marks [pitch], pressed at [tick] in a score of key [key], unless that key is marked already. */
    fun addWrongPress(pitch: Int, tick: Double, key: KeySignature) {
        if (presses.any { it.pitch == pitch }) return
        val hand = if (pitch >= TREBLE_LOWEST_PITCH) Hand.RIGHT else Hand.LEFT
        val spelling = Spelling.fromMidi(pitch, key)
        val position = Staff.position(spelling, hand)
        val accidental = spelling.alter.takeIf { it != KeyAccidentals.alterOf(spelling.step, key) }
        presses += WrongPress(pitch, tick, hand, position, accidental)
        version++
    }

    /** Removes the mark of [pitch], if any, once its key is released. */
    fun removeWrongPress(pitch: Int) {
        if (presses.removeAll { it.pitch == pitch }) version++
    }

    fun clear() {
        colors.fill(0)
        presses.clear()
        version++
    }
}
