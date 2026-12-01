package com.unsupportedpastels.hermesandroid.connection

import com.unsupportedpastels.hermesandroid.gateway.McpServerRow
import com.unsupportedpastels.hermesandroid.gateway.SkillRow
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Read-only (plus MCP toggle and gateway restart) calls behind Settings → System / Logs / Skills /
 * MCP. All of them are plain dashboard REST endpoints, so the app needs no new protocol surface.
 */
internal class HermesOpsClient(
    private val client: HttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun logs(
        origin: ServerOrigin,
        accessToken: String?,
        file: String,
        lines: Int,
        level: String?,
    ): List<String> {
        val response = client.get("${origin.value}/api/logs") {
            hermesAuth(accessToken)
            parameter("file", file)
            parameter("lines", lines.coerceIn(1, 500))
            level?.takeIf { it.isNotBlank() && !it.equals("ALL", ignoreCase = true) }
                ?.let { parameter("level", it) }
        }
        val body = response.readMustSucceed("logs")
        return runCatching { json.decodeFromString<LogsPayload>(body).lines }.getOrDefault(emptyList())
    }

    suspend fun skills(
        origin: ServerOrigin,
        accessToken: String?,
        profile: String,
    ): List<SkillRow> {
        val response = client.get("${origin.value}/api/skills") {
            hermesAuth(accessToken)
            if (profile.isNotBlank()) parameter("profile", profile)
        }
        val body = response.readMustSucceed("skills")
        return runCatching {
            json.decodeFromString<List<SkillPayload>>(body).map { it.toRow() }
        }.getOrDefault(emptyList())
    }

    suspend fun mcpServers(
        origin: ServerOrigin,
        accessToken: String?,
        profile: String,
    ): List<McpServerRow> {
        val response = client.get("${origin.value}/api/mcp/servers") {
            hermesAuth(accessToken)
            if (profile.isNotBlank()) parameter("profile", profile)
        }
        val body = response.readMustSucceed("MCP servers")
        return runCatching {
            json.decodeFromString<McpServersPayload>(body).servers.map { it.toRow() }
        }.getOrDefault(emptyList())
    }

    suspend fun setMcpServerEnabled(
        origin: ServerOrigin,
        accessToken: String?,
        profile: String,
        name: String,
        enabled: Boolean,
    ) {
        val response = client.put("${origin.value}/api/mcp/servers/$name/enabled") {
            hermesAuth(accessToken)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(McpEnabledPayload(enabled, profile.takeIf(String::isNotBlank))))
        }
        response.readMustSucceed("MCP toggle")
    }

    suspend fun restartGateway(
        origin: ServerOrigin,
        accessToken: String?,
        profile: String,
    ) {
        val response = client.post("${origin.value}/api/gateway/restart") {
            hermesAuth(accessToken)
            if (profile.isNotBlank()) parameter("profile", profile)
        }
        response.readMustSucceed("gateway restart")
    }

    private suspend fun HttpResponse.readMustSucceed(what: String): String {
        val body = readBodyTextBounded()
        if (!status.isSuccess()) {
            if (status.value == 401 || status.value == 403) {
                throw HermesAuthenticationRejectedException("Hermes $what require sign-in")
            }
            throw HermesConnectionException("Hermes $what returned HTTP ${status.value}")
        }
        return body
    }
}

@Serializable
private data class LogsPayload(
    val file: String = "",
    val lines: List<String> = emptyList(),
)

@Serializable
private data class SkillPayload(
    val name: String = "",
    val description: String? = null,
    val category: String? = null,
    val enabled: Boolean = true,
    val provenance: String? = null,
    val usage: Int = 0,
) {
    fun toRow(): SkillRow = SkillRow(
        name = name,
        description = description?.takeIf(String::isNotBlank),
        category = category?.takeIf(String::isNotBlank),
        enabled = enabled,
        provenance = provenance,
        usage = usage,
    )
}

@Serializable
private data class McpServersPayload(
    val servers: List<McpServerPayload> = emptyList(),
)

@Serializable
private data class McpServerPayload(
    val name: String = "",
    val transport: String? = null,
    val url: String? = null,
    val command: String? = null,
    val enabled: Boolean = true,
    val source: String? = null,
    val plugin: String? = null,
) {
    fun toRow(): McpServerRow = McpServerRow(
        name = name,
        transport = transport,
        target = url?.takeIf(String::isNotBlank) ?: command,
        enabled = enabled,
        readOnly = plugin != null,
    )
}
@Serializable
private data class McpEnabledPayload(
    val enabled: Boolean,
    val profile: String? = null,
)
