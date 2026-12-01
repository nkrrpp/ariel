package com.unsupportedpastels.hermesandroid.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.unsupportedpastels.hermesandroid.update.ForkUpdate
import com.unsupportedpastels.hermesandroid.update.ForkUpdater
import com.unsupportedpastels.hermesandroid.update.UpdateAvailability
import java.io.File
import kotlinx.coroutines.launch

private sealed interface ForkUpdateState {
    data object Idle : ForkUpdateState
    data object Checking : ForkUpdateState
    data object UpToDate : ForkUpdateState
    data class Available(val update: ForkUpdate) : ForkUpdateState
    data class Downloading(val percent: Int) : ForkUpdateState
    data class Ready(val update: ForkUpdate, val apk: File) : ForkUpdateState
    data class Failed(val message: String) : ForkUpdateState
}

/**
 * Settings row for the fork's self update. Waterfall: check the dist manifest,
 * then download and hand the APK to the system installer.
 */
@Composable
internal fun ForkUpdateItem(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val updater = remember { ForkUpdater() }
    var state by remember { mutableStateOf<ForkUpdateState>(ForkUpdateState.Idle) }
    val busy = state is ForkUpdateState.Checking || state is ForkUpdateState.Downloading
    // The launch check already asked the dist repo; show its answer instead of an idle row.
    val launchUpdate by UpdateAvailability.update.collectAsState()
    LaunchedEffect(launchUpdate) {
        val found = launchUpdate
        if (found != null && state is ForkUpdateState.Idle) state = ForkUpdateState.Available(found)
    }

    fun check() {
        state = ForkUpdateState.Checking
        scope.launch {
            val current = ForkUpdater.installedVersionCode(context)
            state = try {
                val update = updater.checkOrThrow(current)
                if (update == null) ForkUpdateState.UpToDate else ForkUpdateState.Available(update)
            } catch (error: Exception) {
                // A blocked or unparsable manifest must not read as "up to date".
                ForkUpdateState.Failed(error.message ?: "Check failed")
            }
        }
    }

    fun download(update: ForkUpdate) {
        state = ForkUpdateState.Downloading(0)
        scope.launch {
            val apk = runCatching {
                updater.download(update, File(ForkUpdater.updateDir(context), update.file)) { progress ->
                    state = ForkUpdateState.Downloading((progress * 100).toInt())
                }
            }.getOrElse { error ->
                state = ForkUpdateState.Failed(error.message ?: "Download failed")
                return@launch
            }
            UpdateAvailability.publish(null)
            state = ForkUpdateState.Ready(update, apk)
            runCatching { updater.install(context, apk) }
                .onFailure { state = ForkUpdateState.Failed(it.message ?: "Could not open the installer") }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Fork update", style = MaterialTheme.typography.titleMedium)
        Text(
            when (val current = state) {
                ForkUpdateState.Idle -> "Update to the newest fork build"
                ForkUpdateState.Checking -> "Checking…"
                ForkUpdateState.UpToDate -> "Already up to date"
                is ForkUpdateState.Available -> "New build ${current.update.versionName} (${current.update.commit ?: "latest"})"
                is ForkUpdateState.Downloading -> "Downloading ${current.percent}%"
                is ForkUpdateState.Ready -> "Downloaded — continue in the installer"
                is ForkUpdateState.Failed -> current.message
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { check() }, enabled = !busy) { Text("Check for update") }
            val update = (state as? ForkUpdateState.Available)?.update
            if (update != null) {
                TextButton(onClick = { download(update) }, enabled = !busy) { Text("Download and install") }
            }
        }
    }
}
