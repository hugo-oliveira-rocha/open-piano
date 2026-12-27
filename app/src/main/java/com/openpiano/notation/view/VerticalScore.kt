package com.openpiano.notation.view

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.LoopRange
import com.openpiano.notation.render.NoteColorState
import com.openpiano.notation.render.ScorePainter
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Continuous vertical scrolling. [liveDpPerSpace] follows the pinch gesture; the content is scaled from the
 * scale it was engraved at to that value with a graphics layer, so zooming needs no recomposition. The last system
 * can be scrolled [bottomInset] clear of the bottom; a pinch scales that too, until the re-engraving at its end.
 */
@Composable
internal fun VerticalScore(
    engraving: Engraving,
    liveDpPerSpace: () -> Float,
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
    onPinch: (Float) -> Unit,
    onPinchEnd: () -> Unit,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    val engraved = engraving.score
    val engravedPixelsPerSpace = engraving.dpPerSpace * LocalDensity.current.density
    val listState = rememberLazyListState()
    val layerScale = { liveDpPerSpace() / engraving.dpPerSpace }

    LaunchedEffect(followCursor, engraved) {
        if (!followCursor) return@LaunchedEffect
        snapshotFlow { engraved.systemIndexForTick(cursorTick()) }
            .distinctUntilChanged()
            .collect { if (!listState.isFullyVisible(it)) listState.animateScrollToItem(it) }
    }

    ScoreGestureLayer(
        hitTest = { position ->
            val scale = layerScale()
            val items = listState.layoutInfo.visibleItemsInfo
            val y = position.y / scale
            val item = items.firstOrNull { y < it.offset + it.size } ?: items.lastOrNull()
            item?.let {
                ScoreHit(
                    system = engraved.systems[it.index],
                    x = position.x / scale / engravedPixelsPerSpace,
                    y = (y - it.offset) / engravedPixelsPerSpace,
                )
            }
        },
        pixelsPerSpace = { engravedPixelsPerSpace * layerScale() },
        loop = loop,
        onLoopChange = onLoopChange,
        onsets = onsets,
        canSelectNotes = canSelectNotes,
        onMeasureTap = onMeasureTap,
        modifier = modifier.fillMaxSize(),
        onPinch = onPinch,
        onPinchEnd = onPinchEnd,
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottomInset),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = layerScale()
                    scaleY = layerScale()
                    transformOrigin = TransformOrigin(0f, 0f)
                },
        ) {
            items(engraved.systems.size) { index ->
                SystemView(engraved, index, engravedPixelsPerSpace, painter, noteColors, activeHands, loop, cursorTick)
            }
        }
    }
}

private fun LazyListState.isFullyVisible(index: Int): Boolean {
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return false
    // The bottom padding is where something floats over the list, so a system in it is not visible.
    val end = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
    return item.offset >= layoutInfo.viewportStartOffset && item.offset + item.size <= end
}
