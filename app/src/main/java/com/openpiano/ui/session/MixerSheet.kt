package com.openpiano.ui.session

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.openpiano.R
import com.openpiano.data.ChannelSettings
import com.openpiano.data.MixerChannel
import com.openpiano.data.Settings
import com.openpiano.ui.theme.OpenPianoTheme
import kotlin.math.roundToInt

private val LATENCY_TRIM_RANGE_MS = -100f..200f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MixerSheet(
    settings: Settings,
    onVolumeChange: (MixerChannel, Float) -> Unit,
    onVolumeChangeFinished: (MixerChannel) -> Unit,
    onMutedChange: (MixerChannel, Boolean) -> Unit,
    onLocalEchoChange: (Boolean) -> Unit,
    onLatencyTrimChange: (Int) -> Unit,
    onLatencyTrimChangeFinished: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            ChannelRow(
                name = stringResource(R.string.mixer_metronome),
                channel = settings.metronome,
                onVolumeChange = { onVolumeChange(MixerChannel.METRONOME, it) },
                onVolumeChangeFinished = { onVolumeChangeFinished(MixerChannel.METRONOME) },
                onMutedChange = { onMutedChange(MixerChannel.METRONOME, it) },
            )
            ChannelRow(
                name = stringResource(R.string.mixer_piano),
                channel = settings.piano,
                onVolumeChange = { onVolumeChange(MixerChannel.PIANO, it) },
                onVolumeChangeFinished = { onVolumeChangeFinished(MixerChannel.PIANO) },
                onMutedChange = { onMutedChange(MixerChannel.PIANO, it) },
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.mixer_local_echo), Modifier.weight(1f))
                Switch(checked = settings.localEcho, onCheckedChange = onLocalEchoChange)
            }
            Text(
                text = stringResource(R.string.mixer_latency_trim, settings.latencyTrimMs),
                modifier = Modifier.padding(top = 16.dp),
            )
            Slider(
                value = settings.latencyTrimMs.toFloat(),
                onValueChange = { onLatencyTrimChange(it.roundToInt()) },
                valueRange = LATENCY_TRIM_RANGE_MS,
                onValueChangeFinished = onLatencyTrimChangeFinished,
            )
        }
    }
}

@Composable
private fun ChannelRow(
    name: String,
    channel: ChannelSettings,
    onVolumeChange: (Float) -> Unit,
    onVolumeChangeFinished: () -> Unit,
    onMutedChange: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.width(96.dp))
        Slider(
            value = channel.volume,
            onValueChange = onVolumeChange,
            onValueChangeFinished = onVolumeChangeFinished,
            modifier = Modifier.weight(1f),
        )
        IconToggleButton(checked = channel.muted, onCheckedChange = onMutedChange) {
            if (channel.muted) {
                Icon(Icons.AutoMirrored.Filled.VolumeOff, contentDescription = stringResource(R.string.mixer_unmute, name))
            } else {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.mixer_mute, name))
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun MixerSheetPreview() {
    OpenPianoTheme {
        MixerSheet(
            settings = Settings(piano = ChannelSettings(muted = true), latencyTrimMs = 20),
            onVolumeChange = { _, _ -> },
            onVolumeChangeFinished = {},
            onMutedChange = { _, _ -> },
            onLocalEchoChange = {},
            onLatencyTrimChange = {},
            onLatencyTrimChangeFinished = {},
            onDismiss = {},
        )
    }
}
