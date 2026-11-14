package com.openpiano.notation.layout

/** Engraving dimensions in staff spaces that more than one layout stage needs. */
internal object Metrics {
    private const val HEAD_WIDTH = 1.18f
    private const val WHOLE_HEAD_WIDTH = 1.688f
    const val STEM_THICKNESS = 0.12f
    const val BEAM_THICKNESS = 0.5f

    /** Centre-to-centre distance of parallel beams. */
    const val BEAM_PITCH = 0.75f
    const val REST_WIDTH = 1.1f
    const val ACCIDENTAL_SLOT = 1.1f
    const val ACCIDENTAL_GAP = 0.2f
    const val DOT_GAP = 0.35f
    const val DOT_STEP = 0.6f
    const val FLAG_WIDTH = 1f

    fun headWidth(value: Int): Float = if (value == 0) WHOLE_HEAD_WIDTH else HEAD_WIDTH
}
