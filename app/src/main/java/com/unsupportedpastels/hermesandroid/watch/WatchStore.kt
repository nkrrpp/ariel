package com.unsupportedpastels.hermesandroid.watch

import android.content.Context
import com.unsupportedpastels.mercury.core.watch.WatchConditionType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * One registered watch. Persisted as JSON so the record survives process death
 * and Doze; the schema is deliberately flat (no nested state machine) because
 * every field is read by the worker on each cycle.
 */
@Serializable
data class StoredWatch(
    val id: String,
    val sessionId: String,
    @SerialName("session_title") val sessionTitle: String = "",
    val type: String,
    val repo: String? = null,
    @SerialName("run_id") val runId: Long? = null,
    val workflow: String? = null,
    val branch: String? = null,
    @SerialName("at_epoch_ms") val atEpochMillis: Long? = null,
    val note: String? = null,
    @SerialName("created_at_ms") val createdAtMillis: Long,
    /** Completion notification posted; the watch is still kept for the wake retry. */
    val notified: Boolean = false,
    /** Wake message reached the Hermes session. */
    @SerialName("wake_sent") val wakeSent: Boolean = false,
    @SerialName("wake_attempts") val wakeAttempts: Int = 0,
    /** Consecutive inconclusive GitHub checks (run not finished yet is not a failure). */
    @SerialName("check_attempts") val checkAttempts: Int = 0,
    /** Terminal outcome label (`success`, `failure`, `due`) used in the wake prompt. */
    val outcome: String? = null,
    /** Last error surfaced to the user, used to avoid repeating the same alert. */
    val error: String? = null,
    /** True once the watch reached a terminal state (completed, failed, expired). */
    val finished: Boolean = false,
) {
    val conditionType: WatchConditionType?
        get() = WatchConditionType.fromWire(type)

    /** A finished watch stays only until its wake is delivered or gives up. */
    val keepAfterFinish: Boolean
        get() = !wakeSent && wakeAttempts < MAX_WAKE_ATTEMPTS

    val label: String
        get() = when (conditionType) {
            WatchConditionType.GitHubRun -> buildString {
                append(repo.orEmpty())
                runId?.let { append(" #").append(it) }
                workflow?.takeIf(String::isNotBlank)?.let { append(' ').append(it) }
            }.trim().ifEmpty { "GitHub Actions" }
            WatchConditionType.RemindAt -> note?.takeIf(String::isNotBlank) ?: "Reminder"
            null -> repo.orEmpty()
        }

    /** Stable notification id; the same watch never stacks two alerts. */
    val notificationId: Int
        get() = 47_000 + (id.hashCode() and 0x0FFF)

    companion object {
        const val MAX_WAKE_ATTEMPTS = 3
    }
}

/** Minimal key-value seam so the store is testable without Android. */
interface WatchStorage {
    fun read(): String?
    fun write(value: String)
}

internal class SharedPreferencesWatchStorage(context: Context) : WatchStorage {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    override fun read(): String? = preferences.getString(KEY_WATCHES, null)

    override fun write(value: String) {
        preferences.edit().putString(KEY_WATCHES, value).apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "ariel_watches"
        const val KEY_WATCHES = "watches"
    }
}

/**
 * Watch list authority for the process. Writes are synchronous through
 * [WatchStorage] so a worker that finishes right after registering cannot read
 * a stale list; the in-memory flow keeps the UI alive without a DB round trip.
 */
class WatchStore(private val storage: WatchStorage) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()
    private val mutableWatches = MutableStateFlow(load())
    val watches: StateFlow<List<StoredWatch>> = mutableWatches.asStateFlow()

    /** Unfinished watches only — the list the worker iterates. */
    fun active(): List<StoredWatch> = mutableWatches.value.filterNot { it.finished }

    fun all(): List<StoredWatch> = mutableWatches.value

    /**
     * Adds watches, skipping any canonical key that is already stored (active
     * or recently finished). Returns the records that were actually added so
     * the caller only schedules work for new requests.
     */
    fun addAll(watches: List<StoredWatch>): List<StoredWatch> {
        if (watches.isEmpty()) return emptyList()
        val added = mutableListOf<StoredWatch>()
        synchronized(lock) {
            val existing = mutableWatches.value.associateBy { it.id }.toMutableMap()
            watches.forEach { watch ->
                if (existing.containsKey(watch.id)) return@forEach
                existing[watch.id] = watch
                added += watch
            }
            if (added.isNotEmpty()) persist(existing.values.toList())
        }
        return added
    }

    fun remove(id: String): Boolean {
        synchronized(lock) {
            val remaining = mutableWatches.value.filterNot { it.id == id }
            if (remaining.size == mutableWatches.value.size) return false
            persist(remaining)
            return true
        }
    }

    fun removeForSession(sessionId: String) {
        synchronized(lock) {
            val remaining = mutableWatches.value.filterNot { it.sessionId == sessionId }
            if (remaining.size != mutableWatches.value.size) persist(remaining)
        }
    }

    /** Applies [transform] to one record and persists when the record changed. */
    fun update(id: String, transform: (StoredWatch) -> StoredWatch): StoredWatch? {
        synchronized(lock) {
            val current = mutableWatches.value.firstOrNull { it.id == id } ?: return null
            val next = transform(current)
            if (next == current) return current
            persist(mutableWatches.value.map { if (it.id == id) next else it })
            return next
        }
    }

    /** Drops finished records whose wake has been delivered or given up. */
    fun pruneFinished(nowMillis: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val kept = mutableWatches.value.filter { watch ->
                if (!watch.finished) true
                else watch.keepAfterFinish || nowMillis - watch.createdAtMillis < KEEP_FINISHED_MILLIS
            }
            if (kept.size != mutableWatches.value.size) persist(kept)
        }
    }

    private fun persist(watches: List<StoredWatch>) {
        val ordered = watches.sortedBy { it.createdAtMillis }
        mutableWatches.value = ordered
        storage.write(json.encodeToString(ordered))
    }

    private fun load(): List<StoredWatch> {
        val raw = storage.read() ?: return emptyList()
        if (raw.length > MAX_SERIALIZED_CHARS) return emptyList()
        return runCatching { json.decodeFromString<List<StoredWatch>>(raw) }.getOrDefault(emptyList())
            .filter { it.id.isNotBlank() && it.sessionId.isNotBlank() }
    }

    companion object {
        private const val MAX_SERIALIZED_CHARS = 256 * 1024
        private const val KEEP_FINISHED_MILLIS = 24 * 60 * 60 * 1_000L

        @Volatile
        private var instance: WatchStore? = null

        fun get(context: Context): WatchStore =
            instance ?: synchronized(this) {
                instance ?: WatchStore(SharedPreferencesWatchStorage(context)).also { instance = it }
            }

        /** Test seam: replaces the process singleton. */
        internal fun installForTest(store: WatchStore) {
            instance = store
        }
    }
}
