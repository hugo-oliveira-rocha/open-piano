package com.openpiano.ui.intro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyPressTest {
    private val keys = 15

    @Test
    fun noKeyIsPressedBeforeOrAfterTheSweep() {
        for (i in 0 until keys) {
            assertEquals(0f, keyPress(0f, i + 0.5f, keys), 0f)
            assertEquals(0f, keyPress(1f, i + 0.5f, keys), 0f)
        }
    }

    @Test
    fun keyUnderTheFront_isFullyPressed_andFarKeysAreNot() {
        // At the midpoint the front sits on the middle of the keyboard.
        assertEquals(1f, keyPress(0.5f, keys / 2f, keys), 1e-4f)
        assertEquals(0f, keyPress(0.5f, 0.5f, keys), 0f)
        assertEquals(0f, keyPress(0.5f, keys - 0.5f, keys), 0f)
    }

    @Test
    fun pressFallsOffWithDistance_andStaysInRange() {
        val near = keyPress(0.5f, keys / 2f + 0.5f, keys)
        val farther = keyPress(0.5f, keys / 2f + 1.5f, keys)
        assertTrue(near > farther && farther > 0f)
        for (step in 0..100) {
            for (i in 0 until keys) {
                val press = keyPress(step / 100f, i + 0.5f, keys)
                assertTrue(press in 0f..1f)
            }
        }
    }
}
