package com.openpiano.notation.layout

import com.openpiano.domain.model.Hand

/**
 * Collects the drawing primitives of one system in the pre-normalised coordinate space of [Staff], then
 * shifts them so that the system's top edge is y = 0 and converts them to sorted primitive arrays.
 */
internal class SystemBuilder(private val firstMeasure: Int) {
    class Head(val noteId: Int, val x: Float, val y: Float, val stemUp: Boolean)

    private class GlyphItem(val char: Char, val x: Float, val y: Float, val scale: Float, val noteId: Int, val hand: Int)

    private class LineItem(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val thickness: Float, val hand: Int)

    private class TieItem(val x1: Float, val x2: Float, val y: Float, val bulge: Float, val hand: Int)

    val heads = ArrayList<Head>()

    private val glyphs = ArrayList<GlyphItem>()
    private val lines = ArrayList<LineItem>()
    private val ties = ArrayList<TieItem>()
    private val measureX = ArrayList<Float>()
    private var startTick = 0
    private val pointTicks = ArrayList<Int>()
    private val pointX = ArrayList<Float>()
    private var endTick = 0
    private var minY = Float.MAX_VALUE
    private var maxY = -Float.MAX_VALUE

    /** Where the first measure's notation starts, i.e. after its clef and signatures. */
    var contentStartX = 0f
        private set

    /** Right edge of the closing barline of the last measure added so far. */
    val endX: Float get() = measureX.last()

    fun glyph(char: Char, x: Float, y: Float, hand: Hand?, noteId: Int = -1, scale: Float = 1f) {
        glyphs += GlyphItem(char, x, y, scale, noteId, hand?.ordinal ?: -1)
        includeY(y - GLYPH_Y_PADDING)
        includeY(y + GLYPH_Y_PADDING)
    }

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, thickness: Float, hand: Hand?) {
        val handIndex = hand?.ordinal ?: -1
        lines += if (x1 <= x2) LineItem(x1, y1, x2, y2, thickness, handIndex) else LineItem(x2, y2, x1, y1, thickness, handIndex)
        includeY(y1)
        includeY(y2)
    }

    /** Ignored when [x2] does not lie to the right of [x1]. */
    fun tie(x1: Float, x2: Float, y: Float, bulge: Float, hand: Hand) {
        if (x2 <= x1) return
        ties += TieItem(x1, x2, y, bulge, hand.ordinal)
        includeY(y + bulge)
    }

    fun recordHead(noteId: Int, x: Float, y: Float, stemUp: Boolean) {
        heads += Head(noteId, x, y, stemUp)
    }

    fun startAt(x: Float) {
        measureX += x
    }

    /**
     * Registers the tick-to-x points of a measure: [columnTicks] with their [xs], followed by the closing
     * barline, which is the last element of [xs].
     */
    fun addMeasureMap(startTick: Int, endTick: Int, columnTicks: IntArray, xs: FloatArray, contentStart: Float) {
        if (measureX.size == 1) {
            contentStartX = contentStart
            this.startTick = startTick
        }
        if (columnTicks.first() > startTick) {
            pointTicks += startTick
            pointX += contentStart + MeasurePlan.PAD_START
        }
        for (i in columnTicks.indices) {
            pointTicks += columnTicks[i]
            pointX += xs[i]
        }
        measureX += xs.last()
        this.endTick = endTick
    }

    fun build(width: Float): EngravedSystem {
        val top = minOf(minY, -HANDLE_ROOM)
        val bottom = maxOf(maxY, Staff.BOTTOM) + BOTTOM_MARGIN
        val shift = -top
        val sortedGlyphs = glyphs.sortedBy { it.x }
        val sortedLines = lines.sortedBy { it.x1 }
        val sortedTies = ties.sortedBy { it.x1 }
        val sortedHeads = heads.sortedBy { it.noteId }
        return EngravedSystem(
            firstMeasure = firstMeasure,
            endMeasure = firstMeasure + measureX.size - 1,
            startTick = startTick,
            endTick = endTick,
            width = width,
            height = bottom - top,
            trebleTop = Staff.TREBLE_TOP + shift,
            bassTop = Staff.BASS_TOP + shift,
            measureX = measureX.toFloatArray(),
            glyphs = Glyphs(
                chars = CharArray(sortedGlyphs.size) { sortedGlyphs[it].char },
                x = FloatArray(sortedGlyphs.size) { sortedGlyphs[it].x },
                y = FloatArray(sortedGlyphs.size) { sortedGlyphs[it].y + shift },
                scale = FloatArray(sortedGlyphs.size) { sortedGlyphs[it].scale },
                noteId = IntArray(sortedGlyphs.size) { sortedGlyphs[it].noteId },
                hand = IntArray(sortedGlyphs.size) { sortedGlyphs[it].hand },
            ),
            lines = Segments(
                x1 = FloatArray(sortedLines.size) { sortedLines[it].x1 },
                y1 = FloatArray(sortedLines.size) { sortedLines[it].y1 + shift },
                x2 = FloatArray(sortedLines.size) { sortedLines[it].x2 },
                y2 = FloatArray(sortedLines.size) { sortedLines[it].y2 + shift },
                thickness = FloatArray(sortedLines.size) { sortedLines[it].thickness },
                hand = IntArray(sortedLines.size) { sortedLines[it].hand },
            ),
            ties = Ties(
                x1 = FloatArray(sortedTies.size) { sortedTies[it].x1 },
                x2 = FloatArray(sortedTies.size) { sortedTies[it].x2 },
                y = FloatArray(sortedTies.size) { sortedTies[it].y + shift },
                bulge = FloatArray(sortedTies.size) { sortedTies[it].bulge },
                hand = IntArray(sortedTies.size) { sortedTies[it].hand },
            ),
            noteIds = IntArray(sortedHeads.size) { sortedHeads[it].noteId },
            noteX = FloatArray(sortedHeads.size) { sortedHeads[it].x },
            noteY = FloatArray(sortedHeads.size) { sortedHeads[it].y + shift },
            pointTicks = (pointTicks + endTick).toIntArray(),
            pointX = (pointX + measureX.last()).toFloatArray(),
        )
    }

    private fun includeY(y: Float) {
        minY = minOf(minY, y)
        maxY = maxOf(maxY, y)
    }

    private companion object {
        /** Room above the top staff line for the measure number and the loop handles. */
        const val HANDLE_ROOM = 5.5f
        const val BOTTOM_MARGIN = 1.5f
        const val GLYPH_Y_PADDING = 1f
    }
}
