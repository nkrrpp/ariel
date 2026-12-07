package com.unsupportedpastels.hermesandroid.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.unsupportedpastels.hermesandroid.app.DelegatedSubagent
import com.unsupportedpastels.hermesandroid.app.DelegationStatus
import com.unsupportedpastels.mercury.core.delegation.delegationBadgeLabel
import com.unsupportedpastels.mercury.core.delegation.delegationElapsedLabel
import kotlinx.coroutines.delay

/**
 * Title-bar badge for the session's delegation roster. The label comes from
 * [delegationBadgeLabel] (count, or `Paused…`), so an empty roster renders
 * nothing instead of an empty control.
 */
@Composable
internal fun DelegationHeaderBadge(
    status: DelegationStatus,
    onClick: () -> Unit,
) {
    val label = delegationBadgeLabel(status.active.size, status.paused) ?: return
    TextButton(
        onClick = onClick,
        modifier = Modifier.semantics {
            contentDescription = "Subagents: $label"
        },
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * Roster sheet: one row per delegated child with its goal, host-reported
 * status and elapsed time. Rows stay read-only except for interrupt, which the
 * gateway owns; elapsed text ticks once a second while the sheet is open.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SessionDelegationSheet(
    status: DelegationStatus,
    onInterruptSubagent: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var nowEpochSeconds by remember { mutableLongStateOf(currentEpochSeconds()) }
    LaunchedEffect(status.active.size, status.paused) {
        while (status.active.isNotEmpty()) {
            nowEpochSeconds = currentEpochSeconds()
            delay(1_000L)
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                if (status.paused) "Subagents · paused" else "Subagents",
                style = MaterialTheme.typography.titleMedium,
            )
            if (status.active.isEmpty()) {
                Text(
                    "No delegated work running.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(status.active, key = { it.subagentId }) { subagent ->
                        SubagentRosterRow(
                            subagent = subagent,
                            nowEpochSeconds = nowEpochSeconds,
                            loading = status.actionLoading,
                            onInterrupt = { onInterruptSubagent(subagent.subagentId) },
                        )
                        HorizontalDivider()
                    }
                }
            }
            status.error?.let { error ->
                Text(
                    error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun SubagentRosterRow(
    subagent: DelegatedSubagent,
    nowEpochSeconds: Long,
    loading: Boolean,
    onInterrupt: () -> Unit,
) {
    val elapsed = delegationElapsedLabel(subagent.startedAtEpochSeconds, nowEpochSeconds)
    val details = buildString {
        append(subagent.status)
        elapsed?.let { append(" · ").append(it) }
        subagent.parentSubagentId?.let { append(" · child of ").append(it) }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "Subagent ${subagent.goal}, $details"
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                subagent.goal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                details,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(onClick = onInterrupt, enabled = !loading) {
            Text("Stop")
        }
    }
}

private fun currentEpochSeconds(): Long = System.currentTimeMillis() / 1_000L
