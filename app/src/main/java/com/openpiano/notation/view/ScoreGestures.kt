package com.openpiano.notation.view

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.dp
import com.openpiano.notation.layout.EngravedSystem
import com.openpiano.notation.render.LoopHandles
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A pointer position expressed in the staff-space coordinates of the system under (or nearest to) it. */
internal class ScoreHit(val system: EngravedSystem, val x: Float, val y: Float)

private enum class LoopHandle { START, END }

private val HANDLE_HIT_RADIUS = 28.dp

/**
 * Handles taps, loop handle drags and (when [onPinch] is set) pinch zoom for a score view. Gestures are
 * watched in the initial pass so that a grabbed handle or a pinch stops the content underneath from scrolling.
 *
 * [hitTest] maps a position in this layer to the system under it, [pixelsPerSpace] gives the on-screen scale.
 */
@Composable
internal fun ScoreGestureLayer(
    hitTest: (Offset) -> ScoreHit?,
    pixelsPerSpace: () -> Float,
    loopMeasures: IntRange?,
    onLoopMeasuresChange: (IntRange) -> Unit,
    onMeasureTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onPinch: ((Float) -> Unit)? = null,
    onPinchEnd: () -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    val currentHitTest by rememberUpdatedState(hitTest)
    val currentPixelsPerSpace by rememberUpdatedState(pixelsPerSpace)
    val currentLoop by rememberUpdatedState(loopMeasures)
    val currentOnLoopChange by rememberUpdatedState(onLoopMeasuresChange)
    val currentOnTap by rememberUpdatedState(onMeasureTap)
    val currentOnPinch by rememberUpdatedState(onPinch)
    val currentOnPinchEnd by rememberUpdatedState(onPinchEnd)

    Box(
        modifier.pointerInput(Unit) {
            val hitRadius = HANDLE_HIT_RADIUS.toPx()

            suspend fun AwaitPointerEventScope.dragHandle(handle: LoopHandle) {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val range = currentLoop ?: break
                    val target = currentHitTest(event.changes.first().position)
                    if (target != null) {
                        val barline = target.system.barlineAtX(target.x)
                        val moved = when (handle) {
                            LoopHandle.START -> min(barline, range.last)..range.last
                            LoopHandle.END -> range.first..max(barline - 1, range.first)
                        }
                        if (moved != range) currentOnLoopChange(moved)
                    }
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }

            suspend fun AwaitPointerEventScope.tapOrPinch(down: PointerInputChange) {
                var moved = false
                var pinched = false
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pinch = currentOnPinch
                    if (pinch != null && event.changes.count { it.pressed } > 1) {
                        pinched = true
                        val zoom = event.calculateZoom()
                        if (zoom != 1f) pinch(zoom)
                        event.changes.filter { it.positionChanged() }.forEach { it.consume() }
                    } else if (event.changes.any { (it.position - down.position).getDistance() > viewConfiguration.touchSlop }) {
                        moved = true
                    }
                } while (event.changes.any { it.pressed })
                when {
                    pinched -> currentOnPinchEnd()
                    !moved -> currentHitTest(down.position)
                        ?.takeIf { it.x <= it.system.measureX.last() }
                        ?.let { currentOnTap(it.system.measureAtX(it.x)) }
                }
            }

            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val handle = currentLoop?.let { loop ->
                    currentHitTest(down.position)?.let { handleAt(it, loop, hitRadius / currentPixelsPerSpace()) }
                }
                if (handle != null) {
                    down.consume()
                    dragHandle(handle)
                } else {
                    tapOrPinch(down)
                }
            }
        },
        content = content,
    )
}

private fun handleAt(hit: ScoreHit, loop: IntRange, radiusInSpaces: Float): LoopHandle? {
    if (abs(hit.y - LoopHandles.centreY(hit.system)) > radiusInSpaces) return null
    return when {
        abs(hit.x - LoopHandles.startX(hit.system, loop)) <= radiusInSpaces -> LoopHandle.START
        abs(hit.x - LoopHandles.endX(hit.system, loop)) <= radiusInSpaces -> LoopHandle.END
        else -> null
    }
}
