package com.unsupportedpastels.mercury.core.connection

import kotlin.test.Test
import kotlin.test.assertEquals

class ConnectionDotPolicyTest {
    @Test
    fun signInWinsOverALiveSocket() {
        assertEquals(ConnectionDotState.SignInRequired, ConnectionDotPolicy.classify("connected", "sign_in_required"))
        assertEquals(ConnectionDotState.SignInRequired, ConnectionDotPolicy.classify("disconnected", "sign_in_required"))
    }

    @Test
    fun retryingLooksDifferentFromUnreachable() {
        assertEquals(ConnectionDotState.Connected, ConnectionDotPolicy.classify("connected", "authenticated"))
        // A cold open is "connecting", never a reconnect.
        assertEquals(ConnectionDotState.Connecting, ConnectionDotPolicy.classify("connecting", "unknown"))
        assertEquals(ConnectionDotState.Connecting, ConnectionDotPolicy.classify("connecting", "authenticated"))
        assertEquals(ConnectionDotState.Reconnecting, ConnectionDotPolicy.classify("recovering", "authenticated"))
        assertEquals(ConnectionDotState.Disconnected, ConnectionDotPolicy.classify("disconnected", "unknown"))
    }
}
