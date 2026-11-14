package com.openpiano.ui.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.openpiano.R
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.HandSelection
import com.openpiano.ui.theme.OpenPianoTheme

/**
 * Which hands are evaluated, and whether the app plays the other one. There is nothing to accompany with both on.
 * A Learn step fixes the hands, so [handsEditable] is false there.
 */
@Composable
fun HandsToggles(
    hands: HandSelection,
    accompany: Boolean,
    handsEditable: Boolean,
    onHandToggle: (Hand) -> Unit,
    onAccompanyChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (handsEditable) {
            FilterChip(
                selected = hands.includes(Hand.RIGHT),
                onClick = { onHandToggle(Hand.RIGHT) },
                label = { Text(stringResource(R.string.hands_right)) },
            )
            FilterChip(
                selected = hands.includes(Hand.LEFT),
                onClick = { onHandToggle(Hand.LEFT) },
                label = { Text(stringResource(R.string.hands_left)) },
            )
        }
        FilterChip(
            selected = accompany && hands != HandSelection.BOTH,
            onClick = { onAccompanyChange(!accompany) },
            enabled = hands != HandSelection.BOTH,
            label = { Text(stringResource(R.string.hands_accompany)) },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun HandsTogglesPreview() {
    OpenPianoTheme {
        HandsToggles(
            hands = HandSelection.RIGHT,
            accompany = true,
            handsEditable = true,
            onHandToggle = {},
            onAccompanyChange = {},
        )
    }
}
