package com.openpiano.notation.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.HandSelection
import com.openpiano.notation.layout.EngravedSystem
import com.openpiano.notation.layout.NotationMetrics
import com.openpiano.notation.layout.lowerBound
import kotlin.math.max
import kotlin.math.min

private const val INK = 0xFF1C1B1F.toInt()
private const val INK_DIMMED = 0x471C1B1F
private const val CORRECT = 0xFF1B7F3A.toInt()
private const val CORRECT_DIMMED = 0x471B7F3A
private const val WRONG = 0xFFC62828.toInt()
private const val WRONG_DIMMED = 0x47C62828
private const val ACCENT = 0xFF3B5BA9.toInt()
private const val LOOP_TINT = 0x243B5BA9
private const val CURSOR = 0x80E8590C.toInt()

private const val HANDLE_STEM_THICKNESS = 0.2f
private const val CURSOR_WIDTH = 0.5f
private const val MIN_STROKE_PX = 1f

/**
 * Draws [EngravedSystem]s with a Bravura [Typeface]. All state lives in preallocated paints and one path, so
 * drawing allocates nothing. Not thread-safe; use it from the draw phase only.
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

    // Indexed by NoteColor.ordinal.
    private val activeColors = intArrayOf(INK, CORRECT, WRONG)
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
        loop: IntRange?,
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
        if (loop != null) drawLoopHandles(canvas, system, pixelsPerSpace, loop)
    }

    fun drawCursor(canvas: Canvas, system: EngravedSystem, pixelsPerSpace: Float, tick: Double) {
        val x = system.xAtTick(tick) * pixelsPerSpace
        val halfWidth = max(CURSOR_WIDTH * pixelsPerSpace, 3f) / 2
        fillPaint.color = CURSOR
        canvas.drawRect(x - halfWidth, 0f, x + halfWidth, system.height * pixelsPerSpace, fillPaint)
    }

    private fun isActive(hand: Int, activeMask: Int): Boolean = hand < 0 || (activeMask shr hand) and 1 != 0

    private fun drawLoopTint(canvas: Canvas, system: EngravedSystem, px: Float, loop: IntRange) {
        val first = max(loop.first, system.firstMeasure)
        val last = min(loop.last, system.endMeasure - 1)
        if (first > last) return
        fillPaint.color = LOOP_TINT
        canvas.drawRect(
            system.measureX[first - system.firstMeasure] * px, 0f,
            system.measureX[last - system.firstMeasure + 1] * px, system.height * px, fillPaint,
        )
    }

    private fun drawStaffLines(canvas: Canvas, system: EngravedSystem, px: Float, left: Float, right: Float) {
        strokePaint.color = INK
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

    private fun drawLoopHandles(canvas: Canvas, system: EngravedSystem, px: Float, loop: IntRange) {
        drawHandle(canvas, system, px, LoopHandles.startX(system, loop))
        drawHandle(canvas, system, px, LoopHandles.endX(system, loop))
    }

    private fun drawHandle(canvas: Canvas, system: EngravedSystem, px: Float, x: Float) {
        if (x.isNaN()) return
        val centreY = LoopHandles.centreY(system)
        strokePaint.color = ACCENT
        strokePaint.strokeWidth = HANDLE_STEM_THICKNESS * px
        canvas.drawLine(x * px, centreY * px, x * px, system.trebleTop * px, strokePaint)
        fillPaint.color = ACCENT
        canvas.drawCircle(x * px, centreY * px, LoopHandles.RADIUS * px, fillPaint)
    }
}
