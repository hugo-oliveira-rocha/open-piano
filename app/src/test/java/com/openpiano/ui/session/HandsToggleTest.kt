package com.openpiano.ui.session

import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.HandSelection
import org.junit.Assert.assertEquals
import org.junit.Test

class HandsToggleTest {
    @Test
    fun whenBothAreOnAndRightIsToggled_thenOnlyLeftRemains() {
        assertEquals(HandSelection.LEFT, HandSelection.BOTH.toggled(Hand.RIGHT))
    }

    @Test
    fun whenBothAreOnAndLeftIsToggled_thenOnlyRightRemains() {
        assertEquals(HandSelection.RIGHT, HandSelection.BOTH.toggled(Hand.LEFT))
    }

    @Test
    fun whenOnlyRightIsOnAndLeftIsToggled_thenBothAreOn() {
        assertEquals(HandSelection.BOTH, HandSelection.RIGHT.toggled(Hand.LEFT))
    }

    @Test
    fun whenOnlyLeftIsOnAndRightIsToggled_thenBothAreOn() {
        assertEquals(HandSelection.BOTH, HandSelection.LEFT.toggled(Hand.RIGHT))
    }

    @Test
    fun whenOnlyRightIsOnAndItIsToggled_thenItStaysOn() {
        assertEquals(HandSelection.RIGHT, HandSelection.RIGHT.toggled(Hand.RIGHT))
    }

    @Test
    fun whenOnlyLeftIsOnAndItIsToggled_thenItStaysOn() {
        assertEquals(HandSelection.LEFT, HandSelection.LEFT.toggled(Hand.LEFT))
    }
}
