package com.unsupportedpastels.hermesandroid.ui

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * What a composer send does while the session already runs a turn.
 *
 * [FollowServer] sends the prompt without `queued` so the owner applies its own
 * `display.busy_input_mode` (the dashboard's behaviour: steer/redirect the live turn, and only
 * queue when that is impossible). [Queue] pins `queued: true`, which always waits for the turn
 * to finish — the fork's historical behaviour.
 */
enum class BusySendMode {
    FollowServer,
    Queue,
    ;

    companion object {
        /** The stored value, or the mode a new install starts from. */
        fun fromStored(raw: String?): BusySendMode =
            entries.firstOrNull { it.name == raw } ?: FollowServer
    }
}

private const val ComposerSendPreferencesDataStoreName = "composer_send_preferences"
private val BusySendModeKey = stringPreferencesKey("busy_send_mode_v1")
private val Context.composerSendPreferencesDataStore by preferencesDataStore(
    name = ComposerSendPreferencesDataStoreName,
)

interface ComposerSendPreferencesRepository {
    val busySendMode: Flow<BusySendMode>

    suspend fun saveBusySendMode(mode: BusySendMode)
}

class DataStoreComposerSendPreferencesRepository(
    private val dataStore: DataStore<Preferences>,
) : ComposerSendPreferencesRepository {
    constructor(context: Context) :
        this(context.applicationContext.composerSendPreferencesDataStore)

    override val busySendMode: Flow<BusySendMode> = dataStore.data.map { preferences ->
        BusySendMode.fromStored(preferences[BusySendModeKey])
    }

    override suspend fun saveBusySendMode(mode: BusySendMode) {
        dataStore.edit { preferences -> preferences[BusySendModeKey] = mode.name }
    }
}
