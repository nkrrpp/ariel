package com.unsupportedpastels.hermesandroid.notifications

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Everything the persistent connection anchor needs to render, published by
 * the UI process and consumed by [HermesTurnNotificationService].
 *
 * The service keeps the app process alive; the connection itself still lives
 * in the activity-scoped view model. Reading state through a process-wide
 * registry (rather than through the view model) is what lets the service
 * paint "connected / reconnecting" without owning a connection of its own.
 */
internal data class ConnectionAnchorState(
    val enabled: Boolean = false,
    val connected: Boolean = false,
    val serverLabel: String? = null,
    val activeCount: Int = 0,
)

internal object ConnectionAnchorRegistry {
    private val mutableStates = MutableStateFlow(ConnectionAnchorState())
    val states: StateFlow<ConnectionAnchorState> = mutableStates.asStateFlow()

    fun publishEnabled(enabled: Boolean) {
        mutableStates.update { it.copy(enabled = enabled) }
    }

    fun publishConnection(connected: Boolean, serverLabel: String?) {
        mutableStates.update { it.copy(connected = connected, serverLabel = serverLabel?.trim()?.takeIf(String::isNotEmpty)) }
    }

    fun publishActiveCount(activeCount: Int) {
        mutableStates.update { it.copy(activeCount = activeCount.coerceAtLeast(0)) }
    }
}

/**
 * Device-local switch for the persistent anchor. Defaults to on: without it
 * the process (and every turn-completion notification with it) dies when the
 * screen sleeps, which is the behaviour users read as a bug.
 */
internal class BackgroundConnectionPreference private constructor(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val mutableEnabled = MutableStateFlow(preferences.getBoolean(KEY_ENABLED, true))

    val enabled: StateFlow<Boolean> = mutableEnabled.asStateFlow()

    fun current(): Boolean = mutableEnabled.value

    fun setEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(KEY_ENABLED, enabled).apply()
        mutableEnabled.value = enabled
    }

    companion object {
        private const val PREFERENCES_NAME = "background_connection"
        private const val KEY_ENABLED = "enabled"

        @Volatile
        private var instance: BackgroundConnectionPreference? = null

        fun get(context: Context): BackgroundConnectionPreference =
            instance ?: synchronized(this) {
                instance ?: BackgroundConnectionPreference(context).also { instance = it }
            }
    }
}
