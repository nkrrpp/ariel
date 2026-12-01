package com.unsupportedpastels.hermesandroid.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Settings row for what a composer send does while a turn already runs. Two choices only, because
 * the owner exposes exactly two behaviours: follow its own `display.busy_input_mode`, or pin
 * `queued: true` and wait for the turn to end.
 */
@Composable
internal fun ComposerSendModeItem(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { DataStoreComposerSendPreferencesRepository(context) }
    val mode by repository.busySendMode.collectAsState(initial = BusySendMode.FollowServer)

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Sending while busy", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = mode == BusySendMode.FollowServer,
                onClick = {
                    scope.launch { repository.saveBusySendMode(BusySendMode.FollowServer) }
                },
                label = { Text("Server default") },
            )
            FilterChip(
                selected = mode == BusySendMode.Queue,
                onClick = {
                    scope.launch { repository.saveBusySendMode(BusySendMode.Queue) }
                },
                label = { Text("Queue") },
            )
        }
    }
}
