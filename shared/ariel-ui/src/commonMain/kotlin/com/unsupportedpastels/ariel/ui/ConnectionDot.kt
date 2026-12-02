package com.unsupportedpastels.ariel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unsupportedpastels.ariel.core.connection.ConnectionDotState

/** Colour for one dot state; the dot is the only always-visible status. */
public fun connectionDotColor(state: ConnectionDotState): Color = when (state) {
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

/**
 * Connection status as a single dot in the top bar, identical on Home and in a
 * session. Labels arrive as parameters: the strings stay with each platform's
 * resource system, only the layout and colour are shared.
 */
@Composable
public fun ConnectionDot(
    state: ConnectionDotState,
    label: String,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(connectionDotColor(state), CircleShape)
                .semantics { contentDescription = label },
        )
    }
}
