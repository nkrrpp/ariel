package com.unsupportedpastels.hermesandroid.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OptimisticSendPolicyTest {

    private fun send(
        typed: String = "fix",
        queued: Boolean = true,
        userCount: Int = 4,
        rejectedCount: Long = 2,
    ) = OptimisticSend(typed, queued, userCount, rejectedCount)

    @Test
    fun aQueuedSendIsVisibleUntilTheHostAddsAUserRow() {
        val target = send()
        assertEquals(target, OptimisticSendPolicy.visible(target, userMessageCount = 4, rejectedCount = 2))
    }

    @Test
    fun aNewUserRowRetiresTheRow() {
        assertNull(OptimisticSendPolicy.visible(send(), userMessageCount = 5, rejectedCount = 2))
    }

    @Test
    fun aRepeatedIdenticalMessageRetiresOnItsOwnRow() {
        // The previous user row already says "fix"; this send is a SECOND "fix".
        val target = send(typed = "fix", userCount = 4)
        assertNull(OptimisticSendPolicy.visible(target, userMessageCount = 5, rejectedCount = 2))
    }

    @Test
    fun aMessageContainingWordsFromAnEarlierPromptIsStillVisible() {
        // "fix the tests" was an earlier prompt; this send is just "fix".
        val target = send(typed = "fix", userCount = 4)
        assertEquals(target, OptimisticSendPolicy.visible(target, userMessageCount = 4, rejectedCount = 2))
    }

    @Test
    fun aRejectionRetiresTheRow() {
        // A rejected queued send never produces a host row, so the counter is what retires it.
        assertNull(OptimisticSendPolicy.visible(send(), userMessageCount = 4, rejectedCount = 3))
    }

    @Test
    fun nothingToDrawWithoutASend() {
        assertNull(OptimisticSendPolicy.visible(null, userMessageCount = 0, rejectedCount = 0))
    }
}
