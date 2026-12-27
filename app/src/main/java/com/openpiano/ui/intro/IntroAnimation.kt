package com.openpiano.ui.intro

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openpiano.R
import com.openpiano.ui.theme.OpenPianoTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private const val INTRO_MILLIS = 1600

/** The wave sweeps the keyboard during this first share of the intro; the wordmark takes over after. */
private const val WAVE_END = 0.65f

/** Half-width of the wave, in white keys. */
private const val WAVE_HALF_WIDTH = 2f
private const val WHITE_KEYS = 15
private const val NOTE_LIFE = 0.35f
private const val WORDMARK_START = 0.55f
private const val WORDMARK_FADE = 0.3f

/** White-key indices within an octave from C that have a black key to their right. */
private val BLACK_AFTER = setOf(0, 1, 3, 4, 5)

private val BackgroundTop = Color(0xFF1F2A44)
private val BackgroundBottom = Color(0xFF0B0F1A)
private val WhiteKey = Color(0xFFF2F4F8)
private val BlackKey = Color(0xFF151821)

/**
 * How far the key centred at [position] (in white-key widths from the left edge) is pressed, from 0 to 1, when the wave
 * has covered [waveProgress] of its sweep across [keyCount] white keys. The wave starts and ends off the keyboard.
 */
internal fun keyPress(waveProgress: Float, position: Float, keyCount: Int): Float {
    val front = waveProgress * (keyCount + 2 * WAVE_HALF_WIDTH) - WAVE_HALF_WIDTH
    val distance = abs(position - front) / WAVE_HALF_WIDTH
    if (distance >= 1f) return 0f
    val c = cos(distance * PI / 2).toFloat()
    return c * c
}

/** Share of the whole intro at which the wave front reaches [position]. */
private fun waveArrival(position: Float, keyCount: Int): Float =
    WAVE_END * (position + WAVE_HALF_WIDTH) / (keyCount + 2 * WAVE_HALF_WIDTH)

/** A glissando sweeps a keyboard, notes rise from the keys, then the wordmark appears. A tap skips it. */
@Composable
fun IntroAnimation(onFinished: () -> Unit, modifier: Modifier = Modifier) {
    val progress = remember { Animatable(0f) }
    val currentOnFinished by rememberUpdatedState(onFinished)
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(INTRO_MILLIS, easing = LinearEasing))
        currentOnFinished()
    }
    IntroFrame(progress = { progress.value }, modifier.pointerInput(Unit) { detectTapGestures { currentOnFinished() } })
}

@Composable
private fun IntroFrame(progress: () -> Float, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    // The intro is always dark, so it takes the light variant of the theme colour in either mode.
    val accent = if (isSystemInDarkTheme()) colors.primary else colors.inversePrimary
    val note = rememberVectorPainter(Icons.Default.MusicNote)
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BackgroundTop, BackgroundBottom))),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val p = progress()
            val keyboardWidth = min(size.width * 0.86f, 560.dp.toPx())
            val keyWidth = keyboardWidth / WHITE_KEYS
            val keyHeight = keyWidth * 4.5f
            val origin = Offset((size.width - keyboardWidth) / 2, size.height * 0.58f)
            drawKeyboard(p, origin, keyWidth, keyHeight, accent)
            for (i in 0 until WHITE_KEYS step 2) {
                val phase = (p - waveArrival(i + 0.5f, WHITE_KEYS)) / NOTE_LIFE
                if (phase !in 0f..1f) continue
                val noteSize = keyWidth * 1.3f
                val x = origin.x + (i + 0.5f) * keyWidth - noteSize / 2 + sin(i * 1.7f) * keyWidth * phase
                val y = origin.y - noteSize - phase * keyHeight * 1.2f
                val alpha = min(phase / 0.15f, 1f) * (1f - phase)
                translate(x, y) {
                    with(note) { draw(Size(noteSize, noteSize), alpha, ColorFilter.tint(accent)) }
                }
            }
        }
        Text(
            stringResource(R.string.app_name),
            color = Color.White,
            fontSize = 44.sp,
            fontWeight = FontWeight.Light,
            letterSpacing = 2.sp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = maxHeight * 0.34f)
                .graphicsLayer {
                    val t = ((progress() - WORDMARK_START) / WORDMARK_FADE).coerceIn(0f, 1f)
                    val eased = 1f - (1f - t) * (1f - t)
                    alpha = eased
                    scaleX = 0.92f + 0.08f * eased
                    scaleY = scaleX
                },
        )
    }
}

private fun DrawScope.drawKeyboard(p: Float, origin: Offset, keyWidth: Float, keyHeight: Float, accent: Color) {
    val wave = (p / WAVE_END).coerceIn(0f, 1f)
    val gap = keyWidth * 0.06f
    val corner = CornerRadius(keyWidth * 0.12f)
    for (i in 0 until WHITE_KEYS) {
        val press = keyPress(wave, i + 0.5f, WHITE_KEYS)
        val left = origin.x + i * keyWidth + gap / 2
        val top = origin.y + press * keyHeight * 0.04f
        if (press > 0f) {
            // A beam of light rising from the pressed key.
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.45f * press)), origin.y - keyHeight, top),
                topLeft = Offset(left, origin.y - keyHeight),
                size = Size(keyWidth - gap, top - (origin.y - keyHeight)),
            )
        }
        drawRoundRect(lerp(WhiteKey, accent, press * 0.6f), Offset(left, top), Size(keyWidth - gap, keyHeight), corner)
    }
    for (i in 0 until WHITE_KEYS - 1) {
        if (i % 7 !in BLACK_AFTER) continue
        val press = keyPress(wave, i + 1f, WHITE_KEYS)
        val width = keyWidth * 0.6f
        drawRoundRect(
            lerp(BlackKey, accent, press * 0.7f),
            Offset(origin.x + (i + 1) * keyWidth - width / 2, origin.y + press * keyHeight * 0.03f),
            Size(width, keyHeight * 0.62f),
            corner,
        )
    }
}

@Preview
@Composable
private fun IntroFramePreview() {
    OpenPianoTheme { IntroFrame(progress = { 0.62f }) }
}
