package com.unsupportedpastels.hermesandroid.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import com.unsupportedpastels.hermesandroid.R
import com.unsupportedpastels.hermesandroid.gateway.AuthenticationState
import com.unsupportedpastels.hermesandroid.gateway.ConnectionState
import com.unsupportedpastels.hermesandroid.gateway.HermesGatewaySnapshot
import com.unsupportedpastels.hermesandroid.gateway.LogsState
import com.unsupportedpastels.hermesandroid.gateway.McpState
import com.unsupportedpastels.hermesandroid.gateway.SkillsState

/**
 * Everything Settings → System / Logs / Skills / MCP needs from the connection layer, bundled so
 * the settings screens take one parameter instead of eight.
 */
data class SettingsOperations(
    val appVersion: String = "",
    val onRestartGateway: () -> Unit = {},
    val onLoadLogs: (file: String, level: String) -> Unit = { _, _ -> },
    val onLoadSkills: () -> Unit = {},
    val onLoadMcp: () -> Unit = {},
    val onSetMcpEnabled: (name: String, enabled: Boolean) -> Unit = { _, _ -> },
)

/** Plain-text bundle for a bug report; nothing here is generated away from the device. */
private fun diagnosticsReport(
    snapshot: HermesGatewaySnapshot,
    operations: SettingsOperations,
    serverAddress: String?,
): String = buildString {
    appendLine("app ${operations.appVersion.ifBlank { "unknown" }}")
    appendLine("server ${serverAddress ?: "not configured"} (${snapshot.serverVersion ?: "unknown"})")
    appendLine("connection ${snapshot.connectionState.name} / ${snapshot.authenticationState.name}")
    snapshot.connectionError?.let { appendLine("error $it") }
    if (snapshot.connectionTransitions.isNotEmpty()) {
        appendLine("-- transitions (newest first)")
        snapshot.connectionTransitions.take(8).forEach { appendLine(it.describe()) }
    }
    if (snapshot.sendTimings.isNotEmpty()) {
        appendLine("-- sends")
        snapshot.sendTimings.forEach { appendLine(it.describe()) }
    }
    if (snapshot.droppedSends.isNotEmpty()) {
        appendLine("-- refused sends")
        snapshot.droppedSends.forEach { appendLine(it.reason) }
    }
}

private fun AuthenticationState.label(): String = when (this) {
    AuthenticationState.Unknown -> "Unknown"
    AuthenticationState.NotRequired -> "Not required"
    AuthenticationState.SignInRequired -> "Sign in required"
    AuthenticationState.SigningIn -> "Signing in"
    AuthenticationState.Authenticated -> "Authenticated"
}

private fun ConnectionState.label(): String = when (this) {
    ConnectionState.Disconnected -> "Disconnected"
    ConnectionState.Connecting -> "Connecting"
    ConnectionState.Connected -> "Connected"
    ConnectionState.Recovering -> "Recovering"
}

@Composable
internal fun SystemSettingsSection(
    snapshot: HermesGatewaySnapshot,
    operations: SettingsOperations,
    serverAddress: String? = null,
) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val restart = snapshot.gatewayRestartState
    var confirmRestart by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .testTag("System settings"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.system_server), style = MaterialTheme.typography.titleMedium)
        SystemRow(stringResource(R.string.system_server), serverAddress ?: stringResource(R.string.system_not_configured))
        SystemRow(stringResource(R.string.system_version), snapshot.serverVersion ?: stringResource(R.string.system_unknown))
        SystemRow(stringResource(R.string.system_connection), snapshot.connectionState.label())
        SystemRow(stringResource(R.string.system_sign_in), snapshot.authenticationState.label())
        snapshot.signInRequiredReason?.let { SystemRow(stringResource(R.string.system_sign_in_state), it) }
        snapshot.authStage?.let { SystemRow(stringResource(R.string.system_last_step), it) }
        snapshot.authFailure?.let { failure ->
            SystemRow(stringResource(R.string.system_last_failure), failure)
        }
        if (snapshot.relayTargetLabel != null) {
            SystemRow(stringResource(R.string.system_relay), snapshot.relayTargetLabel!!)
        }
        if (snapshot.connectionTransitions.isNotEmpty()) {
            val dayAgo = System.currentTimeMillis() - 24L * 60L * 60L * 1_000L
            val lastDay = snapshot.connectionTransitions.filter { it.atMillis >= dayAgo }
            if (lastDay.isNotEmpty()) {
                // Counts, not prose: "3× sign-in required" names a token problem,
                // "11× recovering" names a transport one.
                SystemRow(
                    stringResource(R.string.system_last_24h),
                    lastDay.groupingBy { it.to }.eachCount().entries
                        .sortedByDescending { it.value }
                        .take(3)
                        .joinToString(" · ") { "${it.value}× ${it.key}" },
                )
            }
            snapshot.connectionTransitions.take(8).forEach { transition ->
                Text(
                    transition.describe(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        HorizontalDivider()
        Text(stringResource(R.string.system_app), style = MaterialTheme.typography.titleMedium)
        SystemRow(stringResource(R.string.system_version), operations.appVersion.ifBlank { stringResource(R.string.system_unknown) })
        // Where a "Sending" wait actually went: opening the runtime, uploading files, or
        // waiting for the host's acknowledgement.
        snapshot.sendTimings.firstOrNull()?.let { last ->
            SystemRow(stringResource(R.string.system_last_send), last.describe())
            snapshot.sendTimings.drop(1).take(2).forEach { earlier ->
                Text(
                    earlier.describe(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        TextButton(
            onClick = {
                // One blob for a bug report: state, history, timings, refusals.
                clipboard.setText(AnnotatedString(diagnosticsReport(snapshot, operations, serverAddress)))
            },
        ) { Text(stringResource(R.string.system_copy_diagnostics)) }
        if (snapshot.droppedSends.isNotEmpty()) {
            // Why a send did nothing: the local refusal reason, not a guess.
            SystemRow("Refused sends", "${snapshot.droppedSends.size} · ${snapshot.droppedSends.first().reason}")
        }
        ForkUpdateItem()

        HorizontalDivider()
        Text(stringResource(R.string.system_alerts), style = MaterialTheme.typography.titleMedium)
        Text(
            // No push channel: the app posts these itself, so Android's background
            // restrictions decide whether a finished turn can reach the phone.
            stringResource(R.string.system_alerts_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        HorizontalDivider()
        Text(stringResource(R.string.system_gateway), style = MaterialTheme.typography.titleMedium)
        if (restart.requested) {
            Text(stringResource(R.string.system_restart_requested))
        }
        restart.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = dropUnlessResumed { confirmRestart = true },
            enabled = !restart.running,
        ) {
            if (restart.running) {
                CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp))
            }
            Text(stringResource(R.string.system_restart_gateway))
        }
    }
    if (confirmRestart) {
        AlertDialog(
            onDismissRequest = { confirmRestart = false },
            title = { Text(stringResource(R.string.system_restart_title)) },
            text = { Text(stringResource(R.string.system_restart_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRestart = false
                        operations.onRestartGateway()
                    },
                ) { Text(stringResource(R.string.system_restart_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestart = false }) { Text(stringResource(R.string.system_cancel)) }
            },
        )
    }
}

@Composable
private fun SystemRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

private val LOG_FILES = listOf("agent" to "Agent", "errors" to "Errors", "gateway" to "Gateway")
private val LOG_LEVELS = listOf("ALL", "WARN", "ERROR")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LogsSettingsSection(
    state: LogsState,
    operations: SettingsOperations,
) {
    LaunchedEffect(state.file, state.level) {
        if (state.lines.isEmpty() && !state.loading) {
            operations.onLoadLogs(state.file, state.level)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .testTag("Logs settings"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LOG_FILES.forEach { (file, label) ->
                FilterChip(
                    selected = state.file == file,
                    onClick = { operations.onLoadLogs(file, state.level) },
                    label = { Text(label) },
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LOG_LEVELS.forEach { level ->
                FilterChip(
                    selected = state.level == level,
                    onClick = { operations.onLoadLogs(state.file, level) },
                    label = { Text(level) },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = dropUnlessResumed { operations.onLoadLogs(state.file, state.level) },
                enabled = !state.loading,
            ) { Text("Refresh") }
            if (state.loading) CircularProgressIndicator()
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Column(modifier = Modifier.fillMaxWidth()) {
            state.lines.takeLast(200).forEach { line ->
                Text(line, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (state.lines.isEmpty() && !state.loading && state.error == null) {
            Text("No lines yet.")
        }
    }
}

@Composable
internal fun SkillsSettingsSection(
    state: SkillsState,
    operations: SettingsOperations,
) {
    LaunchedEffect(Unit) {
        if (!state.loaded && !state.loading) operations.onLoadSkills()
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("Skills settings"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = dropUnlessResumed { operations.onLoadSkills() },
                enabled = !state.loading,
            ) { Text("Refresh") }
            if (state.loading) CircularProgressIndicator()
        }
        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
        }
        state.rows.forEach { skill ->
            ListItem(
                headlineContent = { Text(skill.name) },
                supportingContent = {
                    val detail = listOfNotNull(
                        skill.category,
                        skill.provenance,
                        if (!skill.enabled) "disabled" else null,
                    ).joinToString(" · ")
                    if (detail.isNotBlank()) Text(detail)
                },
            )
            HorizontalDivider()
        }
    }
}

@Composable
internal fun McpSettingsSection(
    state: McpState,
    operations: SettingsOperations,
) {
    LaunchedEffect(Unit) {
        if (!state.loaded && !state.loading) operations.onLoadMcp()
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("MCP settings"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = dropUnlessResumed { operations.onLoadMcp() },
                enabled = !state.loading,
            ) { Text("Refresh") }
            if (state.loading) CircularProgressIndicator()
        }
        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
        }
        state.rows.forEach { server ->
            ListItem(
                headlineContent = { Text(server.name) },
                supportingContent = {
                    val detail = listOfNotNull(server.transport, server.target).joinToString(" · ")
                    if (detail.isNotBlank()) Text(detail)
                },
                trailingContent = {
                    if (server.readOnly) {
                        Text("Plugin")
                    } else {
                        Switch(
                            checked = server.enabled,
                            enabled = state.busyServer == null,
                            onCheckedChange = { enabled ->
                                operations.onSetMcpEnabled(server.name, enabled)
                            },
                        )
                    }
                },
            )
            HorizontalDivider()
        }
        if (state.rows.isEmpty() && !state.loading && state.error == null && state.loaded) {
            Text("No MCP servers configured.", modifier = Modifier.padding(16.dp))
        }
    }
}
