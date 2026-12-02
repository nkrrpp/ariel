package com.unsupportedpastels.ariel.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import com.unsupportedpastels.ariel.ui.model.DurableSessionId
import com.unsupportedpastels.ariel.ui.model.SessionSummary
import kotlin.test.Test

class SessionListDesktopTest {
    private val now = 1_760_000_000_000L

    private val session = SessionSummary(
        id = DurableSessionId("desktop-row"),
        title = "세션 목록 이관",
        workspacePath = "/workspace/ariel",
        preview = "행은 공유 모듈에서 그린다",
        lastActiveEpochSeconds = (now - 5 * 60_000L) / 1_000.0,
        messageCount = 7,
        model = "deepseek-v4.1",
    )

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun rendersTheSameRowAndRecencyLabelAsThePhone() = runComposeUiTest {
        val row = sessionRowState(
            session = session,
            ownerLabel = "Mercury",
            isWorking = true,
            isUnreadComplete = false,
            nowMillis = now,
        )
        setContent {
            MaterialTheme {
                SessionListScreen(state = SessionListState(rows = listOf(row), totalCount = 1), onRowClick = {})
            }
        }
        onNodeWithText("세션 목록 이관").assertIsDisplayed()
        // 폰 계측 테스트가 요구하는 표기와 같은 문자열이어야 한다.
        onNodeWithText("5 min. ago").assertIsDisplayed()
        onNodeWithText("Mercury").assertIsDisplayed()
    }
}
