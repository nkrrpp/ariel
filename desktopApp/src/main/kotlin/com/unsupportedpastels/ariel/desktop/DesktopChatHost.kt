package com.unsupportedpastels.ariel.desktop

import com.unsupportedpastels.hermesandroid.connection.ServerOrigin
import com.unsupportedpastels.hermesandroid.connection.configureHermesHttpClient
import com.unsupportedpastels.hermesandroid.gateway.HermesChatConnection
import com.unsupportedpastels.hermesandroid.gateway.HermesChatGateway
import com.unsupportedpastels.hermesandroid.gateway.KtorChatWebSocketFactory
import com.unsupportedpastels.hermesandroid.gateway.KtorWsTicketClient
import com.unsupportedpastels.hermesandroid.gateway.RuntimeSessionId
import com.unsupportedpastels.hermesandroid.app.DurableSessionId
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession

/**
 * 데스크톱의 라이브 세션 연결. 전사 읽기는 HTTP 로 하고, 전송만 게이트웨이 소켓을 쓴다.
 * 이 클래스는 창 하나에 하나씩 붙는다(세션을 바꾸면 이전 연결을 닫는다).
 */
internal class DesktopChatHost(
  private val server: String,
  private val token: String?,
  private val profile: String,
) : AutoCloseable {
  private val http = HttpClient(CIO) {
    configureHermesHttpClient()
    install(WebSockets)
  }
  private var connection: HermesChatConnection? = null
  private var runtimeSessionId: RuntimeSessionId? = null

  /** Durable 세션을 런타임에 붙이고, 전송에 쓸 런타임 id 를 돌려준다. */
  suspend fun open(durableSessionId: DurableSessionId): RuntimeSessionId {
    closeConnection()
    val connected = HermesChatGateway(
      origin = ServerOrigin.parse(server),
      accessToken = token.orEmpty(),
      ticketClient = KtorWsTicketClient(http),
      socketFactory = KtorChatWebSocketFactory(http),
    ).connect()
    val resumed = connected.resume(durableSessionId, profile)
    connection = connected
    runtimeSessionId = resumed.runtimeSessionId
    return resumed.runtimeSessionId
  }

  suspend fun send(text: String) {
    val connected = connection ?: error("연결이 없습니다")
    val runtime = runtimeSessionId ?: error("런타임 세션이 없습니다")
    connected.submitPrompt(runtime, text)
  }

  private suspend fun closeConnection() {
    runCatching { connection?.close() }
    connection = null
    runtimeSessionId = null
  }

  override fun close() {
    runCatching { http.close() }
  }
}
