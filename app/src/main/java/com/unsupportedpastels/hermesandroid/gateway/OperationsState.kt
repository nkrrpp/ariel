package com.unsupportedpastels.hermesandroid.gateway

/** One installed skill, as listed by Settings → Skills (read-only). */
data class SkillRow(
    val name: String,
    val description: String? = null,
    val category: String? = null,
    val enabled: Boolean = true,
    val provenance: String? = null,
    val usage: Int = 0,
)

/** One configured MCP server; [readOnly] marks plugin-provided rows the app cannot toggle. */
data class McpServerRow(
    val name: String,
    val transport: String? = null,
    val target: String? = null,
    val enabled: Boolean = true,
    val readOnly: Boolean = false,
)

data class LogsState(
    val file: String = "agent",
    val level: String = "ALL",
    val lines: List<String> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val loadedAt: Long? = null,
)

data class SkillsState(
    val rows: List<SkillRow> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val loaded: Boolean = false,
)

data class McpState(
    val rows: List<McpServerRow> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val loaded: Boolean = false,
    val busyServer: String? = null,
)

data class GatewayRestartState(
    val running: Boolean = false,
    val error: String? = null,
    val requested: Boolean = false,
)
