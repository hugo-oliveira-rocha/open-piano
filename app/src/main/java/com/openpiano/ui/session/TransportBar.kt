package com.openpiano.ui.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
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

/** Starting or stopping a take, and moving the start position. The position cannot move during a take. */
@Composable
fun TransportBar(
    isRunning: Boolean,
    loopEnabled: Boolean,
    onBackToStart: () -> Unit,
    onPlayStopClick: () -> Unit,
    onNextMeasure: () -> Unit,
    onLoopToggle: () -> Unit,
    modifier: Modifier = Modifier,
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
        IconButton(onClick = onNextMeasure, enabled = !isRunning) {
            Icon(Icons.Default.SkipNext, contentDescription = stringResource(R.string.transport_next_measure))
        }
        FilledIconToggleButton(checked = loopEnabled, onCheckedChange = { onLoopToggle() }) {
            Icon(Icons.Default.Repeat, contentDescription = stringResource(R.string.transport_loop))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TransportBarPreview() {
    OpenPianoTheme {
        TransportBar(
            isRunning = false,
            loopEnabled = true,
            onBackToStart = {},
            onPlayStopClick = {},
            onNextMeasure = {},
            onLoopToggle = {},
        )
    }
}
