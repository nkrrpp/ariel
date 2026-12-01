package com.unsupportedpastels.mercury.core.activity

import kotlin.test.Test
import kotlin.test.assertEquals

class ElapsedLabelTest {
    @Test
    fun formatsSecondsMinutesAndHours() {
        assertEquals("0s", ElapsedLabel.format(0))
        assertEquals("0s", ElapsedLabel.format(-500))
        assertEquals("12s", ElapsedLabel.format(12_400))
        assertEquals("1m 05s", ElapsedLabel.format(65_000))
        assertEquals("2m 10s", ElapsedLabel.format(130_900))
        assertEquals("1h 03m", ElapsedLabel.format(3_780_000))
    }
}
