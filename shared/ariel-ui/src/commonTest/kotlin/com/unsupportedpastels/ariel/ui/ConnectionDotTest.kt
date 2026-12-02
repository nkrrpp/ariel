package com.unsupportedpastels.ariel.ui

import androidx.compose.ui.graphics.Color
import com.unsupportedpastels.ariel.core.connection.ConnectionDotState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class ConnectionDotTest {
    @Test
    fun everyStateHasItsOwnColour() {
        val colours = ConnectionDotState.entries.map { connectionDotColor(it) }
        assertEquals(colours.size, colours.toSet().size)
    }

    @Test
    fun retryingAndUnreachableStayDistinguishable() {
        assertNotEquals(
            connectionDotColor(ConnectionDotState.Reconnecting),
            connectionDotColor(ConnectionDotState.Disconnected),
        )
        assertEquals(Color(0xFF22C55E), connectionDotColor(ConnectionDotState.Connected))
    }
}
