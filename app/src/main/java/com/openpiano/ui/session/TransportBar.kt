package com.openpiano.ui.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.openpiano.R
import com.openpiano.ui.theme.OpenPianoTheme

/**
 * Starting or stopping a take, and moving the start position. The position cannot move during a take.
 * [trailing] is the last control: the loop toggle of a free session or the auto-advance toggle of a Learn session.
 */
@Composable
fun TransportBar(
    isRunning: Boolean,
    nextEnabled: Boolean,
    nextDescription: String,
    onBackToStart: () -> Unit,
    onPlayStopClick: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBackToStart, enabled = !isRunning) {
            Icon(Icons.Default.SkipPrevious, contentDescription = stringResource(R.string.transport_back_to_start))
        }
        FilledIconButton(onClick = onPlayStopClick) {
            if (isRunning) {
                Icon(Icons.Default.Stop, contentDescription = stringResource(R.string.transport_stop))
            } else {
                Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.transport_start))
            }
        }
        IconButton(onClick = onNext, enabled = nextEnabled) {
            Icon(Icons.Default.SkipNext, contentDescription = nextDescription)
        }
        trailing()
    }
}

@Composable
fun LoopToggleButton(loopEnabled: Boolean, onLoopToggle: () -> Unit) {
    FilledIconToggleButton(checked = loopEnabled, onCheckedChange = { onLoopToggle() }) {
        Icon(Icons.Default.Repeat, contentDescription = stringResource(R.string.transport_loop))
    }
}

@Composable
fun AutoAdvanceToggleButton(autoAdvance: Boolean, onAutoAdvanceChange: (Boolean) -> Unit) {
    FilledIconToggleButton(checked = autoAdvance, onCheckedChange = onAutoAdvanceChange) {
        Icon(Icons.Default.FastForward, contentDescription = stringResource(R.string.transport_auto_advance))
    }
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
        ) {
            LoopToggleButton(loopEnabled = true, onLoopToggle = {})
        }
    }
}
