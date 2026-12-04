package com.unsupportedpastels.hermesandroid.watch

import android.content.Context
import com.unsupportedpastels.hermesandroid.app.DurableSessionId
import com.unsupportedpastels.mercury.core.watch.WatchConditionType
import com.unsupportedpastels.mercury.core.watch.WatchRequest
import com.unsupportedpastels.mercury.core.watch.WatchTagParser

/**
 * Turns watch tags in a finished assistant message into stored watches.
 *
 * Registration is idempotent: the canonical key of the request (session +
 * condition) is the stored id, so a re-delivered message or a transcript
 * replay cannot schedule a second check.
 */
interface WatchRegistrar {
    fun registerFromAssistantMessage(
        sessionId: DurableSessionId,
        sessionTitle: String,
        text: String,
    ): List<StoredWatch>
}

internal object NoOpWatchRegistrar : WatchRegistrar {
    override fun registerFromAssistantMessage(
        sessionId: DurableSessionId,
        sessionTitle: String,
        text: String,
    ): List<StoredWatch> = emptyList()
}

class AndroidWatchRegistrar(
    private val context: Context,
    private val store: WatchStore = WatchStore.get(context),
    private val scheduler: WatchScheduler = WatchScheduler,
) : WatchRegistrar {

    override fun registerFromAssistantMessage(
        sessionId: DurableSessionId,
        sessionTitle: String,
        text: String,
    ): List<StoredWatch> {
        val watches = WatchFactory.fromAssistantMessage(
            sessionId = sessionId.value,
            sessionTitle = sessionTitle,
            text = text,
            nowMillis = System.currentTimeMillis(),
        )
        if (watches.isEmpty()) return emptyList()
        val added = store.addAll(watches)
        if (added.isNotEmpty()) {
            scheduler.ensurePeriodic(context)
            // Read the condition immediately: a model often registers a watch
            // for a run that has already finished by the time it answers.
            scheduler.runSoon(context)
            added.filter { it.atEpochMillis != null }.forEach { watch ->
                scheduler.scheduleReminder(context, watch)
            }
        }
        return added
    }

    companion object {
        /** Exposed for tests and for tags shown in the plan document. */
        fun supportedTypes(): List<String> =
            WatchConditionType.entries.map { it.wireValue }
    }
}

/** Pure message → watch mapping, kept out of the Android class for tests. */
object WatchFactory {
    fun fromAssistantMessage(
        sessionId: String,
        sessionTitle: String,
        text: String,
        nowMillis: Long,
    ): List<StoredWatch> =
        WatchTagParser.parse(text).requests.map { request ->
            request.toStoredWatch(sessionId, sessionTitle, nowMillis)
        }

    private fun WatchRequest.toStoredWatch(
        sessionId: String,
        sessionTitle: String,
        now: Long,
    ): StoredWatch = StoredWatch(
        id = canonicalKey(sessionId),
        sessionId = sessionId,
        sessionTitle = sessionTitle,
        type = type.wireValue,
        repo = repo,
        runId = runId,
        workflow = workflow,
        branch = branch,
        atEpochMillis = atEpochMillis,
        note = note,
        createdAtMillis = now,
    )
}
