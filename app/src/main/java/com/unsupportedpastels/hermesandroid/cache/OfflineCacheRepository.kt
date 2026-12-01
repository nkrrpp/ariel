package com.unsupportedpastels.hermesandroid.cache

import android.content.Context
import android.util.Base64
import com.google.crypto.tink.Aead
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.AeadKeyTemplates
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import com.unsupportedpastels.hermesandroid.app.DurableSessionId
import com.unsupportedpastels.hermesandroid.app.ProjectId
import com.unsupportedpastels.hermesandroid.app.SessionSummary
import com.unsupportedpastels.hermesandroid.connection.ServerOrigin
import com.unsupportedpastels.hermesandroid.gateway.ChatMessage
import com.unsupportedpastels.hermesandroid.gateway.ChatMessageRole
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** The bounded, encrypted local cache contract. Transcript bodies are opt-in. */
object OfflineCachePolicy {
    const val MAX_SESSION_COUNT = 100
    const val MAX_MESSAGES_PER_SESSION = 200
    const val MAX_BODY_BYTES = 128 * 1024
    const val MAX_TOTAL_BYTES = 4 * 1024 * 1024
    const val RETENTION_SECONDS = 30L * 24L * 60L * 60L
    const val MAX_TEXT_BYTES = 4 * 1024
    const val MAX_ID_BYTES = 256
}

data class CacheScope(
    val origin: ServerOrigin,
    val profile: String,
) {
    init {
        require(profile.trim().isNotEmpty()) { "Cache profile must not be blank" }
        require(profile.toByteArray(StandardCharsets.UTF_8).size <= 64) {
            "Cache profile is too large"
        }
    }
}

data class CachedSession(
    val summary: SessionSummary,
    val messages: List<ChatMessage> = emptyList(),
    val updatedAtEpochSeconds: Long,
)

data class OfflineCacheSnapshot(val sessions: List<CachedSession> = emptyList())

interface OfflineCacheRepository {
    val transcriptCachingEnabled: StateFlow<Boolean>

    suspend fun read(scope: CacheScope, nowEpochSeconds: Long): OfflineCacheSnapshot
    suspend fun writeMetadata(scope: CacheScope, sessions: List<SessionSummary>, nowEpochSeconds: Long)
    suspend fun writeTranscript(
        scope: CacheScope,
        summary: SessionSummary,
        messages: List<ChatMessage>,
        nowEpochSeconds: Long,
    )
    /**
     * Transcript bodies live behind their own key so listing sessions only decodes
     * metadata: opening the app used to decrypt every cached conversation.
     */
    suspend fun readTranscript(
        scope: CacheScope,
        durableSessionId: DurableSessionId,
    ): List<ChatMessage> = emptyList()
    suspend fun deleteSession(scope: CacheScope, durableSessionId: DurableSessionId)
    suspend fun clearTranscriptTails(scope: CacheScope? = null)
    suspend fun clearTranscriptTailsForOrigin(origin: ServerOrigin) = Unit
    suspend fun clear(scope: CacheScope? = null)
    suspend fun setTranscriptCachingEnabled(enabled: Boolean)
}

class EncryptedOfflineCacheRepository(
    context: Context,
    private val preferencesName: String = DEFAULT_PREFERENCES_NAME,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    aeadFactory: () -> Aead = { createAead(context.applicationContext, preferencesName) },
    private val clock: () -> Long = { System.currentTimeMillis() / 1_000L },
) : OfflineCacheRepository {
    private val preferences = context.applicationContext
        .getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val aead by lazy(LazyThreadSafetyMode.SYNCHRONIZED, aeadFactory)
    private val mutableTranscriptCachingEnabled = MutableStateFlow(
        // On by default: the transcript cache is what makes re-entering a session paint instantly
        // instead of waiting on a network round trip with a spinner. Opening a chat was the slowest
        // thing in the app purely because this shipped off.
        preferences.getBoolean(TRANSCRIPT_CACHING_ENABLED_KEY, true),
    )
    private val operationMutex = Mutex()

    override val transcriptCachingEnabled: StateFlow<Boolean> =
        mutableTranscriptCachingEnabled.asStateFlow()

    override suspend fun read(scope: CacheScope, nowEpochSeconds: Long): OfflineCacheSnapshot =
        withOperationLock {
            val rows = readRows(nowEpochSeconds)
            OfflineCacheSnapshot(
                rows.filter { row -> matches(row, scope) }
                    .map(::toCachedSession)
                    .sortedWith(compareByDescending<CachedSession> { it.updatedAtEpochSeconds }
                        .thenBy { it.summary.id.value }),
            )
        }

    override suspend fun readTranscript(
        scope: CacheScope,
        durableSessionId: DurableSessionId,
    ): List<ChatMessage> = withOperationLock {
        if (!mutableTranscriptCachingEnabled.value) return@withOperationLock emptyList()
        val key = tailKey(scope, durableSessionId)
        val encoded = preferences.getString(key, null) ?: return@withOperationLock emptyList()
        val messages = decodeTail(key, encoded)
        if (messages == null) {
            commit(preferences.edit().remove(key))
            return@withOperationLock emptyList()
        }
        messages.mapNotNull { it.toMessage() }
    }

    override suspend fun writeMetadata(
        scope: CacheScope,
        sessions: List<SessionSummary>,
        nowEpochSeconds: Long,
    ) = withOperationLock {
        val existing = readRows(nowEpochSeconds).associateBy { it.rowKey }
        val currentIds = sessions.asSequence()
            .filterNot { it.isLocalDraft }
            .map { it.id.value }
            .toSet()
        val editor = preferences.edit()
        existing.values
            .filter { matches(it, scope) }
            .filterNot { it.sessionId in currentIds }
            .forEach { row -> removeRow(editor, row) }
        sessions.asSequence()
            .filterNot { it.isLocalDraft }
            .take(OfflineCachePolicy.MAX_SESSION_COUNT)
            .forEach { summary ->
                val key = rowKey(scope, summary.id)
                // Metadata refresh must not touch the transcript tail: the body is
                // rewritten only by writeTranscript, so a list refresh keeps it.
                val row = storedRow(
                    scope = scope,
                    summary = summary,
                    messages = emptyList(),
                    updatedAtEpochSeconds = nowEpochSeconds,
                )
                editor.putString(key, encode(row))
            }
        commit(editor)
        prune(nowEpochSeconds)
    }

    override suspend fun writeTranscript(
        scope: CacheScope,
        summary: SessionSummary,
        messages: List<ChatMessage>,
        nowEpochSeconds: Long,
    ) = withOperationLock {
        if (!mutableTranscriptCachingEnabled.value || summary.isLocalDraft) return@withOperationLock
        readRows(nowEpochSeconds)
        val row = storedRow(
            scope = scope,
            summary = summary,
            messages = boundMessages(messages),
            updatedAtEpochSeconds = nowEpochSeconds,
        )
        val editor = preferences.edit()
        editor.putString(row.rowKey, encode(row.copy(messages = emptyList())))
        if (row.messages.isEmpty()) {
            editor.remove(tailKeyOf(row.rowKey))
        } else {
            editor.putString(tailKeyOf(row.rowKey), encodeTail(tailKeyOf(row.rowKey), row.messages))
        }
        commit(editor)
        prune(nowEpochSeconds)
    }

    override suspend fun deleteSession(scope: CacheScope, durableSessionId: DurableSessionId) =
        withOperationLock {
            val editor = preferences.edit()
            val key = rowKey(scope, durableSessionId)
            editor.remove(key)
            editor.remove(tailKey(scope, durableSessionId))
            commit(editor)
        }

    override suspend fun clearTranscriptTails(scope: CacheScope?) = withOperationLock {
        clearTranscriptTailsLocked(scope, currentEpochSeconds())
    }

    override suspend fun clearTranscriptTailsForOrigin(origin: ServerOrigin) = withOperationLock {
        val fingerprint = originFingerprint(origin)
        val rows = readRows(currentEpochSeconds())
        val editor = preferences.edit()
        val tails = preferences.all.keys.filter { it.startsWith(TAIL_PREFIX) }.toSet()
        rows.filter { row -> row.originFingerprint == fingerprint }
            .forEach { row ->
                val tail = tailKeyOf(row.rowKey)
                if (tail in tails) editor.remove(tail)
            }
        commit(editor)
    }

    override suspend fun clear(scope: CacheScope?) = withOperationLock {
        val rows = readRows(currentEpochSeconds())
        val editor = preferences.edit()
        rows.filter { scope == null || matches(it, scope) }.forEach { removeRow(editor, it) }
        commit(editor)
    }

    override suspend fun setTranscriptCachingEnabled(enabled: Boolean) = withOperationLock {
        commit(preferences.edit().putBoolean(TRANSCRIPT_CACHING_ENABLED_KEY, enabled))
        mutableTranscriptCachingEnabled.value = enabled
        if (!enabled) clearTranscriptTailsLocked(null, currentEpochSeconds())
    }

    private fun clearTranscriptTailsLocked(scope: CacheScope?, nowEpochSeconds: Long) {
        val rows = readRows(nowEpochSeconds)
        val editor = preferences.edit()
        val tails = preferences.all.keys.filter { it.startsWith(TAIL_PREFIX) }.toSet()
        rows.filter { scope == null || matches(it, scope) }.forEach { row ->
            val tail = tailKeyOf(row.rowKey)
            if (tail in tails) editor.remove(tail)
        }
        commit(editor)
    }

    /** Removes a row's metadata and its transcript tail together. */
    private fun removeRow(editor: android.content.SharedPreferences.Editor, row: StoredCacheRow) {
        editor.remove(row.rowKey)
        editor.remove(tailKeyOf(row.rowKey))
    }

    private suspend fun <T> withOperationLock(block: () -> T): T =
        withContext(ioDispatcher) {
            operationMutex.withLock {
                block()
            }
        }

    private fun readRows(nowEpochSeconds: Long): List<StoredCacheRow> {
        val decoded = mutableListOf<StoredCacheRow>()
        val corruptKeys = mutableListOf<String>()
        val legacyRows = mutableListOf<Pair<String, StoredCacheRow>>()
        preferences.all.keys.filter { it.startsWith(ROW_PREFIX) }.forEach { key ->
            val fingerprint = key.removePrefix(ROW_PREFIX)
            val encoded = preferences.getString(key, null) ?: run {
                corruptKeys += key
                return@forEach
            }
            val row = runCatching {
                val ciphertext = Base64.decode(encoded, Base64.DEFAULT)
                val plaintext = aead.decrypt(
                    ciphertext,
                    fingerprint.toByteArray(StandardCharsets.UTF_8),
                )
                json.decodeFromString<StoredCacheRow>(
                    plaintext.toString(StandardCharsets.UTF_8),
                )
            }.getOrNull()
            if (row == null || row.rowKey != key || row.originFingerprint.isBlank() ||
                row.profile.isBlank() || row.sessionId.isBlank() || row.updatedAtEpochSeconds < 0L
            ) {
                corruptKeys += key
            } else if (row.updatedAtEpochSeconds + OfflineCachePolicy.RETENTION_SECONDS >= nowEpochSeconds) {
                if (row.messages.isEmpty()) {
                    decoded += row
                } else {
                    // Rows written before the transcript moved behind its own key still
                    // carry the body inline: split them once instead of decrypting them
                    // on every list read from now on.
                    legacyRows += key to row
                    decoded += row.copy(messages = emptyList())
                }
            } else {
                corruptKeys += key
            }
        }
        if (corruptKeys.isNotEmpty() || legacyRows.isNotEmpty()) {
            val editor = preferences.edit()
            corruptKeys.forEach { key ->
                editor.remove(key)
                editor.remove(tailKeyOf(key))
            }
            legacyRows.forEach { (key, row) ->
                val tail = tailKeyOf(key)
                editor.putString(key, encode(row.copy(messages = emptyList())))
                editor.putString(tail, encodeTail(tail, row.messages))
            }
            commit(editor)
        }
        return decoded
    }

    private fun prune(nowEpochSeconds: Long) {
        val rows = readRows(nowEpochSeconds)
            .sortedWith(compareByDescending<StoredCacheRow> { it.updatedAtEpochSeconds }.thenBy { it.rowKey })
        fun rowBytes(row: StoredCacheRow): Int =
            encode(row).toByteArray(StandardCharsets.UTF_8).size +
                (preferences.getString(tailKeyOf(row.rowKey), null)?.length ?: 0)
        val keep = rows.take(OfflineCachePolicy.MAX_SESSION_COUNT).toMutableList()
        var bytes = keep.sumOf(::rowBytes)
        while (keep.isNotEmpty() && bytes > OfflineCachePolicy.MAX_TOTAL_BYTES) {
            val removed = keep.removeAt(keep.lastIndex)
            bytes -= rowBytes(removed)
        }
        val keepKeys = keep.mapTo(mutableSetOf(), StoredCacheRow::rowKey)
        val editor = preferences.edit()
        rows.filterNot { it.rowKey in keepKeys }.forEach { removeRow(editor, it) }
        commit(editor)
    }

    private fun storedRow(
        scope: CacheScope,
        summary: SessionSummary,
        messages: List<StoredMessage>,
        updatedAtEpochSeconds: Long,
    ): StoredCacheRow {
        val id = boundText(summary.id.value, OfflineCachePolicy.MAX_ID_BYTES)
        val safeSummary = summary.copy(
            id = DurableSessionId(id),
            title = boundText(summary.title, OfflineCachePolicy.MAX_TEXT_BYTES),
            projectId = summary.projectId?.let { ProjectId(boundText(it.value, OfflineCachePolicy.MAX_TEXT_BYTES)) },
            workspacePath = summary.workspacePath?.let { boundText(it, OfflineCachePolicy.MAX_TEXT_BYTES) },
            preview = summary.preview?.let { boundText(it, OfflineCachePolicy.MAX_TEXT_BYTES) },
            model = summary.model?.let { boundText(it, OfflineCachePolicy.MAX_TEXT_BYTES) },
            provider = summary.provider?.let { boundText(it, OfflineCachePolicy.MAX_TEXT_BYTES) },
            profile = scope.profile,
            isLocalDraft = false,
        )
        return StoredCacheRow(
            rowKey = rowKey(scope, safeSummary.id),
            originFingerprint = originFingerprint(scope.origin),
            profile = scope.profile,
            sessionId = safeSummary.id.value,
            updatedAtEpochSeconds = updatedAtEpochSeconds.coerceAtLeast(0L),
            summary = StoredSummary.from(safeSummary),
            messages = if (mutableTranscriptCachingEnabled.value) messages else emptyList(),
        )
    }

    private fun boundMessage(message: ChatMessage): StoredMessage = StoredMessage(
        role = message.role.name,
        text = boundText(message.text, OfflineCachePolicy.MAX_BODY_BYTES),
        reasoningText = boundText(message.reasoningText, OfflineCachePolicy.MAX_BODY_BYTES),
        displayKind = message.displayKind?.let { boundText(it, 256) },
    )

    private fun boundMessages(messages: List<ChatMessage>): List<StoredMessage> {
        val selected = ArrayDeque<StoredMessage>()
        var retainedBytes = 0
        val transcriptBudget = OfflineCachePolicy.MAX_TOTAL_BYTES / 2
        messages.asReversed().asSequence()
            .take(OfflineCachePolicy.MAX_MESSAGES_PER_SESSION)
            .forEach { message ->
                val stored = boundMessage(message)
                val bytes = stored.text.toByteArray(StandardCharsets.UTF_8).size +
                    stored.reasoningText.toByteArray(StandardCharsets.UTF_8).size +
                    stored.displayKind.orEmpty().toByteArray(StandardCharsets.UTF_8).size
                if (selected.isEmpty() || retainedBytes + bytes <= transcriptBudget) {
                    selected.addFirst(stored)
                    retainedBytes += bytes
                }
            }
        return selected.toList()
    }

    private fun toCachedSession(row: StoredCacheRow): CachedSession = CachedSession(
        summary = row.summary.toSession(row.sessionId, row.profile),
        messages = if (mutableTranscriptCachingEnabled.value) row.messages.mapNotNull { it.toMessage() } else emptyList(),
        updatedAtEpochSeconds = row.updatedAtEpochSeconds,
    )

    private fun matches(row: StoredCacheRow, scope: CacheScope): Boolean =
        row.originFingerprint == originFingerprint(scope.origin) && row.profile == scope.profile

    private fun tailKey(scope: CacheScope, id: DurableSessionId): String = tailKeyOf(rowKey(scope, id))

    private fun tailKeyOf(rowKey: String): String =
        TAIL_PREFIX + rowKey.removePrefix(ROW_PREFIX)

    private fun encodeTail(key: String, messages: List<StoredMessage>): String = Base64.encodeToString(
        aead.encrypt(
            json.encodeToString(StoredTranscript(messages)).toByteArray(StandardCharsets.UTF_8),
            key.removePrefix(TAIL_PREFIX).toByteArray(StandardCharsets.UTF_8),
        ),
        Base64.NO_WRAP,
    )

    private fun decodeTail(key: String, encoded: String): List<StoredMessage>? = runCatching {
        val ciphertext = Base64.decode(encoded, Base64.DEFAULT)
        val plaintext = aead.decrypt(
            ciphertext,
            key.removePrefix(TAIL_PREFIX).toByteArray(StandardCharsets.UTF_8),
        )
        json.decodeFromString<StoredTranscript>(
            plaintext.toString(StandardCharsets.UTF_8),
        ).messages
    }.getOrNull()

    private fun encode(row: StoredCacheRow): String = Base64.encodeToString(
        aead.encrypt(
            json.encodeToString(row).toByteArray(StandardCharsets.UTF_8),
            row.rowKey.removePrefix(ROW_PREFIX).toByteArray(StandardCharsets.UTF_8),
        ),
        Base64.NO_WRAP,
    )

    @Suppress("UseKtx")
    private fun commit(editor: android.content.SharedPreferences.Editor) {
        check(editor.commit()) { "Could not persist offline cache" }
    }

    private fun currentEpochSeconds(): Long = clock()

    private companion object {
        const val DEFAULT_PREFERENCES_NAME = "offline_session_cache"
        const val KEYSET_PREFERENCES_SUFFIX = ".keyset"
        const val KEYSET_NAME = "offline_session_cache_keyset"
        const val MASTER_KEY_URI = "android-keystore://offline_session_cache_master"
        const val ROW_PREFIX = "row-"
        const val TAIL_PREFIX = "tail-"
        const val TRANSCRIPT_CACHING_ENABLED_KEY = "transcript_caching_enabled"

        fun rowKey(scope: CacheScope, id: DurableSessionId): String =
            ROW_PREFIX + sha256(
                "${scope.origin.value}\u0000${scope.profile}\u0000${id.value}",
            ).toHex()

        fun originFingerprint(origin: ServerOrigin): String = sha256(origin.value).toHex()

        fun createAead(context: Context, preferencesName: String): Aead {
            AeadConfig.register()
            return AndroidKeysetManager.Builder()
                .withSharedPref(context, "$KEYSET_NAME:$preferencesName", "$preferencesName$KEYSET_PREFERENCES_SUFFIX")
                .withKeyTemplate(AeadKeyTemplates.AES256_GCM)
                .withMasterKeyUri(MASTER_KEY_URI)
                .build().keysetHandle.getPrimitive(Aead::class.java)
        }

        fun sha256(value: String): ByteArray = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(StandardCharsets.UTF_8))

        fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }

        fun boundText(value: String, maxBytes: Int): String {
            val bytes = value.toByteArray(StandardCharsets.UTF_8)
            return if (bytes.size <= maxBytes) value else String(
                bytes.copyOf(maxBytes),
                StandardCharsets.UTF_8,
            )
        }
    }
}

@Serializable
private data class StoredCacheRow(
    val rowKey: String,
    val originFingerprint: String,
    val profile: String,
    val sessionId: String,
    val updatedAtEpochSeconds: Long,
    val summary: StoredSummary,
    val messages: List<StoredMessage> = emptyList(),
)

@Serializable
private data class StoredSummary(
    val title: String,
    val projectId: String? = null,
    val workspacePath: String? = null,
    val preview: String? = null,
    val lastActiveEpochSeconds: Double? = null,
    val messageCount: Int? = null,
    val model: String? = null,
    val provider: String? = null,
    val pinned: Boolean = false,
    val archived: Boolean = false,
) {
    fun toSession(id: String, profile: String): SessionSummary = SessionSummary(
        id = DurableSessionId(id),
        title = title,
        projectId = projectId?.let(::ProjectId),
        workspacePath = workspacePath,
        preview = preview,
        lastActiveEpochSeconds = lastActiveEpochSeconds,
        messageCount = messageCount,
        model = model,
        provider = provider,
        profile = profile,
        pinned = pinned,
        archived = archived,
    )

    companion object {
        fun from(summary: SessionSummary) = StoredSummary(
            title = summary.title,
            projectId = summary.projectId?.value,
            workspacePath = summary.workspacePath,
            preview = summary.preview,
            lastActiveEpochSeconds = summary.lastActiveEpochSeconds,
            messageCount = summary.messageCount,
            model = summary.model,
            provider = summary.provider,
            pinned = summary.pinned,
            archived = summary.archived,
        )
    }
}

@Serializable
private data class StoredTranscript(
    val messages: List<StoredMessage> = emptyList(),
)

@Serializable
private data class StoredMessage(
    val role: String,
    val text: String,
    val reasoningText: String = "",
    val displayKind: String? = null,
) {
    fun toMessage(): ChatMessage? = runCatching {
        ChatMessage(
            role = ChatMessageRole.valueOf(role),
            text = text,
            reasoningText = reasoningText,
            displayKind = displayKind,
        )
    }.getOrNull()
}
