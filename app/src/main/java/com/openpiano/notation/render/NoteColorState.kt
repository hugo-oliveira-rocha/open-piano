package com.openpiano.notation.render

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

enum class NoteColor { DEFAULT, CORRECT, WRONG }

/**
 * Feedback colour of every notehead, indexed by note id. Write from the main thread; the score is only
 * invalidated in the draw phase, so colour changes cost neither a recomposition nor a re-layout.
 */
@Stable
class NoteColorState(noteCount: Int) {
    private val colors = ByteArray(noteCount)

    private var version by mutableIntStateOf(0)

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

    fun clear() {
        colors.fill(0)
        version++
    }
}
