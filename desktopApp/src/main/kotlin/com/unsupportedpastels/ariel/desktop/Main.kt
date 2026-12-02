package com.unsupportedpastels.ariel.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.unsupportedpastels.ariel.core.connection.ConnectionDotState
import com.unsupportedpastels.ariel.ui.ConnectionDot
import com.unsupportedpastels.ariel.ui.connectionDotColor

/**
 * Superseded by the shared UI as screens migrate: right now the window only proves the
 * desktop shell draws the very same composables the phone does.
 */
fun main() = application {
  Window(onCloseRequest = ::exitApplication, title = "ariel") {
    var state by remember { mutableStateOf(ConnectionDotState.Connecting) }
    MaterialTheme {
      Column(
        modifier = Modifier.padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text("ariel desktop", style = MaterialTheme.typography.titleLarge)
        Text(
          "shared UI module: same ConnectionDot composable as the phone",
          style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          ConnectionDotState.entries.forEach { entry ->
            ConnectionDot(
              state = entry,
              label = entry.name,
              description = "Connection: ${entry.name}",
              onClick = { state = entry },
            )
          }
        }
        Text("selected: ${state.name}  (${connectionDotColor(state)})")
      }
    }
  }
}
