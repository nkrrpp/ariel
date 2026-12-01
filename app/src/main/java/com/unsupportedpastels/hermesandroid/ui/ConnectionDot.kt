package com.unsupportedpastels.hermesandroid.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.unsupportedpastels.hermesandroid.R
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unsupportedpastels.hermesandroid.gateway.AuthenticationState
import com.unsupportedpastels.hermesandroid.gateway.ConnectionState
import com.unsupportedpastels.mercury.core.connection.ConnectionDotPolicy
import com.unsupportedpastels.mercury.core.connection.ConnectionDotState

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

/** Colour and label for one dot state; the dot is the only always-visible status. */
internal fun connectionDotColor(state: ConnectionDotState): Color = when (state) {
    // Green says "awake and ready to take a message", which grey never did: grey read
    // as idle/offline right next to amber (retrying) and red (unreachable).
    ConnectionDotState.Connected -> Color(0xFF22C55E)
    // A cold open: neither ready nor broken yet, so a calm grey beats a false amber.
    ConnectionDotState.Connecting -> Color(0xFF94A3B8)
    ConnectionDotState.Reconnecting -> Color(0xFFD9A521)
    ConnectionDotState.Disconnected -> Color(0xFFDC2626)
    // Violet, not orange: amber already means "retrying", and two warm hues a shade apart
    // are indistinguishable on a 10dp dot.
    ConnectionDotState.SignInRequired -> Color(0xFF7C3AED)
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
 * Connection status as a single dot in the top bar, identical on Home and in a
 * session. Activity/steps stay in the composer line; this dot answers only "can we
 * reach the host right now", and tapping it opens the details.
 */
@Composable
internal fun ConnectionDot(
    state: ConnectionDotState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = connectionDotLabel(state)
    // Semantics blocks are not composable, so the formatted description is resolved here.
    val description = stringResource(R.string.connection_description, label)
    Box(
        modifier = modifier
            .size(40.dp)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(connectionDotColor(state), CircleShape)
                .semantics { contentDescription = label },
        )
    }
}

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
