package com.openpiano.notation.view

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.LoopRange
import com.openpiano.domain.model.Score
import com.openpiano.notation.layout.EngravedScore
import com.openpiano.notation.render.NoteColorState
import com.openpiano.notation.render.ScorePainter
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/** Systems grouped into pages that each fit the viewport height; swipe, or follow the cursor, to turn the page. */
@Composable
internal fun PagedScore(
    score: Score,
    engraving: Engraving,
    viewportHeightPx: Int,
    painter: ScorePainter,
    noteColors: NoteColorState,
    cursorTick: () -> Double,
    followCursor: Boolean,
    turnPagesAhead: Boolean,
    activeHands: HandSelection,
    loop: LoopRange?,
    onLoopChange: (LoopRange) -> Unit,
    onsets: IntArray,
    canSelectNotes: Boolean,
    onMeasureTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val engraved = engraving.score
    val pixelsPerSpace = engraving.dpPerSpace * LocalDensity.current.density
    val pages = remember(engraved, viewportHeightPx, pixelsPerSpace) { engraved.paginate(viewportHeightPx / pixelsPerSpace) }
    val pagerState = rememberPagerState { pages.size }

    LaunchedEffect(followCursor, turnPagesAhead, engraved, pages) {
        if (!followCursor) return@LaunchedEffect
        snapshotFlow { pageToShow(score, engraved, pages, cursorTick(), turnPagesAhead) }
            .distinctUntilChanged()
            .collectLatest { pagerState.animateScrollToPage(it) }
    }

    ScoreGestureLayer(
        hitTest = { position ->
            pages.getOrNull(pagerState.currentPage)?.let { pageHit(engraved, it, pixelsPerSpace, position) }
        },
        pixelsPerSpace = { pixelsPerSpace },
        loop = loop,
        onLoopChange = onLoopChange,
        onsets = onsets,
        canSelectNotes = canSelectNotes,
        onMeasureTap = onMeasureTap,
        modifier = modifier.fillMaxSize(),
    ) {
        // A page starts at the top, where [pageHit] expects it, not centred in the height that includes the inset.
        HorizontalPager(pagerState, Modifier.fillMaxSize(), verticalAlignment = Alignment.Top) { pageIndex ->
            Column {
                for (systemIndex in pages[pageIndex]) {
                    SystemView(engraved, systemIndex, pixelsPerSpace, painter, noteColors, activeHands, loop, cursorTick)
                }
            }
        }
    }
}

/** Below the last system the position still maps to it, so that drags past the page end keep working. */
private fun pageHit(engraved: EngravedScore, page: IntRange, pixelsPerSpace: Float, position: Offset): ScoreHit {
    var index = page.first
    var top = 0f
    for (candidate in page) {
        index = candidate
        val bottom = top + engraved.systems[candidate].height * pixelsPerSpace
        if (position.y < bottom || candidate == page.last) break
        top = bottom
    }
    return ScoreHit(engraved.systems[index], position.x / pixelsPerSpace, (position.y - top) / pixelsPerSpace)
}

/** The page of the cursor; with [turnAhead], the next one as soon as the cursor is in the last measure of its page. */
internal fun pageToShow(score: Score, engraved: EngravedScore, pages: List<IntRange>, tick: Double, turnAhead: Boolean): Int {
    val measure = score.measureAt(tick.toInt()).index
    val systemIndex = engraved.systemIndexForMeasure(measure)
    val page = pages.indexOfFirst { systemIndex in it }
    val lastMeasureOfPage = engraved.systems[pages[page].last].endMeasure - 1
    return if (turnAhead && measure == lastMeasureOfPage && page < pages.lastIndex) page + 1 else page
}
