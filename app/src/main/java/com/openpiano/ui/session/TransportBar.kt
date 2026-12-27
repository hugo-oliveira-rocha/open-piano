package com.openpiano.ui.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.openpiano.R
import com.openpiano.ui.theme.OpenPianoTheme

private val PLAY_ICON_SIZE = 32.dp
private const val CHECKED_CONTAINER_ALPHA = 0.16f

/**
 * Starting or stopping a take, and moving the start position. The position cannot move during a take.
 * [trailing] is the last control: the loop toggle of a free session or the auto-advance toggle of a Learn session.
 * With a [leading] control the bar takes the whole width of [modifier] and keeps the play button, [playSize] across,
 * in its middle; without one it is only as wide as its buttons.
 */
@Composable
fun TransportBar(
    isRunning: Boolean,
    nextEnabled: Boolean,
    nextDescription: String,
    onBackToStart: () -> Unit,
    onPlayStopClick: () -> Unit,
    onNext: () -> Unit,
    playSize: Dp,
    modifier: Modifier = Modifier,
    leading: (@Composable RowScope.() -> Unit)? = null,
    trailing: @Composable () -> Unit,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        // Equal halves on both sides of the play button keep it in the middle.
        val side = if (leading == null) Modifier else Modifier.weight(1f)
        Row(side, Arrangement.SpaceBetween, Alignment.CenterVertically) {
            leading?.invoke(this)
            IconButton(onClick = onBackToStart, enabled = !isRunning) {
                Icon(Icons.Default.SkipPrevious, contentDescription = stringResource(R.string.transport_back_to_start))
            }
        }
        PlayStopButton(isRunning = isRunning, onClick = onPlayStopClick, Modifier.size(playSize))
        Row(side, Arrangement.SpaceBetween, Alignment.CenterVertically) {
            IconButton(onClick = onNext, enabled = nextEnabled) {
                Icon(Icons.Default.SkipNext, contentDescription = nextDescription)
            }
            trailing()
        }
    }
}

/** The only strongly filled control, in the amber of the theme. */
@Composable
fun PlayStopButton(isRunning: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilledIconButton(
        onClick = onClick,
        modifier = modifier,
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.tertiary,
            contentColor = MaterialTheme.colorScheme.onTertiary,
        ),
    ) {
        Icon(
            imageVector = if (isRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
            contentDescription = stringResource(if (isRunning) R.string.transport_stop else R.string.transport_start),
            modifier = Modifier.size(PLAY_ICON_SIZE),
        )
    }
}

@Composable
fun LoopToggleButton(loopEnabled: Boolean, onLoopToggle: () -> Unit) {
    AmberToggleButton(checked = loopEnabled, onCheckedChange = { onLoopToggle() }) {
        Icon(Icons.Default.Repeat, contentDescription = stringResource(R.string.transport_loop))
    }
}

@Composable
fun AutoAdvanceToggleButton(autoAdvance: Boolean, onAutoAdvanceChange: (Boolean) -> Unit) {
    AmberToggleButton(checked = autoAdvance, onCheckedChange = onAutoAdvanceChange) {
        Icon(Icons.Default.FastForward, contentDescription = stringResource(R.string.transport_auto_advance))
    }
}

/** A plain icon that turns amber on a faint amber circle when on, so that it does not compete with play. */
@Composable
private fun AmberToggleButton(checked: Boolean, onCheckedChange: (Boolean) -> Unit, content: @Composable () -> Unit) {
    IconToggleButton(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = IconButtonDefaults.iconToggleButtonColors(
            checkedContainerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = CHECKED_CONTAINER_ALPHA),
            checkedContentColor = MaterialTheme.colorScheme.tertiary,
        ),
        content = content,
    )
}

@Preview(showBackground = true)
@Composable
private fun TransportBarPreview() {
    OpenPianoTheme {
        TransportBar(
            isRunning = false,
            nextEnabled = true,
            nextDescription = stringResource(R.string.transport_next_measure),
            onBackToStart = {},
            onPlayStopClick = {},
            onNext = {},
            playSize = 64.dp,
        ) {
            LoopToggleButton(loopEnabled = true, onLoopToggle = {})
        }
    }
}
