package com.openpiano.ui.session

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.openpiano.notation.render.NoteColor

/**
 * What the keys of the on-screen piano show. Write from the main thread; read in the draw phase only, so that presses
 * cost no recomposition.
 */
@Stable
class PianoKeyState {
    /** The keys to press. */
    var expected by mutableStateOf(emptySet<Int>())

    /** The keys held down, on the screen or on the keyboard, each with its judgement. */
    var pressed by mutableStateOf(emptyMap<Int, NoteColor>())
        private set

    fun press(pitch: Int, color: NoteColor) {
        pressed = pressed + (pitch to color)
    }

    fun release(pitch: Int) {
        pressed = pressed - pitch
    }

    fun releaseAll() {
        pressed = emptyMap()
    }
}
