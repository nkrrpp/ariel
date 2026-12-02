package com.unsupportedpastels.ariel.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.unsupportedpastels.ariel.ui.SessionListScreen
import com.unsupportedpastels.ariel.ui.SessionListState
import com.unsupportedpastels.ariel.ui.model.DurableSessionId
import com.unsupportedpastels.ariel.ui.model.SessionSummary
import com.unsupportedpastels.ariel.ui.model.validProjectWorkspacePath
import com.unsupportedpastels.ariel.ui.sessionRowState

/**
 * The desktop shell renders the shared session list over sample rows; the transport layer
 * (gateway snapshot, polling) is still Android-only and is the next slice. Layout, row
 * drawing and paging behaviour are the phone's own composables.
 */
fun main() = application {
  Window(onCloseRequest = ::exitApplication, title = "ariel") {
    var selected by remember { mutableStateOf<SessionSummary?>(null) }
    val now = remember { 1_760_000_000_000L }
    val sessions = remember { sampleSessions() }
    val rows = remember(selected) {
      sessions.map { session ->
        sessionRowState(
          session = session,
          ownerLabel = session.projectId?.value ?: "No project",
          isWorking = session.id.value == "s-2",
          isUnreadComplete = false,
          nowMillis = now,
          isCurrentController = session.id == selected?.id,
        )
      }
    }
    MaterialTheme {
      Surface(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxSize()) {
          Box(modifier = Modifier.weight(1f)) {
            SessionListScreen(
              state = SessionListState(rows = rows, totalCount = rows.size),
              onRowClick = { id -> selected = sessions.firstOrNull { it.id.value == id } },
            )
          }
          VerticalDivider()
          Column(modifier = Modifier.weight(1f).padding(24.dp)) {
            val current = selected
            if (current == null) {
              Text("Select a session", style = MaterialTheme.typography.titleMedium)
              Text(
                "The transcript screen lands with the transport slice.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            } else {
              Text(current.title, style = MaterialTheme.typography.headlineSmall)
              Text(
                validProjectWorkspacePath(current.workspacePath) ?: "No workspace",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                "${current.messageCount} messages · ${current.model}",
                style = MaterialTheme.typography.bodyMedium,
              )
              Text(
                current.preview.orEmpty(),
                modifier = Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.bodyMedium,
              )
            }
          }
        }
      }
    }
  }
}

private fun sampleSessions(): List<SessionSummary> = listOf(
  SessionSummary(
    id = DurableSessionId("s-1"),
    title = "데스크톱 셸 정리",
    projectId = null,
    workspacePath = "/workspace/ariel",
    preview = "공유 모듈에서 행을 그린다",
    lastActiveEpochSeconds = 1_759_999_400.0,
    messageCount = 24,
    model = "deepseek-v4.1",
    profile = "default",
  ),
  SessionSummary(
    id = DurableSessionId("s-2"),
    title = "세션 목록 이관",
    projectId = null,
    workspacePath = "/workspace/ariel",
    preview = "RecentSessionsScreen 이 공유 화면을 호출한다",
    lastActiveEpochSeconds = 1_759_998_800.0,
    messageCount = 7,
    model = "deepseek-v4.1",
  ),
  SessionSummary(
    id = DurableSessionId("s-3"),
    title = "초안: 알림 정리",
    projectId = null,
    workspacePath = null,
    isLocalDraft = true,
    lastActiveEpochSeconds = 1_759_900_000.0,
  ),
)
