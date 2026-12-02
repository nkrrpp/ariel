package com.unsupportedpastels.mercury.core.notifications

import kotlin.test.Test
import kotlin.test.assertEquals

class ConnectionAnchorTextPolicyTest {
    @Test
    fun runningTurnsWinOverConnectionStatus() {
        assertEquals("Hermes is working in 2 sessions", ConnectionAnchorTextPolicy.title(activeCount = 2, connected = true))
        assertEquals("Keeping live responses connected", ConnectionAnchorTextPolicy.text(2, true, "home"))
    }

    @Test
    fun singleTurnUsesActiveTurnTitle() {
        assertEquals("Hermes is working", ConnectionAnchorTextPolicy.title(activeCount = 1, connected = false))
    }

    @Test
    fun idleAnchorReportsConnectionAndServer() {
        assertEquals("Hermes is connected", ConnectionAnchorTextPolicy.title(activeCount = 0, connected = true))
        assertEquals("home · Connected", ConnectionAnchorTextPolicy.text(0, true, "home"))
    }

    @Test
    fun idleDisconnectedAnchorKeepsTrying() {
        assertEquals("Reconnecting to Hermes", ConnectionAnchorTextPolicy.title(activeCount = 0, connected = false))
        assertEquals("home · Reconnecting", ConnectionAnchorTextPolicy.text(0, false, "home"))
    }

    @Test
    fun blankServerLabelFallsBackToProductName() {
        assertEquals("Hermes · Connected", ConnectionAnchorTextPolicy.text(0, true, "   "))
        assertEquals("Hermes · Reconnecting", ConnectionAnchorTextPolicy.text(0, false, null))
    }
}
