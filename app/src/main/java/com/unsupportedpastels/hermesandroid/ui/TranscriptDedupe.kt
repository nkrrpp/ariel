package com.unsupportedpastels.hermesandroid.ui

import com.unsupportedpastels.hermesandroid.gateway.ChatMessage
import com.unsupportedpastels.hermesandroid.gateway.ChatMessageRole

/**
 * Collapses a reply that reached the transcript twice.
 *
 * A reconnect replays the turn the client already rendered (the finalized reply arrives again
 * from the resumed channel), and the host can persist the same assistant message more than once.
 * Both leave the identical completed assistant text next to itself with no user turn between —
 * which the transcript then showed as "the previous answer again". Streaming rows are never
 * touched: only a finished reply that repeats the finished reply before it is dropped.
 */
internal fun List<ChatMessage>.collapseRepeatedReplies(): List<ChatMessage> {
    if (size < 2) return this
    val collapsed = ArrayList<ChatMessage>(size)
    for (message in this) {
        val previous = collapsed.lastOrNull()
        val repeats = message.role == ChatMessageRole.Assistant &&
            !message.isStreaming &&
            previous?.role == ChatMessageRole.Assistant &&
            !previous.isStreaming &&
            previous.text == message.text &&
            previous.reasoningText == message.reasoningText
        if (!repeats) collapsed += message
    }
    return collapsed
}
