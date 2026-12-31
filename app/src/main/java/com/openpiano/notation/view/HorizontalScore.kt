package com.openpiano.notation.view

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.LoopRange
import com.openpiano.notation.layout.EngravedSystem
import com.openpiano.notation.render.NoteColorState
import com.openpiano.notation.render.ScorePainter

/** While following, the cursor stays at this fraction of the viewport width. */
private const val CURSOR_ANCHOR = 0.3f

/**
 * Largest scale of the ribbon. The staff is scaled to the viewport height, which on a portrait phone would be
 * far too large (about one beat on screen), so this keeps it at a comfortable reading size, a little above the
 * 5.5 dp default of the wrapped modes; the ribbon is centred vertically in the spare height.
 */
private const val MAX_DP_PER_SPACE = 7.5f

/**
 * The whole piece as one ribbon scaled to the viewport height. The scroll position is kept in staff spaces so
 * that it survives a change of scale.
 *
 * The scroll range extends [PAGE_MARGIN] beyond both ends of the ribbon, so that the first and last barline, where
 * the handles of a measure loop sit, and the notes next to them, where those of a segment sit, can be scrolled clear of
 * the system back gesture zones at the screen edges.
 */
@Composable
internal fun HorizontalScore(
    system: EngravedSystem,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    painter: ScorePainter,
    noteColors: NoteColorState,
    cursorTick: () -> Double,
    followCursor: Boolean,
    activeHands: HandSelection,
    loop: LoopRange?,
    onLoopChange: (LoopRange) -> Unit,
    onsets: IntArray,
    canSelectNotes: Boolean,
    onMeasureTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pixelsPerSpace = minOf(viewportHeightPx / system.height, MAX_DP_PER_SPACE * LocalDensity.current.density)
    val top = (viewportHeightPx - system.height * pixelsPerSpace) / 2
    val minScroll = -PAGE_MARGIN.value * LocalDensity.current.density / pixelsPerSpace
    val maxScroll = (system.width - viewportWidthPx / pixelsPerSpace - minScroll).coerceAtLeast(minScroll)
    var scroll by rememberSaveable { mutableFloatStateOf(0f) }

    if (followCursor) {
        // The scroll is written from the frame callback so that it lands before this frame is drawn.
        LaunchedEffect(system, pixelsPerSpace, minScroll, maxScroll) {
            while (true) {
                withFrameNanos {
                    scroll = (system.xAtTick(cursorTick()) - CURSOR_ANCHOR * viewportWidthPx / pixelsPerSpace).coerceIn(minScroll, maxScroll)
                }
            }
        }
    }
    val scrollState = rememberScrollableState { delta ->
        val before = scroll
        scroll = (before - delta / pixelsPerSpace).coerceIn(minScroll, maxScroll)
        (before - scroll) * pixelsPerSpace
    }

    ScoreGestureLayer(
        hitTest = { position -> ScoreHit(system, position.x / pixelsPerSpace + scroll, (position.y - top) / pixelsPerSpace) },
        pixelsPerSpace = { pixelsPerSpace },
        loop = loop,
        onLoopChange = onLoopChange,
        onsets = onsets,
        canSelectNotes = canSelectNotes,
        onMeasureTap = onMeasureTap,
        modifier = modifier
            .fillMaxSize()
            .scrollable(scrollState, Orientation.Horizontal, enabled = !followCursor),
    ) {
        Spacer(
            Modifier
                .fillMaxSize()
                .graphicsLayer()
                .drawBehind {
                    translate(-scroll * pixelsPerSpace, top) {
                        drawIntoCanvas { painter.drawCursor(it.nativeCanvas, system, pixelsPerSpace, cursorTick()) }
                    }
                },
        )
        Spacer(
            Modifier
                .fillMaxSize()
                .graphicsLayer()
                .drawBehind {
                    val left = scroll * pixelsPerSpace
                    translate(-left, top) {
                        drawIntoCanvas {
                            painter.drawSystem(it.nativeCanvas, system, pixelsPerSpace, left, left + size.width, activeHands, noteColors, loop)
                        }
                    }
                },
        )
    }
}
