package com.openpiano.ui.learn

import com.openpiano.R
import com.openpiano.domain.model.HandSelection

internal fun HandSelection.labelRes(): Int = when (this) {
    HandSelection.RIGHT -> R.string.hands_right
    HandSelection.LEFT -> R.string.hands_left
    HandSelection.BOTH -> R.string.hands_both
}
