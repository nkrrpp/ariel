package com.unsupportedpastels.hermesandroid.gateway

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The header's plan glyph is drawn from the host's `/usage` text block, so the parse has to be
 * exact enough to read a percentage and a reset countdown, and tolerant enough to ignore the prose
 * lines around them.
 */
class UsageWindowParseTest {

    private fun usage(vararg lines: String) = AccountUsage(nousLines = lines.toList(), nousRoute = true)

    private val hostBlock = arrayOf(
        "Hermes Plus",
        "Today       [||        ]  15% used  ·  resets in 11h",
        "This week   [||        ]  19% used  ·  resets in 2d 7h",
        "This month  [|         ]   6% used  ·  resets in 25d 4h",
        "Top up via /topup",
    )

    @Test
    fun readsTheThreePlanWindowsTightestFirst() {
        val windows = usageWindows(usage(*hostBlock))

        assertEquals(listOf("This week", "Today", "This month"), windows.map { it.label })
        assertEquals(listOf(19, 15, 6), windows.map { it.usedPercent })
        assertEquals(listOf(81, 85, 94), windows.map { it.remainingPercent })
    }

    @Test
    fun readsTheResetCountdownIntoMinutes() {
        val byLabel = usageWindows(usage(*hostBlock)).associateBy { it.label }

        assertEquals(11L * 60, byLabel.getValue("Today").resetInMinutes)
        assertEquals(2L * 24 * 60 + 7 * 60, byLabel.getValue("This week").resetInMinutes)
        assertEquals(25L * 24 * 60 + 4 * 60, byLabel.getValue("This month").resetInMinutes)
        assertEquals("resets in 11h", byLabel.getValue("Today").resetNote)
    }

    @Test
    fun elapsedFractionUsesTheWindowLengthNotTheQuota() {
        val today = usageWindows(usage(*hostBlock)).first { it.label == "Today" }

        // 13h of a 24h window are gone; the quota is a separate number (15% used).
        assertEquals(13f / 24f, today.elapsedFraction!!, 0.001f)
        assertEquals(24L * 60, today.periodMinutes)
    }

    @Test
    fun ignoresLinesWithoutAPercentage() {
        assertTrue(usageWindows(usage("Hermes Plus", "Keep going on credits: off.")).isEmpty())
    }

    @Test
    fun remainingPercentIsClampedAndAMissingResetStaysNull() {
        val windows = usageWindows(usage("Today  [||||||||||]  100% used"))

        assertEquals(0, windows.single().remainingPercent)
        assertNull(windows.single().resetNote)
        assertNull(windows.single().elapsedFraction)
    }
}
