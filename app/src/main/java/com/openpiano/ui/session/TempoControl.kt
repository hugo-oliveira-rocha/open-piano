package com.openpiano.ui.session

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.openpiano.R
import com.openpiano.session.MAX_BPM
import com.openpiano.session.MIN_BPM
import com.openpiano.ui.theme.OpenPianoTheme
import kotlin.math.roundToInt

private val BPM_RANGE = MIN_BPM.toFloat()..MAX_BPM.toFloat()

/** The tempo is whole beats per minute; the slider rounds instead of stepping so that it shows no tick marks. */
@Composable
fun TempoControl(
    bpm: Double,
    enabled: Boolean,
    onBpmChange: (Double) -> Unit,
    onTapTempo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val wholeBpm = bpm.roundToInt()
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.tempo_bpm, wholeBpm), Modifier.width(72.dp))
        IconButton(onClick = { onBpmChange(wholeBpm - 1.0) }, enabled = enabled) {
            Icon(Icons.Default.Remove, contentDescription = stringResource(R.string.tempo_slower))
        }
        Slider(
            value = bpm.toFloat(),
            onValueChange = { onBpmChange(it.roundToInt().toDouble()) },
            valueRange = BPM_RANGE,
            enabled = enabled,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { onBpmChange(wholeBpm + 1.0) }, enabled = enabled) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.tempo_faster))
        }
        OutlinedButton(onClick = onTapTempo, enabled = enabled) { Text(stringResource(R.string.tempo_tap)) }
    }
}

@Preview(showBackground = true)
@Composable
private fun TempoControlPreview() {
    OpenPianoTheme {
        TempoControl(bpm = 96.0, enabled = true, onBpmChange = {}, onTapTempo = {})
    }
}
