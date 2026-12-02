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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.unsupportedpastels.hermesandroid.gateway.UsageWindow

/**
 * What the header glyph opens: the three plan windows side by side instead of one.
 *
 * They are shown separately because they are not three accounts — the week and the month already
 * contain today, and only the host knows how the meter spends. One caption says so; adding bars
 * that stack them would imply the app did the arithmetic.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UsageWindowsSheet(windows: List<UsageWindow>, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Usage", style = MaterialTheme.typography.titleMedium)
            windows.forEach { window ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("usage-window-${window.label}")
                        .semantics {
                            stateDescription =
                                "${window.label}: ${window.usedPercent}% used, ${window.remainingPercent}% left"
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(window.label, style = MaterialTheme.typography.bodyLarge)
                        window.resetNote?.let { note ->
                            Text(
                                note,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        "${window.usedPercent}% used",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
            if (windows.any { it.label != "Today" }) {
                Text(
                    "This week and This month include today's usage.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
