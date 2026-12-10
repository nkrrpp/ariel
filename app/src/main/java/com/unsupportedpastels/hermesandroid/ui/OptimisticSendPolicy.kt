package com.unsupportedpastels.hermesandroid.ui

/**
 * The composer's own copy of a message that has left the input field but has not come
 * back as a host transcript row yet (a send made while a turn is running waits on the
 * host's queue until its own turn starts).
 *
 * [userCount] and [rejectedCount] are the transcript's counters at send time. They are
 * the identity of this send: comparing text would hide a repeated message, hide one
 * whose words already appear inside an earlier prompt, and never retire the row.
 */
internal data class OptimisticSend(
    val typed: String,
    val queued: Boolean,
    val userCount: Int,
    val rejectedCount: Long,
)

internal object OptimisticSendPolicy {
    /** The row to draw, or null once the host's own row (or a rejection) has landed. */
    fun visible(send: OptimisticSend?, userMessageCount: Int, rejectedCount: Long): OptimisticSend? =
        send?.takeIf { userMessageCount <= it.userCount && rejectedCount <= it.rejectedCount }
}
