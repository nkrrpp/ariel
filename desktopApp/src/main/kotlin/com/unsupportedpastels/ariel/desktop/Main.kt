package com.unsupportedpastels.ariel.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.unsupportedpastels.ariel.ui.SessionListScreen
import com.unsupportedpastels.ariel.ui.SessionListState
import com.unsupportedpastels.ariel.ui.model.SessionSummary
import com.unsupportedpastels.ariel.ui.model.validProjectWorkspacePath
import com.unsupportedpastels.ariel.ui.sessionRowState
import com.unsupportedpastels.hermesandroid.connection.HttpHermesConnectionClient
import com.unsupportedpastels.hermesandroid.gateway.ChatMessage
import com.unsupportedpastels.hermesandroid.gateway.ChatSessionSnapshot
import com.unsupportedpastels.hermesandroid.ui.TranscriptTimeline
import com.unsupportedpastels.hermesandroid.connection.ServerOrigin
import com.unsupportedpastels.hermesandroid.connection.configureHermesHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * ariel for desktop. Only the window, the HTTP engine and the token source live here; the
 * session list, its rows and the transport stack come from the shared modules the phone uses.
 *
 * Settings come from the environment so the shell needs no settings screen yet:
 *   ARIEL_SERVER=https://your-host   ARIEL_TOKEN=<native bearer token>   ARIEL_PROFILE=default
 */
fun main() = application {
  Window(onCloseRequest = ::exitApplication, title = "ariel") {
    var settings by remember { mutableStateOf(DesktopSettingsStore.load()) }
    var sessions by remember { mutableStateOf<List<SessionSummary>>(emptyList()) }
    var total by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var reload by remember { mutableStateOf(0) }
    var selected by remember { mutableStateOf<SessionSummary?>(null) }
    var transcript by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var transcriptLoading by remember { mutableStateOf(false) }
    var transcriptError by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var sendError by remember { mutableStateOf<String?>(null) }
    val chatHost = remember(settings) {
      DesktopChatHost(
        server = settings.server.orEmpty(),
        token = settings.token,
        profile = settings.profile,
      )
    }
    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(reload, settings) {
      loading = true
      error = null
      val missing = settings.missing()
      if (missing != null) {
        loading = false
        error = missing
        return@LaunchedEffect
      }
      val client = HttpClient(CIO) { configureHermesHttpClient() }
      try {
        val connection = HttpHermesConnectionClient(client)
        val origin = ServerOrigin.parse(settings.server!!)
        val page = connection.loadSessionsPageForProfile(
          serverOrigin = origin,
          accessToken = settings.token,
          profile = settings.profile,
          limit = 200,
        )
        sessions = page.sessions
        total = page.total
        nowMillis = System.currentTimeMillis()
      } catch (failure: Exception) {
        error = failure.message ?: failure::class.simpleName ?: "Connection failed"
      } finally {
        client.close()
        loading = false
      }
    }

    LaunchedEffect(selected?.id, settings) {
      val current = selected ?: return@LaunchedEffect
      if (settings.missing() != null) return@LaunchedEffect
      transcriptLoading = true
      transcriptError = null
      transcript = emptyList()
      val client = HttpClient(CIO) { configureHermesHttpClient() }
      val connection = HttpHermesConnectionClient(client)
      val origin = ServerOrigin.parse(settings.server!!)
      try {
        transcript = connection.loadTranscript(
          serverOrigin = origin,
          accessToken = settings.token,
          durableSessionId = current.id,
          profile = settings.profile,
        )
        transcriptLoading = false
        // 턴이 도는 동안에도 화면이 따라가도록 주기적으로 다시 읽는다.
        while (true) {
          delay(2_500)
          transcript = runCatching {
            connection.loadTranscript(
              serverOrigin = origin,
              accessToken = settings.token,
              durableSessionId = current.id,
              profile = settings.profile,
            )
          }.getOrElse { transcript }
        }
      } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
      } catch (failure: Exception) {
        transcriptError = failure.message ?: failure::class.simpleName ?: "Could not load the transcript"
      } finally {
        client.close()
        transcriptLoading = false
      }
    }

    LaunchedEffect(selected?.id, settings) {
      val current = selected ?: return@LaunchedEffect
      if (settings.missing() != null) return@LaunchedEffect
      sendError = null
      runCatching { chatHost.open(current.id) }
        .onFailure { sendError = it.message ?: "Could not open the session" }
    }

    val scope = rememberCoroutineScope()

    val rows = sessions.map { session ->
      sessionRowState(
        session = session,
        ownerLabel = session.projectId?.value ?: settings.profile,
        isWorking = false,
        isUnreadComplete = false,
        nowMillis = nowMillis,
        isCurrentController = session.id == selected?.id,
      )
    }

    val mediaHttp = remember(settings) { HttpClient(CIO) { configureHermesHttpClient() } }
    val loadManagedImage: suspend (String) -> ByteArray = { path ->
      val server = settings.server
      if (server.isNullOrBlank()) {
        throw IllegalStateException("서버 주소가 없습니다")
      }
      HttpHermesConnectionClient(mediaHttp).downloadManagedImage(
        serverOrigin = ServerOrigin.parse(server),
        accessToken = settings.token,
        path = path,
      )
    }

    MaterialTheme {
      Surface(modifier = Modifier.fillMaxSize()) {
        DesktopMarkdownMedia(loadManagedImage = loadManagedImage) {
        val missing = settings.missing()
        if (missing != null) {
          DesktopSetupForm(
            initial = settings,
            onSave = { updated ->
              DesktopSettingsStore.save(updated)
              settings = updated
              reload++
            },
          )
        } else {
        Row(modifier = Modifier.fillMaxSize()) {
          Box(modifier = Modifier.weight(1f)) {
            SessionListScreen(
              state = SessionListState(
                rows = rows,
                totalCount = total,
                isLoading = loading,
                error = error,
              ),
              onRowClick = { id -> selected = sessions.firstOrNull { it.id.value == id } },
              onRetry = { reload++ },
            )
          }
          VerticalDivider()
          Column(modifier = Modifier.weight(1f).padding(24.dp)) {
            val current = selected
            if (current == null) {
              Text("Select a session", style = MaterialTheme.typography.titleMedium)
              Text(
                settings.describe(),
                modifier = Modifier.padding(top = 8.dp),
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
                listOfNotNull(current.model, current.messageCount?.let { "$it messages" })
                  .joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(bottom = 12.dp),
              )
              when {
                transcriptLoading -> Text(
                  "Loading transcript…",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                transcriptError != null -> Text(
                  transcriptError!!,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.error,
                )
                transcript.isEmpty() -> Text(
                  "No messages yet",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> TranscriptTimeline(
                  chat = ChatSessionSnapshot(messages = transcript),
                  sessionKey = current.id.value,
                  modifier = Modifier.weight(1f).fillMaxWidth(),
                  // 데스크톱은 아직 관리 이미지 전송기를 붙이지 않았다: 렌더러 슬롯이 비어 있어
                  // 이미지 블록 자체가 그려지지 않으므로 이 로더는 호출되지 않는다.
                  onLoadManagedImage = {
                    throw IllegalStateException("Managed images are not wired on desktop")
                  },
                )
              }

              sendError?.let { message ->
                Text(
                  message,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.error,
                )
              }
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
              ) {
                OutlinedTextField(
                  value = draft,
                  onValueChange = { draft = it },
                  modifier = Modifier.weight(1f),
                  placeholder = { Text("메시지 입력") },
                  enabled = !sending,
                )
                Button(
                  onClick = {
                    val text = draft.trim()
                    if (text.isNotEmpty() && !sending) {
                      sending = true
                      sendError = null
                      scope.launch {
                        runCatching { chatHost.send(text) }
                          .onSuccess { draft = "" }
                          .onFailure { sendError = it.message ?: "Could not send" }
                        sending = false
                      }
                    }
                  },
                  enabled = !sending && draft.isNotBlank(),
                  modifier = Modifier.padding(start = 8.dp),
                ) {
                  Text(if (sending) "보내는 중…" else "보내기")
                }
              }
            }
          }
        }
        }
        }
      }
    }
  }
}

/** Where the desktop shell gets its connection settings until it grows a settings screen. */
internal data class DesktopSettings(
  val server: String?,
  val token: String?,
  val profile: String,
) {
  fun missing(): String? = when {
    server.isNullOrBlank() -> "서버 주소를 입력하세요"
    token.isNullOrBlank() -> "접속 토큰을 입력하세요"
    else -> null
  }

  fun describe(): String {
    val host = server?.takeIf(String::isNotBlank) ?: "(no server)"
    val tokenState = if (token.isNullOrBlank()) "no token" else "token set"
    return "server: $host · profile: $profile · $tokenState"
  }

  companion object {
    fun fromEnvironment(): DesktopSettings = DesktopSettings(
      server = System.getenv("ARIEL_SERVER"),
      token = System.getenv("ARIEL_TOKEN"),
      profile = System.getenv("ARIEL_PROFILE")?.takeIf(String::isNotBlank) ?: "default",
    )
  }
}