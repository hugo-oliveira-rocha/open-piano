package com.openpiano.ui.session

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.openpiano.R
import com.openpiano.data.ChannelSettings
import com.openpiano.data.MixerChannel
import com.openpiano.data.Settings
import com.openpiano.ui.theme.OpenPianoTheme
import kotlin.math.roundToInt

private val LATENCY_TRIM_RANGE_MS = -100f..200f
private val BACKING_OFFSET_STEPS_BEFORE_VALUE_MS = listOf(-100, -10)
private val BACKING_OFFSET_STEPS_AFTER_VALUE_MS = listOf(10, 100)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MixerSheet(
    settings: Settings,
    hasBackingTrack: Boolean,
    backingOffsetMs: Long,
    onBackingOffsetChange: (Int) -> Unit,
    onVolumeChange: (MixerChannel, Float) -> Unit,
    onVolumeChangeFinished: (MixerChannel) -> Unit,
    onMutedChange: (MixerChannel, Boolean) -> Unit,
    onLocalEchoChange: (Boolean) -> Unit,
    onPlayOnPhoneChange: (Boolean) -> Unit,
    onLatencyTrimChange: (Int) -> Unit,
    onLatencyTrimChangeFinished: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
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
            ChannelRow(
                name = stringResource(R.string.mixer_backing_track),
                channel = settings.backing,
                onVolumeChange = { onVolumeChange(MixerChannel.BACKING, it) },
                onVolumeChangeFinished = { onVolumeChangeFinished(MixerChannel.BACKING) },
                onMutedChange = { onMutedChange(MixerChannel.BACKING, it) },
                enabled = hasBackingTrack,
            )
            if (hasBackingTrack) {
                BackingOffsetRow(backingOffsetMs, onBackingOffsetChange)
            } else {
                Text(stringResource(R.string.mixer_backing_hint), style = MaterialTheme.typography.bodySmall)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.mixer_local_echo), Modifier.weight(1f))
                Switch(checked = settings.localEcho, onCheckedChange = onLocalEchoChange)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.mixer_play_on_phone), Modifier.weight(1f))
                Switch(checked = settings.playOnPhone, onCheckedChange = onPlayOnPhoneChange)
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
    enabled: Boolean = true,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.width(120.dp), maxLines = 1)
        Slider(
            value = channel.volume,
            onValueChange = onVolumeChange,
            onValueChangeFinished = onVolumeChangeFinished,
            enabled = enabled,
            modifier = Modifier.weight(1f),
        )
        IconToggleButton(checked = channel.muted, onCheckedChange = onMutedChange, enabled = enabled) {
            if (channel.muted) {
                Icon(Icons.AutoMirrored.Filled.VolumeOff, contentDescription = stringResource(R.string.mixer_unmute, name))
            } else {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.mixer_mute, name))
            }
        }
    }
}

@Composable
private fun BackingOffsetRow(offsetMs: Long, onChange: (Int) -> Unit) {
    Column {
        Text(stringResource(R.string.mixer_backing_offset))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BACKING_OFFSET_STEPS_BEFORE_VALUE_MS.forEach { OffsetStepButton(it, onChange) }
            Text(
                text = stringResource(R.string.mixer_backing_offset_value, offsetMs),
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            BACKING_OFFSET_STEPS_AFTER_VALUE_MS.forEach { OffsetStepButton(it, onChange) }
        }
    }
}

@Composable
private fun OffsetStepButton(stepMs: Int, onChange: (Int) -> Unit) {
    TextButton(onClick = { onChange(stepMs) }) { Text(stringResource(R.string.mixer_backing_offset_step, stepMs)) }
}

@Preview(showBackground = true)
@Composable
private fun MixerSheetPreview() {
    OpenPianoTheme {
        MixerSheet(
            settings = Settings(piano = ChannelSettings(muted = true), latencyTrimMs = 20),
            hasBackingTrack = true,
            backingOffsetMs = 40,
            onBackingOffsetChange = {},
            onVolumeChange = { _, _ -> },
            onVolumeChangeFinished = {},
            onMutedChange = { _, _ -> },
            onLocalEchoChange = {},
            onPlayOnPhoneChange = {},
            onLatencyTrimChange = {},
            onLatencyTrimChangeFinished = {},
            onDismiss = {},
        )
    }
}
