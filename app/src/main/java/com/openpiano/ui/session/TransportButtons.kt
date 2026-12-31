package com.openpiano.ui.session

import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.unit.dp
import com.openpiano.R
import com.openpiano.ui.theme.OpenPianoTheme

private val PLAY_ICON_SIZE = 32.dp
private const val CHECKED_CONTAINER_ALPHA = 0.16f

/** The position cannot move during a take. */
@Composable
fun BackToStartButton(enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(Icons.Default.SkipPrevious, contentDescription = stringResource(R.string.transport_back_to_start))
    }
}

@Composable
fun NextButton(enabled: Boolean, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(Icons.Default.SkipNext, contentDescription = description)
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
private fun TransportButtonsPreview() {
    OpenPianoTheme {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackToStartButton(enabled = true, onClick = {})
            PlayStopButton(isRunning = false, onClick = {}, Modifier.size(64.dp))
            NextButton(enabled = true, description = "", onClick = {})
            LoopToggleButton(loopEnabled = true, onLoopToggle = {})
        }
    }
}
