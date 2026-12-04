package com.unsupportedpastels.hermesandroid.watch

import android.content.Context
import com.unsupportedpastels.hermesandroid.app.DurableSessionId
import com.unsupportedpastels.hermesandroid.connection.DataStoreServerSettingsRepository
import com.unsupportedpastels.hermesandroid.connection.EncryptedHermesCookieStorage
import com.unsupportedpastels.hermesandroid.connection.EncryptedNativeTokenStore
import com.unsupportedpastels.hermesandroid.connection.HttpHermesNativeRefreshClient
import com.unsupportedpastels.hermesandroid.connection.NativeTokenSet
import com.unsupportedpastels.hermesandroid.connection.ServerOrigin
import com.unsupportedpastels.hermesandroid.connection.ServerSettingsState
import com.unsupportedpastels.hermesandroid.connection.configureHermesHttpClient
import com.unsupportedpastels.hermesandroid.gateway.HERMES_CHAT_MAX_FRAME_BYTES
import com.unsupportedpastels.hermesandroid.gateway.HermesChatGateway
import com.unsupportedpastels.hermesandroid.gateway.HermesChatUnauthorizedException
import com.unsupportedpastels.hermesandroid.gateway.KtorChatWebSocketFactory
import com.unsupportedpastels.hermesandroid.gateway.KtorWsTicketClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/** Result of delivering an automatic watch wake into the Hermes session. */
sealed interface WakeResult {
    data object Sent : WakeResult

    /** Authentication needs the user; retrying with the same credential cannot help. */
    data class NeedsSignIn(val reason: String) : WakeResult

    data class Failed(val reason: String) : WakeResult
}

/**
 * Sends the automatic "watch finished" prompt through the same ticketed chat
 * path the UI uses, without an Activity.
 *
 * The socket is owned by the view model while the app is open, so a worker
 * cannot borrow it. This sender therefore opens its own short-lived
 * connection with the stored origin and credential, resumes the durable
 * session, submits one prompt, and closes. Nothing is cached between runs.
 */
class WakeMessageSender(
    private val context: Context,
) {
    suspend fun send(durableSessionId: DurableSessionId, text: String): WakeResult =
        withContext(Dispatchers.IO) {
            val origin = activeOrigin() ?: return@withContext WakeResult.NeedsSignIn("no server")
            val tokenStore = EncryptedNativeTokenStore(context)
            var tokens = tokenStore.load(origin)
            if (tokens != null && tokenIsStale(tokens)) {
                tokens = refresh(origin, tokens) ?: tokens
            }
            val first = deliver(origin, tokens, durableSessionId, text)
            if (first is WakeResult.NeedsSignIn && tokens != null && tokens.provider != "basic") {
                val refreshed = refresh(origin, tokens)
                if (refreshed != null) {
                    return@withContext deliver(origin, refreshed, durableSessionId, text)
                }
            }
            first
        }

    private suspend fun activeOrigin(): ServerOrigin? {
        val repository = DataStoreServerSettingsRepository(context)
        val state = withTimeoutOrNull(ORIGIN_LOAD_TIMEOUT_MILLIS) {
            repository.states.first { it is ServerSettingsState.Ready }
        }
        return (state as? ServerSettingsState.Ready)?.activeOrigin
    }

    private fun tokenIsStale(tokens: NativeTokenSet): Boolean =
        tokens.provider != "basic" &&
            tokens.expiresAt > 0 &&
            tokens.expiresAt * 1_000L <= System.currentTimeMillis() + REFRESH_SKEW_MILLIS

    private suspend fun refresh(origin: ServerOrigin, tokens: NativeTokenSet): NativeTokenSet? {
        if (tokens.refreshToken.isBlank() || tokens.provider.isBlank()) return null
        val client = HttpClient(CIO) { configureHermesHttpClient() }
        return try {
            val refreshed = HttpHermesNativeRefreshClient(client)
                .refresh(origin, tokens.refreshToken, tokens.provider)
            EncryptedNativeTokenStore(context).save(origin, refreshed)
            refreshed
        } catch (_: Exception) {
            null
        } finally {
            client.close()
        }
    }

    private suspend fun deliver(
        origin: ServerOrigin,
        tokens: NativeTokenSet?,
        durableSessionId: DurableSessionId,
        text: String,
    ): WakeResult {
        val httpClient = HttpClient(CIO) {
            configureHermesHttpClient()
            install(HttpCookies) {
                storage = EncryptedHermesCookieStorage(context)
            }
            install(WebSockets) {
                maxFrameSize = HERMES_CHAT_MAX_FRAME_BYTES.toLong()
                pingIntervalMillis = 30_000L
            }
        }
        var connection: com.unsupportedpastels.hermesandroid.gateway.HermesChatConnection? = null
        return try {
            withTimeout(DELIVER_TIMEOUT_MILLIS) {
                val opened = HermesChatGateway(
                    origin = origin,
                    accessToken = tokens?.accessToken.orEmpty(),
                    ticketClient = KtorWsTicketClient(httpClient),
                    socketFactory = KtorChatWebSocketFactory(httpClient),
                ).connect()
                connection = opened
                val resumed = opened.resume(durableSessionId)
                opened.submitPrompt(resumed.runtimeSessionId, text)
                WakeResult.Sent
            }
        } catch (error: HermesChatUnauthorizedException) {
            WakeResult.NeedsSignIn("sign-in required")
        } catch (error: Exception) {
            WakeResult.Failed(error.message?.take(200) ?: "connection failed")
        } finally {
            runCatching { connection?.close() }
            httpClient.close()
        }
    }

    private companion object {
        const val ORIGIN_LOAD_TIMEOUT_MILLIS = 5_000L
        const val DELIVER_TIMEOUT_MILLIS = 60_000L
        const val REFRESH_SKEW_MILLIS = 60_000L
    }
}
