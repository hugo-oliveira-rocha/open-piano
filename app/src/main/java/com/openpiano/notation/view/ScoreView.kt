package com.openpiano.notation.view

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.openpiano.R
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.LoopRange
import com.openpiano.domain.model.Score
import com.openpiano.notation.layout.EngravedScore
import com.openpiano.notation.layout.Engraver
import com.openpiano.notation.layout.ScoreLayout
import com.openpiano.notation.render.NoteColorState
import com.openpiano.notation.render.ScorePainter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class ScoreViewMode { VERTICAL, HORIZONTAL, PAGED }

/** The score is always dark on light, whatever the app theme. */
internal val SCORE_PAPER = Color(0xFFFDFCFA)

private const val DEFAULT_DP_PER_SPACE = 8f
private const val MIN_DP_PER_SPACE = 4f
private const val MAX_DP_PER_SPACE = 16f

/**
 * Side margin of the score, so that the loop handles, which sit on barlines or just outside the outer notes of a
 * segment, stay clear of the system back gesture: their edges are at least this far from either side of the screen
 * (a staff starts two staff spaces right of its left padding edge) and their grips point into the range.
 *
 * The wrapped layouts are engraved for the width inside the margin and placed inside a padding, so the gesture
 * layer's local coordinates already exclude the margin and no hit test needs to know about it; that also holds
 * while pinching, because the zoom graphics layer scales around the top left corner of the padded area.
 * [systemGestureExclusion] is only a second line of defence, as Android honours a limited exclusion height per edge.
 * [ScoreViewMode.HORIZONTAL] scrolls instead, see [HorizontalScore].
 */
internal val PAGE_MARGIN = 32.dp

/** An engraved score together with the scale (dp per staff space) it was engraved for. */
internal class Engraving(val score: EngravedScore, val dpPerSpace: Float)

/**
 * Makes [CursorClock.observe] callers redraw on every frame; only runs while the cursor is being followed,
 * because a cursor that is moved by a clock has no state of its own to invalidate drawing.
 */
private class CursorClock {
    private val frame = mutableLongStateOf(0L)

    suspend fun run(): Nothing {
        while (true) withFrameNanos { frame.longValue = it }
    }

    fun observe(): Long = frame.longValue
}

/**
 * Engraved sheet music with a cursor, loop markers and note feedback colours. With [canSelectNotes], a long press and
 * drag selects a segment of notes of the [activeHands] as the loop.
 *
 * [cursorTick] is read in the draw phase and must not cause recomposition. It should read snapshot state, or
 * [followCursor] must be true for as long as it changes, because that is when the view redraws every frame.
 *
 * [turnPagesAhead] only affects [ScoreViewMode.PAGED] while following: true turns to the next page as soon as the
 * cursor enters the last measure of the current one, which suits in-tempo playing where the player reads ahead;
 * false shows the page that contains the cursor, which suits wait-for-note practice where the player is still
 * looking for the notes under the cursor.
 *
 * [bottomInset] is the height covered at the bottom by something floating over the score: the paper runs under it,
 * but the content can be scrolled, or is paged and scaled, to stay clear of it.
 */
@Composable
fun ScoreView(
    score: Score,
    mode: ScoreViewMode,
    noteColors: NoteColorState,
    cursorTick: () -> Double,
    followCursor: Boolean,
    turnPagesAhead: Boolean,
    activeHands: HandSelection,
    loop: LoopRange?,
    onLoopChange: (LoopRange) -> Unit,
    onMeasureTap: (measureIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
    canSelectNotes: Boolean = false,
    bottomInset: Dp = 0.dp,
) {
    val resources = LocalResources.current
    val painter = remember(resources) { ScorePainter(resources.getFont(R.font.bravura)) }
    val clock = remember { CursorClock() }
    val currentCursorTick by rememberUpdatedState(cursorTick)
    val readCursor = remember {
        {
            clock.observe()
            currentCursorTick()
        }
    }
    LaunchedEffect(followCursor) { if (followCursor) clock.run() }
    // Where a selection may start and end; a tied continuation is not struck, so it is no onset.
    val onsets = remember(score, activeHands) {
        score.notes.filter { !it.tieStop && activeHands.includes(it.hand) }.map { it.startTick }.distinct().toIntArray()
    }

    // Pinch changes [zoom] live; the score is re-engraved for [engravedZoom] once the gesture ends.
    var zoom by rememberSaveable { mutableFloatStateOf(DEFAULT_DP_PER_SPACE) }
    var engravedZoom by rememberSaveable { mutableFloatStateOf(DEFAULT_DP_PER_SPACE) }

    BoxWithConstraints(modifier.background(SCORE_PAPER).clipToBounds().systemGestureExclusion()) {
        val density = LocalDensity.current.density
        val widthPx = constraints.maxWidth
        // At least a pixel, as the layouts divide by it and an inset may exceed a very low window.
        val heightPx = (constraints.maxHeight - (bottomInset.value * density).toInt()).coerceAtLeast(1)
        val layout = if (mode == ScoreViewMode.HORIZONTAL) ScoreLayout.SINGLE_LINE else ScoreLayout.WRAPPED
        val marginPx = PAGE_MARGIN.value * density
        val widthInSpaces = if (layout == ScoreLayout.WRAPPED) (widthPx - 2 * marginPx) / (engravedZoom * density) else 0f
        val engraving by rememberEngraving(score, layout, widthInSpaces, engravedZoom)

        val current = engraving
        if (current == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp))
        } else if (current.score.systems.isNotEmpty()) {
            when (mode) {
                ScoreViewMode.VERTICAL -> VerticalScore(
                    engraving = current,
                    liveDpPerSpace = { zoom },
                    painter = painter,
                    noteColors = noteColors,
                    cursorTick = readCursor,
                    followCursor = followCursor,
                    activeHands = activeHands,
                    loop = loop,
                    onLoopChange = onLoopChange,
                    onsets = onsets,
                    canSelectNotes = canSelectNotes,
                    onMeasureTap = onMeasureTap,
                    onPinch = { factor -> zoom = (zoom * factor).coerceIn(MIN_DP_PER_SPACE, MAX_DP_PER_SPACE) },
                    onPinchEnd = { engravedZoom = zoom },
                    bottomInset = bottomInset,
                    modifier = Modifier.padding(horizontal = PAGE_MARGIN),
                )
                ScoreViewMode.HORIZONTAL -> HorizontalScore(
                    system = current.score.systems.single(),
                    viewportWidthPx = widthPx,
                    viewportHeightPx = heightPx,
                    painter = painter,
                    noteColors = noteColors,
                    cursorTick = readCursor,
                    followCursor = followCursor,
                    activeHands = activeHands,
                    loop = loop,
                    onLoopChange = onLoopChange,
                    onsets = onsets,
                    canSelectNotes = canSelectNotes,
                    onMeasureTap = onMeasureTap,
                )
                ScoreViewMode.PAGED -> PagedScore(
                    score = score,
                    engraving = current,
                    viewportHeightPx = heightPx,
                    painter = painter,
                    noteColors = noteColors,
                    cursorTick = readCursor,
                    followCursor = followCursor,
                    turnPagesAhead = turnPagesAhead,
                    activeHands = activeHands,
                    loop = loop,
                    onLoopChange = onLoopChange,
                    onsets = onsets,
                    canSelectNotes = canSelectNotes,
                    onMeasureTap = onMeasureTap,
                    modifier = Modifier.padding(horizontal = PAGE_MARGIN),
                )
            }
        }
    }
}

/**
 * Engraves off the main thread. The previous result stays up while a new one is computed (e.g. after a zoom),
 * but a different score or layout starts from nothing so that stale notes never meet a new colour state.
 */
@Composable
private fun rememberEngraving(score: Score, layout: ScoreLayout, widthInSpaces: Float, dpPerSpace: Float): State<Engraving?> {
    val engraving = remember(score, layout) { mutableStateOf<Engraving?>(null) }
    LaunchedEffect(score, layout, widthInSpaces, dpPerSpace) {
        val engraved = withContext(Dispatchers.Default) { Engraver.engrave(score, layout, widthInSpaces) }
        engraving.value = Engraving(engraved, dpPerSpace)
    }
    return engraving
}
