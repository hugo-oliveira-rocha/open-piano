package com.openpiano.ui.session

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openpiano.R
import com.openpiano.notation.render.CORRECT_INK
import com.openpiano.notation.render.NoteColor
import com.openpiano.notation.render.WRONG_INK
import com.openpiano.ui.theme.AmberOnDark
import com.openpiano.ui.theme.BrandNavy
import com.openpiano.ui.theme.OpenPianoTheme

private val WHITE_KEY_WIDTH = 44.dp
private val MAX_PIANO_HEIGHT = 160.dp
private const val MAX_SCREEN_FRACTION = 0.27f // leaves a landscape score room for both staves
private val STRIP_HEIGHT = 28.dp
private val STRIP_GAP = 4.dp
private val KEY_GAP = 1.dp
private val KEY_CORNER = 4.dp
private val LABEL_LIFT = 4.dp
private val WINDOW_STROKE = 2.dp
private const val NANOS_PER_MILLI = 1_000_000L

// The keys look like a piano in both themes, and an expected key is the bright amber of the play button and the cursor.
private val WHITE_KEY = Color.White
private val BLACK_KEY = Color(0xFF1C1B1F)
private val PRESSED = Color(0xFF6B7590) // navy grey, visible on both key colours
private val WINDOW_OUTLINE = Color(0xFF3B82F6) // clear on both key colours and unlike an expected key
private val LABEL_STYLE = TextStyle(color = BrandNavy, fontSize = 11.sp)

/**
 * A touch piano: finger-sized keys under a strip of all 88, on which a tap or a drag moves the keys in view. It never
 * scrolls by itself, and opens with [startPitch] in the middle. Several fingers may play at once, and a finger that
 * slides moves from key to key. [onKeyDown] gets the time of the touch in the time base of [System.nanoTime].
 */
@Composable
fun ScreenPiano(
    keys: PianoKeyState,
    startPitch: Int,
    onKeyDown: (pitch: Int, timestampNanos: Long) -> Unit,
    onKeyUp: (pitch: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    /** The position in the middle of the keys in view, which a rotation keeps. */
    val centre = rememberSaveable { mutableFloatStateOf(PianoLayout.centreOf(startPitch)) }
    val screenHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val height = minOf(MAX_PIANO_HEIGHT, screenHeight * MAX_SCREEN_FRACTION)
    Column(
        modifier
            .fillMaxWidth()
            .background(BrandNavy)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        OverviewStrip(keys, centre::floatValue, { centre.floatValue = it }, Modifier.height(STRIP_HEIGHT))
        Keyboard(
            keys,
            centre::floatValue,
            onKeyDown,
            onKeyUp,
            Modifier.padding(top = STRIP_GAP).height((height - STRIP_HEIGHT - STRIP_GAP).coerceAtLeast(0.dp)),
        )
    }
}

/** The width of a white key in a keyboard [widthPx] wide: finger sized, or wider when all of them fit. */
private fun Density.whiteKeyWidth(widthPx: Float): Float =
    maxOf(WHITE_KEY_WIDTH.toPx(), widthPx / PianoLayout.WHITE_KEY_COUNT)

@Composable
private fun Keyboard(
    keys: PianoKeyState,
    centre: () -> Float,
    onKeyDown: (Int, Long) -> Unit,
    onKeyUp: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.screen_piano_keys)
    val textMeasurer = rememberTextMeasurer()
    val currentKeyDown by rememberUpdatedState(onKeyDown)
    val currentKeyUp by rememberUpdatedState(onKeyUp)
    Canvas(
        modifier
            .fillMaxWidth()
            .semantics { contentDescription = description }
            .systemGestureExclusion()
            .pointerInput(Unit) {
                // The key each finger is on. A key is down from its first finger until its last one leaves.
                val pointers = mutableMapOf<PointerId, Int>()

                fun release(id: PointerId) {
                    val pitch = pointers.remove(id) ?: return
                    if (pitch !in pointers.values) currentKeyUp(pitch)
                }

                fun pitchUnder(position: Offset): Int? {
                    if (position.x < 0f || position.x >= size.width) return null
                    val keyWidth = whiteKeyWidth(size.width.toFloat())
                    val scroll = PianoLayout.scrollCentredOn(centre(), size.width / keyWidth)
                    return PianoLayout.pitchAt(position.x / keyWidth + scroll, position.y / size.height)
                }

                try {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent().changes.forEach { change ->
                                val pitch = if (change.pressed) pitchUnder(change.position) else null
                                if (pitch != pointers[change.id]) {
                                    release(change.id)
                                    if (pitch != null) {
                                        if (pitch !in pointers.values) {
                                            currentKeyDown(pitch, change.uptimeMillis * NANOS_PER_MILLI)
                                        }
                                        pointers[change.id] = pitch
                                    }
                                }
                                change.consume()
                            }
                        }
                    }
                } finally {
                    // Hiding the piano while a key is held must not leave its note sounding.
                    pointers.keys.toList().forEach(::release)
                }
            },
    ) {
        val keyWidth = whiteKeyWidth(size.width)
        val scroll = PianoLayout.scrollCentredOn(centre(), size.width / keyWidth)
        drawKeys(keys, keyWidth, scroll, KEY_GAP.toPx(), KEY_CORNER.toPx())
        drawOctaveLabels(textMeasurer, keyWidth, scroll)
    }
}

/** All 88 keys, with the ones in view of the keyboard below outlined. */
@Composable
private fun OverviewStrip(
    keys: PianoKeyState,
    centre: () -> Float,
    onCentreChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.screen_piano_overview)
    val currentCentreChange by rememberUpdatedState(onCentreChange)
    Canvas(
        modifier
            .fillMaxWidth()
            .semantics { contentDescription = description }
            .systemGestureExclusion()
            .pointerInput(Unit) {
                // The strip is as wide as the keyboard below it, which gives the size of the window.
                fun moveTo(x: Float) {
                    val visible = size.width / whiteKeyWidth(size.width.toFloat())
                    val position = x / size.width * PianoLayout.WHITE_KEY_COUNT
                    currentCentreChange(PianoLayout.scrollCentredOn(position, visible) + visible / 2)
                }

                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    moveTo(down.position.x)
                    drag(down.id) {
                        it.consume()
                        moveTo(it.position.x)
                    }
                }
            },
    ) {
        val unit = size.width / PianoLayout.WHITE_KEY_COUNT
        drawKeys(keys, unit, scroll = 0f, gap = 0.5f, corner = 0f)
        val visible = size.width / whiteKeyWidth(size.width)
        val stroke = WINDOW_STROKE.toPx()
        drawRect(
            color = WINDOW_OUTLINE,
            topLeft = Offset(PianoLayout.scrollCentredOn(centre(), visible) * unit + stroke / 2, stroke / 2),
            size = Size(visible * unit - stroke, size.height - stroke),
            style = Stroke(stroke),
        )
    }
}

/** [scroll] is the position at the left edge. */
private fun DrawScope.drawKeys(
    keys: PianoKeyState,
    keyWidth: Float,
    scroll: Float,
    gap: Float,
    corner: Float,
) {
    val pressed = keys.pressed
    val expected = keys.expected
    for (pitch in PianoLayout.drawingOrder) {
        val left = (PianoLayout.left(pitch) - scroll) * keyWidth
        val width = PianoLayout.width(pitch) * keyWidth
        if (left + width <= 0f || left >= size.width) continue
        val isBlack = PianoLayout.isBlack(pitch)
        val color = when (pressed[pitch]) {
            NoteColor.CORRECT -> Color(CORRECT_INK)
            NoteColor.WRONG -> Color(WRONG_INK)
            NoteColor.DEFAULT -> PRESSED
            null -> when {
                pitch in expected -> AmberOnDark
                isBlack -> BLACK_KEY
                else -> WHITE_KEY
            }
        }
        val height = if (isBlack) size.height * PianoLayout.BLACK_KEY_HEIGHT else size.height
        drawRoundRect(
            color = color,
            topLeft = Offset(left + gap / 2, 0f),
            size = Size(width - gap, height),
            cornerRadius = CornerRadius(corner),
        )
        // A lit black key would otherwise merge with its neighbours of the same colour.
        if (isBlack && color != BLACK_KEY) {
            drawRoundRect(
                color = BLACK_KEY,
                topLeft = Offset(left + gap / 2, 0f),
                size = Size(width - gap, height),
                cornerRadius = CornerRadius(corner),
                style = Stroke(gap),
            )
        }
    }
}

/** Names the C keys, C4 being middle C. */
private fun DrawScope.drawOctaveLabels(textMeasurer: TextMeasurer, keyWidth: Float, scroll: Float) {
    for (pitch in PianoLayout.pitches.filter { it % 12 == 0 }) {
        val left = (PianoLayout.left(pitch) - scroll) * keyWidth
        if (left + keyWidth <= 0f || left >= size.width) continue
        val label = textMeasurer.measure("C${pitch / 12 - 1}", LABEL_STYLE)
        val top = size.height - label.size.height - LABEL_LIFT.toPx()
        drawText(label, topLeft = Offset(left + (keyWidth - label.size.width) / 2, top))
    }
}

@Composable
private fun PreviewScreenPiano() {
    val keys = remember {
        PianoKeyState().apply {
            expected = setOf(61, 64)
            press(60, NoteColor.CORRECT)
            press(66, NoteColor.WRONG)
            press(69, NoteColor.DEFAULT)
        }
    }
    OpenPianoTheme {
        ScreenPiano(keys, startPitch = 65, onKeyDown = { _, _ -> }, onKeyUp = {})
    }
}

@Preview(widthDp = 360)
@Composable
private fun ScreenPianoNarrowPreview() {
    PreviewScreenPiano()
}

@Preview(widthDp = 800)
@Composable
private fun ScreenPianoWidePreview() {
    PreviewScreenPiano()
}
