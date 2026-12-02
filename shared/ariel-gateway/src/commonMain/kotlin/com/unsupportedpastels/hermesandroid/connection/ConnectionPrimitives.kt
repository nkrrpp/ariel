package com.unsupportedpastels.hermesandroid.connection

import com.unsupportedpastels.ariel.ui.model.DurableSessionId
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readRemaining
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// 데스크톱 셸과 앱이 함께 쓰는 전송 계층의 밑바닥 조각들. 원래 :app 의
// HermesConnectionClient.kt 안에 있던 것을 그대로 옮겼다(패키지 유지 → 호출부 무변경).

open class HermesConnectionException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

class HermesResponseBodyTooLargeException :
    HermesConnectionException("Hermes response body was too large")

const val MAX_RESPONSE_BODY_BYTES: Int = 64 * 1024
const val MAX_SPEECH_RESPONSE_BODY_BYTES: Int = 8 * 1024 * 1024

@Serializable
data class HermesAuthProvider(
    val name: String,
    @SerialName("display_name") val displayName: String = name,
    @SerialName("supports_password") val supportsPassword: Boolean = false,
)

data class SessionSearchResult(
    val sessionId: DurableSessionId,
    val title: String,
    val snippet: String,
    val role: String? = null,
)

enum class SessionBulkDeleteCapability {
    Unknown,
    Supported,
    Unsupported,
}

suspend fun HttpResponse.readBodyTextBounded(
    maxBytes: Int = MAX_RESPONSE_BODY_BYTES,
): String {
    require(maxBytes in 1..MAX_SPEECH_RESPONSE_BODY_BYTES)
    val channel = bodyAsChannel()
    return try {
        val source = channel.readRemaining(maxBytes + 1L)
        try {
            val bytes = ByteArray(maxBytes + 1)
            var count = 0
            while (!source.exhausted()) {
                val read = source.readAtMostTo(bytes, count, bytes.size)
                if (read <= 0) break
                count += read
                if (count > maxBytes) {
                    throw HermesResponseBodyTooLargeException()
                }
            }
            if (count > maxBytes) {
                throw HermesResponseBodyTooLargeException()
            }
            String(bytes, 0, count, Charsets.UTF_8)
        } finally {
            source.close()
        }
    } finally {
        channel.cancel(null)
    }
}
