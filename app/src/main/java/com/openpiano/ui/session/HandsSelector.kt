package com.openpiano.ui.session

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.openpiano.R
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.HandSelection
import com.openpiano.ui.theme.OpenPianoTheme

/**
 * Which hands are evaluated, as a toggle per hand in keyboard order; a lit one is included. One of them always is,
 * so turning off the only lit one does nothing.
 */
@Composable
fun HandsSelector(hands: HandSelection, onHandsChange: (HandSelection) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerLow, CircleShape).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        HandToggle(hands, Hand.LEFT, R.string.hands_left_letter, R.string.hands_left_clef, onHandsChange)
        HandToggle(hands, Hand.RIGHT, R.string.hands_right_letter, R.string.hands_right_clef, onHandsChange)
    }
}

@Composable
private fun HandToggle(
    hands: HandSelection,
    hand: Hand,
    @StringRes letter: Int,
    @StringRes description: Int,
    onHandsChange: (HandSelection) -> Unit,
) {
    val lit = hands.includes(hand)
    val spoken = stringResource(description)
    Box(
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clip(CircleShape)
            .background(if (lit) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .toggleable(value = lit, role = Role.Checkbox, onValueChange = { onHandsChange(hands.toggled(hand)) })
            .semantics { contentDescription = spoken },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(letter),
            // The description says which hand this is; the letter would only be read on top of it.
            modifier = Modifier.clearAndSetSemantics {},
            color = if (lit) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

/** The selection with [hand] switched on or off; unchanged if that would leave no hand. */
internal fun HandSelection.toggled(hand: Hand): HandSelection {
    val right = includes(Hand.RIGHT) != (hand == Hand.RIGHT)
    val left = includes(Hand.LEFT) != (hand == Hand.LEFT)
    return when {
        right && left -> HandSelection.BOTH
        right -> HandSelection.RIGHT
        left -> HandSelection.LEFT
        else -> this
    }
}

@Preview(showBackground = true)
@Composable
private fun HandsSelectorPreview() {
    OpenPianoTheme {
        HandsSelector(hands = HandSelection.RIGHT, onHandsChange = {})
    }
}
