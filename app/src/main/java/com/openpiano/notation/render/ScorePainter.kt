package com.openpiano.notation.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.LoopRange
import com.openpiano.notation.layout.EngravedSystem
import com.openpiano.notation.layout.FIRST_LEDGER_ABOVE
import com.openpiano.notation.layout.FIRST_LEDGER_BELOW
import com.openpiano.notation.layout.LEDGER_OVERHANG
import com.openpiano.notation.layout.LEDGER_THICKNESS
import com.openpiano.notation.layout.Metrics
import com.openpiano.notation.layout.NotationMetrics
import com.openpiano.notation.layout.Smufl
import com.openpiano.notation.layout.lowerBound
import kotlin.math.max
import kotlin.math.min

private const val INK = 0xFF1C1B1F.toInt()
private const val INK_DIMMED = 0x471C1B1F
private const val STAFF_INK = 0xFF84828A.toInt() // softer than the notes on it, still clear as a hairline
internal const val CORRECT_INK = 0xFF1B7F3A.toInt() // also the colour of a correctly pressed on-screen key
private const val CORRECT_DIMMED = 0x471B7F3A
internal const val WRONG_INK = 0xFFC62828.toInt()
private const val WRONG_DIMMED = 0x47C62828
private const val ACCENT = 0xFF3B5BA9.toInt()
private const val LOOP_TINT = 0x183B5BA9
private const val CURSOR = 0x99FFB454.toInt() // amber, so that it is never taken for the red of a wrong note

// In staff spaces.
private const val CURSOR_WIDTH = 1.8f
private const val CURSOR_CORNER = 0.6f
private const val LOOP_CORNER = 0.6f
private const val LOOP_EDGE_THICKNESS = 0.25f
private const val LOOP_EDGE_INSET = 0.25f // keeps the edge line inside the rounded corners of the tint
private const val GRIP_WIDTH = 1.1f // below half a one-note segment, so that its two grips stay apart
private const val GRIP_HEIGHT = 2.4f
private const val GRIP_CORNER = 0.6f

private const val MIN_CURSOR_WIDTH_PX = 3f
private const val MIN_STROKE_PX = 1f
private const val BLACK_NOTEHEAD_VALUE = 2 // a quarter

/**
 * Draws [EngravedSystem]s with a Bravura [Typeface]. All state lives in preallocated objects, so drawing allocates
 * nothing. Not thread-safe; use it from the draw phase only.
 */
internal class ScorePainter(typeface: Typeface) {
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        isSubpixelText = true
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val corners = FloatArray(8) // x and y radius per corner: top left, top right, bottom right, bottom left
    private val glyphChar = CharArray(1)

    // Indexed by NoteColor.ordinal.
    private val activeColors = intArrayOf(INK, CORRECT_INK, WRONG_INK)
    private val dimmedColors = intArrayOf(INK_DIMMED, CORRECT_DIMMED, WRONG_DIMMED)

    /**
     * Draws the part of [system] between [clipLeft] and [clipRight] (pixels from the system's left edge) at
     * [pixelsPerSpace]. Notation of hands outside [activeHands] is dimmed.
     */
    fun drawSystem(
        canvas: Canvas,
        system: EngravedSystem,
        pixelsPerSpace: Float,
        clipLeft: Float,
        clipRight: Float,
        activeHands: HandSelection,
        noteColors: NoteColorState,
        loop: LoopRange?,
    ) {
        noteColors.observeChanges()
        val activeMask = (if (activeHands.includes(Hand.RIGHT)) 1 else 0) or (if (activeHands.includes(Hand.LEFT)) 2 else 0)
        val left = clipLeft / pixelsPerSpace
        val right = clipRight / pixelsPerSpace
        if (loop != null) drawLoopTint(canvas, system, pixelsPerSpace, loop)
        drawStaffLines(canvas, system, pixelsPerSpace, left, right)
        drawSegments(canvas, system, pixelsPerSpace, left, right, activeMask)
        drawTies(canvas, system, pixelsPerSpace, left, right, activeMask)
        drawGlyphs(canvas, system, pixelsPerSpace, left, right, activeMask, noteColors)
        drawWrongPresses(canvas, system, pixelsPerSpace, noteColors)
        if (loop != null) drawLoopEdges(canvas, system, pixelsPerSpace, loop)
    }

    fun drawCursor(canvas: Canvas, system: EngravedSystem, pixelsPerSpace: Float, tick: Double) {
        val x = system.xAtTick(tick) * pixelsPerSpace
        val halfWidth = max(CURSOR_WIDTH * pixelsPerSpace, MIN_CURSOR_WIDTH_PX) / 2
        val corner = CURSOR_CORNER * pixelsPerSpace
        fillPaint.color = CURSOR
        canvas.drawRoundRect(x - halfWidth, 0f, x + halfWidth, system.height * pixelsPerSpace, corner, corner, fillPaint)
    }

    private fun isActive(hand: Int, activeMask: Int): Boolean = hand < 0 || (activeMask shr hand) and 1 != 0

    private fun drawLoopTint(canvas: Canvas, system: EngravedSystem, px: Float, loop: LoopRange) {
        val outside = when (loop) {
            is LoopRange.Measures -> loop.measures.last < system.firstMeasure || loop.measures.first >= system.endMeasure
            is LoopRange.Notes -> loop.lastTick < system.startTick || loop.firstTick >= system.endTick
        }
        if (outside) return
        // NaN is an end that lies in another system, so the tint runs square to this system's own edge.
        val start = LoopHandles.startX(system, loop)
        val end = LoopHandles.endX(system, loop)
        val left = if (start.isNaN()) system.measureX.first() else start
        val right = if (end.isNaN()) system.measureX.last() else end
        val corner = LOOP_CORNER * px
        setCorners(left = if (start.isNaN()) 0f else corner, right = if (end.isNaN()) 0f else corner)
        fillPaint.color = LOOP_TINT
        drawRounded(canvas, left * px, 0f, right * px, system.height * px)
    }

    private fun setCorners(left: Float, right: Float) {
        corners.fill(left)
        corners.fill(right, 2, 6)
    }

    /** Fills a rectangle whose corners were last given to [setCorners]. */
    private fun drawRounded(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float) {
        path.reset()
        path.addRoundRect(left, top, right, bottom, corners, Path.Direction.CW)
        canvas.drawPath(path, fillPaint)
    }

    private fun drawStaffLines(canvas: Canvas, system: EngravedSystem, px: Float, left: Float, right: Float) {
        strokePaint.color = STAFF_INK
        strokePaint.strokeWidth = max(NotationMetrics.STAFF_LINE_THICKNESS * px, MIN_STROKE_PX)
        val startX = max(system.staffLeft, left) * px
        val endX = min(system.width, right) * px
        if (startX >= endX) return
        drawStaff(canvas, system.trebleTop * px, px, startX, endX)
        drawStaff(canvas, system.bassTop * px, px, startX, endX)
    }

    private fun drawStaff(canvas: Canvas, topY: Float, px: Float, startX: Float, endX: Float) {
        for (line in 0 until NotationMetrics.STAFF_LINE_COUNT) {
            canvas.drawLine(startX, topY + line * px, endX, topY + line * px, strokePaint)
        }
    }

    private fun drawSegments(canvas: Canvas, system: EngravedSystem, px: Float, left: Float, right: Float, activeMask: Int) {
        val lines = system.lines
        var i = lines.x1.lowerBound(left - lines.maxSpan)
        while (i < lines.size && lines.x1[i] <= right) {
            strokePaint.color = if (isActive(lines.hand[i], activeMask)) INK else INK_DIMMED
            strokePaint.strokeWidth = max(lines.thickness[i] * px, MIN_STROKE_PX)
            canvas.drawLine(lines.x1[i] * px, lines.y1[i] * px, lines.x2[i] * px, lines.y2[i] * px, strokePaint)
            i++
        }
    }

    private fun drawTies(canvas: Canvas, system: EngravedSystem, px: Float, left: Float, right: Float, activeMask: Int) {
        val ties = system.ties
        var i = ties.x1.lowerBound(left - ties.maxSpan)
        while (i < ties.size && ties.x1[i] <= right) {
            fillPaint.color = if (isActive(ties.hand[i], activeMask)) INK else INK_DIMMED
            val middle = (ties.x1[i] + ties.x2[i]) / 2 * px
            val y = ties.y[i] * px
            // The outer arc peaks at the bulge, the inner one is TIE_THICKNESS closer to the chord. A quadratic
            // curve peaks at half its control point's offset, hence the factor two.
            val sign = if (ties.bulge[i] < 0f) -1f else 1f
            val outer = y + 2 * ties.bulge[i] * px
            val inner = y + 2 * (ties.bulge[i] - sign * NotationMetrics.TIE_THICKNESS) * px
            path.reset()
            path.moveTo(ties.x1[i] * px, y)
            path.quadTo(middle, outer, ties.x2[i] * px, y)
            path.quadTo(middle, inner, ties.x1[i] * px, y)
            path.close()
            canvas.drawPath(path, fillPaint)
            i++
        }
    }

    private fun drawGlyphs(
        canvas: Canvas,
        system: EngravedSystem,
        px: Float,
        left: Float,
        right: Float,
        activeMask: Int,
        noteColors: NoteColorState,
    ) {
        val glyphs = system.glyphs
        var textScale = Float.NaN
        var i = glyphs.x.lowerBound(left - NotationMetrics.MAX_GLYPH_WIDTH)
        while (i < glyphs.size && glyphs.x[i] <= right) {
            if (glyphs.scale[i] != textScale) {
                textScale = glyphs.scale[i]
                glyphPaint.textSize = NotationMetrics.GLYPH_FONT_SIZE * px * textScale
            }
            val colors = if (isActive(glyphs.hand[i], activeMask)) activeColors else dimmedColors
            val noteId = glyphs.noteId[i]
            glyphPaint.color = if (noteId >= 0) colors[noteColors.colorOf(noteId).ordinal] else colors[0]
            canvas.drawText(glyphs.chars, i, 1, glyphs.x[i] * px, glyphs.y[i] * px, glyphPaint)
            i++
        }
    }

    private fun drawWrongPresses(canvas: Canvas, system: EngravedSystem, px: Float, noteColors: NoteColorState) {
        val presses = noteColors.wrongPresses
        if (presses.isEmpty()) return
        glyphPaint.textSize = NotationMetrics.GLYPH_FONT_SIZE * px
        glyphPaint.color = WRONG_INK
        strokePaint.color = WRONG_INK
        strokePaint.strokeWidth = max(LEDGER_THICKNESS * px, MIN_STROKE_PX)
        val width = Metrics.headWidth(BLACK_NOTEHEAD_VALUE)
        for (press in presses) {
            if (press.tick < system.startTick || press.tick >= system.endTick) continue
            val top = if (press.hand == Hand.RIGHT) system.trebleTop else system.bassTop
            val position = system.staffPosition(press.hand, press.spelling, press.tick.toInt())
            val y = (top + 4f - position / 2f) * px
            val headLeft = system.xAtTick(press.tick) - width / 2
            drawGlyph(canvas, Smufl.notehead(BLACK_NOTEHEAD_VALUE), headLeft * px, y)
            press.accidental?.let {
                drawGlyph(canvas, Smufl.accidental(it), (headLeft - Metrics.ACCIDENTAL_GAP - Metrics.ACCIDENTAL_SLOT) * px, y)
            }
            val ledgerLeft = (headLeft - LEDGER_OVERHANG) * px
            val ledgerRight = (headLeft + width + LEDGER_OVERHANG) * px
            for (position in FIRST_LEDGER_BELOW downTo position step 2) {
                drawLedger(canvas, top, position, px, ledgerLeft, ledgerRight)
            }
            for (position in FIRST_LEDGER_ABOVE..position step 2) {
                drawLedger(canvas, top, position, px, ledgerLeft, ledgerRight)
            }
        }
    }

    private fun drawGlyph(canvas: Canvas, char: Char, x: Float, y: Float) {
        glyphChar[0] = char
        canvas.drawText(glyphChar, 0, 1, x, y, glyphPaint)
    }

    private fun drawLedger(canvas: Canvas, top: Float, position: Int, px: Float, left: Float, right: Float) {
        val y = (top + 4f - position / 2f) * px
        canvas.drawLine(left, y, right, y, strokePaint)
    }

    private fun drawLoopEdges(canvas: Canvas, system: EngravedSystem, px: Float, loop: LoopRange) {
        drawEdge(canvas, system, px, LoopHandles.startX(system, loop), inward = 1f)
        drawEdge(canvas, system, px, LoopHandles.endX(system, loop), inward = -1f)
    }

    /**
     * A line at [x] with a grip tab, both on the side of the range ([inward] is 1 to the right, -1 to the left), so
     * that nothing reaches past an edge of the range, where a page could cut it off.
     */
    private fun drawEdge(canvas: Canvas, system: EngravedSystem, px: Float, x: Float, inward: Float) {
        if (x.isNaN()) return
        val edge = x * px
        fillPaint.color = ACCENT

        val thickness = max(LOOP_EDGE_THICKNESS * px, MIN_STROKE_PX)
        val lineEnd = edge + inward * thickness
        val inset = LOOP_EDGE_INSET * px
        val bottom = system.height * px - inset
        val round = thickness / 2
        canvas.drawRoundRect(min(edge, lineEnd), inset, max(edge, lineEnd), bottom, round, round, fillPaint)

        val tip = edge + inward * GRIP_WIDTH * px
        val centreY = LoopHandles.centreY(system) * px
        val halfHeight = GRIP_HEIGHT * px / 2
        val corner = GRIP_CORNER * px
        setCorners(left = if (inward < 0) corner else 0f, right = if (inward > 0) corner else 0f)
        drawRounded(canvas, min(edge, tip), centreY - halfHeight, max(edge, tip), centreY + halfHeight)
    }
}
