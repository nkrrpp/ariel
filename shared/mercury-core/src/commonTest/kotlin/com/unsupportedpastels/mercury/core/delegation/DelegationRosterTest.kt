package com.unsupportedpastels.mercury.core.delegation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DelegationRosterTest {
    @Test
    fun `elapsed pads seconds under ten`() {
        assertEquals("0:07", delegationElapsedLabel(1_000L, 1_007L))
    }

    @Test
    fun `elapsed keeps minutes bare past a minute`() {
        assertEquals("3:12", delegationElapsedLabel(1_000L, 1_192L))
    }

    @Test
    fun `elapsed adds hours past the first hour`() {
        assertEquals("1:02:33", delegationElapsedLabel(0L, 3_753L))
    }

    @Test
    fun `elapsed is null while the start is unknown`() {
        assertNull(delegationElapsedLabel(null, 500L))
    }

    @Test
    fun `elapsed is null when the clock runs backwards`() {
        assertNull(delegationElapsedLabel(1_000L, 999L))
    }

    @Test
    fun `badge is hidden when nothing runs`() {
        assertNull(delegationBadgeLabel(activeCount = 0, paused = false))
    }

    @Test
    fun `badge counts running children`() {
        assertEquals("2", delegationBadgeLabel(activeCount = 2, paused = false))
    }

    @Test
    fun `badge names the pause and keeps the count`() {
        assertEquals("Paused · 2", delegationBadgeLabel(activeCount = 2, paused = true))
        assertEquals("Paused", delegationBadgeLabel(activeCount = 0, paused = true))
    }
}
