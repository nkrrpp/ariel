package com.unsupportedpastels.hermesandroid.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import com.unsupportedpastels.hermesandroid.gateway.ChatMessage
import com.unsupportedpastels.hermesandroid.gateway.ChatMessageRole
import com.unsupportedpastels.hermesandroid.gateway.ChatSessionSnapshot
import kotlin.test.Test

/**
 * 데스크톱(Windows) 셸이 폰과 같은 전사 렌더러로 그리는지 확인한다 — 이 박스에서는
 * 윈도우를 띄울 수 없으므로 Compose UI 테스트가 유일한 증거다.
 */
class TranscriptTimelineDesktopTest {
    private val chat = ChatSessionSnapshot(
        messages = listOf(
            ChatMessage(role = ChatMessageRole.User, text = "세션 목록 보여줘"),
            ChatMessage(role = ChatMessageRole.Assistant, text = "**두 개** 있어요"),
        ),
    )

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun rendersUserAndAssistantTextFromTheSharedTimeline() = runComposeUiTest {
        setContent {
            MaterialTheme {
                TranscriptTimeline(
                    chat = chat,
                    sessionKey = "desktop-transcript",
                    onLoadManagedImage = { ByteArray(0) },
                )
            }
        }
        onNodeWithText("세션 목록 보여줘").assertIsDisplayed()
        // 마크다운 강조는 문자열만 남는다: 렌더러가 실제로 마크다운 경로를 탔다는 표시.
        onNodeWithText("두 개 있어요").assertIsDisplayed()
    }
}
