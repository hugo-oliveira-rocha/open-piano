package com.openpiano.ui.session

/**
 * The geometry of the 88 keys of the on-screen piano. Horizontal positions and widths are in white key widths from the
 * left edge of the lowest key, vertical ones in fractions of the key height. Black keys lie on top of the white ones,
 * centred on the boundary between them.
 */
object PianoLayout {
    const val LOWEST_PITCH = 21
    const val HIGHEST_PITCH = 108
    const val WHITE_KEY_COUNT = 52
    const val BLACK_KEY_WIDTH = 0.6f
    const val BLACK_KEY_HEIGHT = 0.62f

    val pitches = LOWEST_PITCH..HIGHEST_PITCH

    private val blackPitchClasses = setOf(1, 3, 6, 8, 10)
    private val whitePitches = pitches.filterNot(::isBlack)
    private val blackPitches = pitches.filter(::isBlack)

    /** White keys first, as the black ones lie on top of them. */
    val drawingOrder = whitePitches + blackPitches

    // Found once, as drawing and hit testing ask for them for every key.
    private val leftEdges = FloatArray(HIGHEST_PITCH - LOWEST_PITCH + 1).also { edges ->
        var whiteKeysBelow = 0
        for (pitch in pitches) {
            edges[pitch - LOWEST_PITCH] =
                if (isBlack(pitch)) whiteKeysBelow - BLACK_KEY_WIDTH / 2 else (whiteKeysBelow++).toFloat()
        }
    }

    fun isBlack(pitch: Int): Boolean = pitch % 12 in blackPitchClasses

    fun width(pitch: Int): Float = if (isBlack(pitch)) BLACK_KEY_WIDTH else 1f

    fun left(pitch: Int): Float = leftEdges[pitch - LOWEST_PITCH]

    /** The key at [x] and [yFraction], null outside the keyboard. */
    fun pitchAt(x: Float, yFraction: Float): Int? {
        if (x < 0f || x >= WHITE_KEY_COUNT || yFraction < 0f || yFraction >= 1f) return null
        if (yFraction < BLACK_KEY_HEIGHT) {
            blackPitches.firstOrNull { x >= left(it) && x < left(it) + BLACK_KEY_WIDTH }?.let { return it }
        }
        return whitePitches[x.toInt()]
    }

    /** The position of the middle of a key. */
    fun centreOf(pitch: Int): Float = left(pitch) + width(pitch) / 2

    /**
     * The position at the left edge of a window [visible] white keys wide that has [centre] in its middle, moved as far
     * as needed to stay on the keyboard; zero when every key fits.
     */
    fun scrollCentredOn(centre: Float, visible: Float): Float =
        (centre - visible / 2).coerceIn(0f, maxOf(0f, WHITE_KEY_COUNT - visible))
}
