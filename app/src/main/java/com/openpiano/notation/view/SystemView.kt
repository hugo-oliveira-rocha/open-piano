package com.openpiano.notation.view

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.LoopRange
import com.openpiano.notation.layout.EngravedScore
import com.openpiano.notation.render.NoteColorState
import com.openpiano.notation.render.ScorePainter

/**
 * One system drawn at [pixelsPerSpace]. The cursor and the notation sit in separate layers, the cursor below so
 * that the notes stay on top of it, and a cursor that moves every frame never re-records the notation.
 */
@Composable
internal fun SystemView(
    engraved: EngravedScore,
    systemIndex: Int,
    pixelsPerSpace: Float,
    painter: ScorePainter,
    noteColors: NoteColorState,
    activeHands: HandSelection,
    loop: LoopRange?,
    cursorTick: () -> Double,
    modifier: Modifier = Modifier,
) {
    val system = engraved.systems[systemIndex]
    val size = with(LocalDensity.current) {
        DpSize((system.width * pixelsPerSpace).toDp(), (system.height * pixelsPerSpace).toDp())
    }
    Box(modifier.size(size)) {
        Spacer(
            Modifier
                .fillMaxSize()
                .graphicsLayer()
                .drawBehind {
                    val tick = cursorTick()
                    if (engraved.systemIndexForTick(tick) == systemIndex) {
                        drawIntoCanvas { painter.drawCursor(it.nativeCanvas, system, pixelsPerSpace, tick) }
                    }
                },
        )
        Spacer(
            Modifier
                .fillMaxSize()
                .graphicsLayer()
                .drawBehind {
                    drawIntoCanvas {
                        painter.drawSystem(it.nativeCanvas, system, pixelsPerSpace, 0f, this.size.width, activeHands, noteColors, loop)
                    }
                },
        )
    }
}
