package com.unsupportedpastels.hermesandroid.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.unsupportedpastels.hermesandroid.R
import androidx.compose.ui.unit.dp
import com.unsupportedpastels.ariel.ui.ConnectionDot as SharedConnectionDot
import com.unsupportedpastels.hermesandroid.gateway.AuthenticationState
import com.unsupportedpastels.hermesandroid.gateway.ConnectionState
import com.unsupportedpastels.ariel.core.connection.ConnectionDotPolicy
import com.unsupportedpastels.ariel.core.connection.ConnectionDotState

/** Maps the transport enums onto the transport-free dot policy. */
internal fun connectionDotState(
    connection: ConnectionState,
    authentication: AuthenticationState,
): ConnectionDotState = ConnectionDotPolicy.classify(
    connection = when (connection) {
        ConnectionState.Connected -> "connected"
        ConnectionState.Connecting -> "connecting"
        ConnectionState.Recovering -> "recovering"
        ConnectionState.Disconnected -> "disconnected"
    },
    authentication = if (authentication == AuthenticationState.SignInRequired) "sign_in_required" else "ok",
)

/** Renderer lives in :shared:ariel-ui so the desktop shell draws the identical dot. */
@Composable
internal fun ConnectionDot(
    state: ConnectionDotState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = connectionDotLabel(state)
    // Semantics blocks are not composable, so the formatted description is resolved here.
    val description = stringResource(R.string.connection_description, label)
    SharedConnectionDot(state = state, label = label, description = description, onClick = onClick, modifier = modifier)
}

/** Localized label; the resource is looked up here so tests read the same English text. */
@Composable
internal fun connectionDotLabel(state: ConnectionDotState): String = stringResource(
    when (state) {
        ConnectionDotState.Connected -> R.string.connection_connected
        ConnectionDotState.Connecting -> R.string.connection_connecting
        ConnectionDotState.Reconnecting -> R.string.connection_reconnecting
        ConnectionDotState.Disconnected -> R.string.connection_disconnected
        ConnectionDotState.SignInRequired -> R.string.connection_sign_in_required
    },
)

/**
 * What the dot means right now: server, version, credential state, and the one
 * action worth offering (retry). Full diagnostics live in Settings → System.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConnectionStatusSheet(
    state: ConnectionDotState,
    server: String?,
    serverVersion: String?,
    authentication: String?,
    connectionError: String?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    /** Diagnostics live in Settings → System; the sheet is one tap from it. */
    onOpenSystem: (() -> Unit)? = null,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(connectionDotLabel(state), style = MaterialTheme.typography.titleMedium)
            server?.takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            serverVersion?.takeIf(String::isNotBlank)?.let {
                Text("Hermes $it", style = MaterialTheme.typography.bodySmall)
            }
            authentication?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
            connectionError?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onRetry) { Text(stringResource(R.string.connection_retry)) }
                onOpenSystem?.let { open ->
                    TextButton(onClick = open) { Text(stringResource(R.string.connection_open_system)) }
                }
            }
        }
    }
}
