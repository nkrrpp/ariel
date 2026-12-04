package com.unsupportedpastels.hermesandroid.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unsupportedpastels.hermesandroid.R
import com.unsupportedpastels.hermesandroid.watch.StoredWatch
import com.unsupportedpastels.hermesandroid.watch.WatchScheduler
import com.unsupportedpastels.hermesandroid.watch.WatchStore
import com.unsupportedpastels.mercury.core.watch.WatchConditionType

/**
 * The smallest useful watch surface: a badge on the session toolbar while a
 * watch exists, and a sheet listing this session's watches with a single
 * action to remove one. Registration itself belongs to the model tag; manual
 * creation is deliberately absent.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SessionWatchesAction(sessionId: String) {
    val context = LocalContext.current
    val store = remember(context) { WatchStore.get(context) }
    val watches by store.watches.collectAsState()
    val sessionWatches = watches.filter { it.sessionId == sessionId }
    val activeCount = sessionWatches.count { !it.finished }
    var showSheet by remember(sessionId) { mutableStateOf(false) }

    if (sessionWatches.isEmpty()) return

    val openLabel = stringResource(R.string.watch_list_open)
    IconButton(
        onClick = { showSheet = true },
        modifier = Modifier.semantics {
            contentDescription = openLabel
        },
    ) {
        BadgedBox(
            badge = {
                if (activeCount > 0) {
                    Badge { Text(activeCount.toString()) }
                }
            },
        ) {
            Icon(Icons.Outlined.NotificationsActive, contentDescription = null)
        }
    }

    if (showSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            WatchList(
                watches = sessionWatches.sortedBy { it.createdAtMillis },
                onRemove = { watch ->
                    WatchScheduler.cancelReminder(context, watch)
                    store.remove(watch.id)
                },
            )
        }
    }
}

@Composable
private fun WatchList(
    watches: List<StoredWatch>,
    onRemove: (StoredWatch) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            stringResource(R.string.watch_list_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        if (watches.isEmpty()) {
            Text(
                stringResource(R.string.watch_list_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        watches.forEachIndexed { index, watch ->
            if (index > 0) HorizontalDivider()
            WatchRow(watch = watch, onRemove = { onRemove(watch) })
        }
    }
}

@Composable
private fun WatchRow(watch: StoredWatch, onRemove: () -> Unit) {
    val status = when {
        watch.finished && watch.error != null -> R.string.watch_list_failed
        watch.finished -> R.string.watch_list_completed
        else -> R.string.watch_list_waiting
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                watch.label,
                style = MaterialTheme.typography.bodyMedium,
            )
            val note = when (watch.conditionType) {
                WatchConditionType.RemindAt -> watch.note
                else -> watch.error
            }
            Text(
                listOfNotNull(stringResource(status), note?.takeIf(String::isNotBlank))
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onRemove) {
            Text(stringResource(R.string.watch_list_remove))
        }
    }
}
