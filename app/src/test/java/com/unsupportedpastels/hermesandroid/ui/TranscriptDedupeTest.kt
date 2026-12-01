package com.unsupportedpastels.hermesandroid.ui

import com.unsupportedpastels.hermesandroid.gateway.ChatMessage
import com.unsupportedpastels.hermesandroid.gateway.ChatMessageRole
import org.junit.Assert.assertEquals
import org.junit.Test

class TranscriptDedupeTest {
    @Test
    fun aRepeatedFinishedReplyIsCollapsed() {
        val messages = listOf(
            ChatMessage(ChatMessageRole.User, "go on"),
            ChatMessage(ChatMessageRole.Assistant, "done"),
            ChatMessage(ChatMessageRole.Assistant, "done"),
        )
        assertEquals(listOf("go on", "done"), messages.collapseRepeatedReplies().map { it.text })
    }

    @Test
    fun streamingAndDifferentRepliesAreKept() {
        val streaming = listOf(
            ChatMessage(ChatMessageRole.Assistant, "partial", isStreaming = true),
            ChatMessage(ChatMessageRole.Assistant, "partial"),
        )
        assertEquals(2, streaming.collapseRepeatedReplies().size)

        val different = listOf(
            ChatMessage(ChatMessageRole.Assistant, "first"),
            ChatMessage(ChatMessageRole.Assistant, "second"),
        )
        assertEquals(2, different.collapseRepeatedReplies().size)
    }

    @Test
    fun aReplySeparatedByAUserTurnIsKept() {
        val messages = listOf(
            ChatMessage(ChatMessageRole.Assistant, "same"),
            ChatMessage(ChatMessageRole.User, "again"),
            ChatMessage(ChatMessageRole.Assistant, "same"),
        )
        assertEquals(3, messages.collapseRepeatedReplies().size)
    }
}
