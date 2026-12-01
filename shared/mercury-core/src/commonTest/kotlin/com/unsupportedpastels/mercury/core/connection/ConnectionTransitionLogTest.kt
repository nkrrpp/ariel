package com.unsupportedpastels.mercury.core.connection

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConnectionTransitionLogTest {
    @Test
    fun newestFirstAndDropsRepeats() {
        val log = ConnectionTransitionLog(capacity = 3)
        assertTrue(log.record(ConnectionTransition(1_000, "connected", "reconnecting", "socket closed")))
        assertFalse(log.record(ConnectionTransition(2_000, "connected", "reconnecting", "socket closed")))
        assertTrue(log.record(ConnectionTransition(3_000, "reconnecting", "connected")))
        assertEquals(listOf("connected", "reconnecting"), log.entries().map { it.to })
        assertEquals(1, log.countOf("reconnecting"))
    }

    @Test
    fun keepsOnlyTheNewestCapacity() {
        val log = ConnectionTransitionLog(capacity = 2)
        log.record(ConnectionTransition(1_000, "connected", "reconnecting"))
        log.record(ConnectionTransition(2_000, "reconnecting", "disconnected"))
        log.record(ConnectionTransition(3_000, "disconnected", "connecting"))
        assertEquals(listOf("connecting", "disconnected"), log.entries().map { it.to })
    }

    @Test
    fun describesWithClockAndReason() {
        assertEquals("00:00:01  a → b (why)", ConnectionTransition(1_000, "a", "b", "why").describe())
        assertEquals("01:02:03  a → b", ConnectionTransition(3_723_000, "a", "b").describe())
    }
}
