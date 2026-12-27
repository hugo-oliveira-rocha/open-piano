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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.openpiano.domain.model.LoopRange
import com.openpiano.notation.layout.EngravedSystem
import com.openpiano.notation.render.LoopHandles
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A pointer position expressed in the staff-space coordinates of the system under (or nearest to) it. */
internal class ScoreHit(val system: EngravedSystem, val x: Float, val y: Float)

private enum class LoopHandle { START, END }

private val HANDLE_HIT_RADIUS = 28.dp

/** The onset of [onsets] (sorted, distinct ticks) in [system] that is drawn nearest to [x], or null if it has none. */
internal fun nearestOnset(system: EngravedSystem, onsets: IntArray, x: Float): Int? {
    var nearest: Int? = null
    var distance = Float.POSITIVE_INFINITY
    for (tick in onsets) {
        if (tick < system.startTick) continue
        if (tick >= system.endTick) break
        val away = abs(system.xAtTick(tick.toDouble()) - x)
        if (away < distance) {
            nearest = tick
            distance = away
        }
    }
    return nearest
}

/**
 * Handles taps, loop handle drags, note selection and (when [onPinch] is set) pinch zoom for a score view. Gestures
 * are watched in the initial pass so that a grabbed handle, a selection or a pinch stops the content underneath from
 * scrolling.
 *
 * With [canSelectNotes], a long press and drag selects a segment from one of the [onsets] to another.
 *
 * [hitTest] maps a position in this layer to the system under it, [pixelsPerSpace] gives the on-screen scale.
 */
@Composable
internal fun ScoreGestureLayer(
    hitTest: (Offset) -> ScoreHit?,
    pixelsPerSpace: () -> Float,
    loop: LoopRange?,
    onLoopChange: (LoopRange) -> Unit,
    onsets: IntArray,
    canSelectNotes: Boolean,
    onMeasureTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onPinch: ((Float) -> Unit)? = null,
    onPinchEnd: () -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    val currentHitTest by rememberUpdatedState(hitTest)
    val currentPixelsPerSpace by rememberUpdatedState(pixelsPerSpace)
    val currentLoop by rememberUpdatedState(loop)
    val currentOnLoopChange by rememberUpdatedState(onLoopChange)
    val currentOnsets by rememberUpdatedState(onsets)
    val currentCanSelect by rememberUpdatedState(canSelectNotes)
    val currentHaptic by rememberUpdatedState(LocalHapticFeedback.current)
    val currentOnTap by rememberUpdatedState(onMeasureTap)
    val currentOnPinch by rememberUpdatedState(onPinch)
    val currentOnPinchEnd by rememberUpdatedState(onPinchEnd)

    Box(
        modifier.pointerInput(Unit) {
            val hitRadius = HANDLE_HIT_RADIUS.toPx()

            fun onsetAt(position: Offset): Int? =
                currentHitTest(position)?.let { nearestOnset(it.system, currentOnsets, it.x) }

            suspend fun AwaitPointerEventScope.dragHandle(handle: LoopHandle) {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val range = currentLoop ?: break
                    val position = event.changes.first().position
                    val moved = when (range) {
                        is LoopRange.Measures -> currentHitTest(position)?.let { target ->
                            val barline = target.system.barlineAtX(target.x)
                            val measures = range.measures
                            LoopRange.Measures(
                                when (handle) {
                                    LoopHandle.START -> min(barline, measures.last)..measures.last
                                    LoopHandle.END -> measures.first..max(barline - 1, measures.first)
                                },
                            )
                        }
                        is LoopRange.Notes -> onsetAt(position)?.let { onset ->
                            when (handle) {
                                LoopHandle.START -> range.copy(firstTick = min(onset, range.lastTick))
                                LoopHandle.END -> range.copy(lastTick = max(onset, range.firstTick))
                            }
                        }
                    }
                    if (moved != null && moved != range) currentOnLoopChange(moved)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }

            /** Selects from the chord at [anchor] to the one under the finger, until every pointer is up. */
            suspend fun AwaitPointerEventScope.dragSelection(pointer: PointerInputChange, anchor: Int) {
                var selected = LoopRange.Notes(anchor, anchor)
                currentOnLoopChange(selected)
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.firstOrNull { it.id == pointer.id }?.let { change ->
                        onsetAt(change.position)?.let { onset ->
                            val range = LoopRange.Notes(min(anchor, onset), max(anchor, onset))
                            if (range != selected) {
                                selected = range
                                currentOnLoopChange(range)
                            }
                        }
                    }
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }

            suspend fun AwaitPointerEventScope.tapOrPinch(down: PointerInputChange) {
                var moved = false
                var pinched = false
                var pressed = true

                fun track(event: PointerEvent) {
                    val pinch = currentOnPinch
                    if (pinch != null && event.changes.count { it.pressed } > 1) {
                        pinched = true
                        val zoom = event.calculateZoom()
                        if (zoom != 1f) pinch(zoom)
                        event.changes.filter { it.positionChanged() }.forEach { it.consume() }
                    } else if (event.changes.any { (it.position - down.position).getDistance() > viewConfiguration.touchSlop }) {
                        moved = true
                    }
                    pressed = event.changes.any { it.pressed }
                }

                if (currentCanSelect) {
                    // One deadline for the whole hold, so that the jitter of a resting finger does not restart it.
                    val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            track(event)
                        } while (pressed && !moved && event.changes.count { it.pressed } == 1)
                    }
                    val anchor = if (ended == null) onsetAt(down.position) else null
                    if (anchor != null) {
                        currentHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        dragSelection(down, anchor)
                        return
                    }
                }
                while (pressed) track(awaitPointerEvent(PointerEventPass.Initial))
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

/** The nearer handle within reach, as both are on a short segment. */
private fun handleAt(hit: ScoreHit, loop: LoopRange, radiusInSpaces: Float): LoopHandle? {
    if (abs(hit.y - LoopHandles.centreY(hit.system)) > radiusInSpaces) return null
    // NaN, for a handle that is not in this system, fails every comparison.
    val toStart = abs(hit.x - LoopHandles.startX(hit.system, loop))
    val toEnd = abs(hit.x - LoopHandles.endX(hit.system, loop))
    return when {
        toStart <= radiusInSpaces && !(toEnd < toStart) -> LoopHandle.START
        toEnd <= radiusInSpaces -> LoopHandle.END
        else -> null
    }
}
