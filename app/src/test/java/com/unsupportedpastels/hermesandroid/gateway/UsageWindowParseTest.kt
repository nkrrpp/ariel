package com.unsupportedpastels.hermesandroid.gateway

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The header's plan glyph is drawn from the host's `/usage` text block, so the parse has to be
 * exact enough to read a percentage and tolerant enough to ignore the prose lines around it.
 */
class UsageWindowParseTest {

    private fun usage(vararg lines: String) = AccountUsage(nousLines = lines.toList(), nousRoute = true)

    @Test
    fun readsTheThreePlanWindowsAndKeepsTheResetNote() {
        val windows = usageWindows(
            usage(
                "Hermes Plus",
                "Today       [||        ]  15% used  ·  resets in 11h",
                "This week   [||        ]  19% used  ·  resets in 2d 7h",
                "This month  [|         ]   6% used  ·  resets in 25d 4h",
                "Top up via /topup",
            ),
        )

        assertEquals(listOf("This week", "Today", "This month"), windows.map { it.label })
        assertEquals(listOf(81, 85, 94), windows.map { it.remainingPercent })
        assertEquals("resets in 11h", windows.first { it.label == "Today" }.resetNote)
    }

    @Test
    fun ignoresLinesWithoutAPercentage() {
        assertTrue(usageWindows(usage("Hermes Plus", "Keep going on credits: off.")).isEmpty())
    }

    @Test
    fun remainingPercentIsClampedToTheScale() {
        val windows = usageWindows(usage("Today  [||||||||||]  100% used"))
        assertEquals(0, windows.single().remainingPercent)
        assertNull(windows.single().resetNote)
    }
}
