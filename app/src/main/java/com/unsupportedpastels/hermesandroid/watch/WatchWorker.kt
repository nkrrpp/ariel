package com.unsupportedpastels.hermesandroid.watch

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.unsupportedpastels.hermesandroid.R
import com.unsupportedpastels.hermesandroid.app.DurableSessionId
import com.unsupportedpastels.hermesandroid.notifications.SessionNotificationPoster
import com.unsupportedpastels.mercury.core.watch.GitHubRunSummary
import com.unsupportedpastels.mercury.core.watch.WatchConditionType
import com.unsupportedpastels.mercury.core.watch.WatchSchedule
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Single entry point for every watch check: periodic, immediate after
 * registration, and the one-shot reminder alarm all run this worker. Each pass
 * re-reads the persisted list, so a watch registered by another process (or a
 * previous run) is never missed.
 */
class WatchWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        SessionNotificationPoster.ensureChannels(applicationContext)
        val store = WatchStore.get(applicationContext)
        store.pruneFinished()
        val now = System.currentTimeMillis()
        val watches = store.all()
        if (watches.isEmpty()) {
            WatchScheduler.ensurePeriodic(applicationContext)
            return Result.success()
        }
        watches.forEach { watch ->
            runCatching { process(watch, store, now) }
        }
        WatchScheduler.ensurePeriodic(applicationContext)
        return Result.success()
    }

    private suspend fun process(watch: StoredWatch, store: WatchStore, now: Long) {
        if (watch.finished) {
            deliverPendingWake(watch, store)
            return
        }
        if (WatchSchedule.expired(watch.createdAtMillis, now)) {
            finish(
                watch = watch,
                store = store,
                summary = null,
                error = "watch expired before it finished",
            )
            return
        }
        when (watch.conditionType) {
            WatchConditionType.RemindAt -> processReminder(watch, store, now)
            WatchConditionType.GitHubRun -> processGitHub(watch, store)
            null -> finish(
                watch = watch,
                store = store,
                summary = null,
                error = "unsupported watch condition",
            )
        }
    }

    private suspend fun processReminder(watch: StoredWatch, store: WatchStore, now: Long) {
        val at = watch.atEpochMillis ?: run {
            finish(watch, store, null, "reminder has no time")
            return
        }
        if (now >= at) {
            finish(watch, store, null, null)
        }
    }

    private suspend fun processGitHub(watch: StoredWatch, store: WatchStore) {
        val repo = watch.repo ?: run {
            finish(watch, store, null, "watch has no repository")
            return
        }
        when (
            val result = GitHubRunChecker().check(
                repo = repo,
                runId = watch.runId,
                workflow = watch.workflow,
                branch = watch.branch,
            )
        ) {
            is GitHubCheckResult.Run ->
                if (result.summary.isCompleted) {
                    finish(watch, store, result.summary, null)
                } else {
                    store.update(watch.id) { it.copy(checkAttempts = it.checkAttempts + 1, error = null) }
                }
            is GitHubCheckResult.Unavailable -> handleUnavailable(watch, store, result.reason)
        }
    }

    private fun handleUnavailable(watch: StoredWatch, store: WatchStore, reason: String) {
        val priorFailures = watch.checkAttempts
        val fatal = reason.contains("not found")
        val next = store.update(watch.id) {
            it.copy(checkAttempts = it.checkAttempts + 1, error = reason)
        } ?: return
        // One alert per distinct condition: a private repository is reported on
        // the first miss, transient failures only after three consecutive tries.
        if (fatal || priorFailures + 1 >= FAILURE_ALERT_THRESHOLD) {
            if (watch.error != reason) {
                postError(watch, reason)
            }
        }
        if (fatal) {
            store.update(watch.id) { it.copy(finished = true, notified = true) }
        }
        if (next.checkAttempts >= MAX_CHECK_ATTEMPTS) {
            store.update(watch.id) { it.copy(finished = true) }
        }
    }

    /**
     * Completes a watch: one completion notification, then the automatic wake
     * prompt. Both are idempotent through the stored flags.
     */
    private suspend fun finish(
        watch: StoredWatch,
        store: WatchStore,
        summary: GitHubRunSummary?,
        error: String?,
    ) {
        val conclusion = summary?.terminalConclusion ?: if (error == null) "due" else "failed"
        if (!watch.notified) {
            if (error == null) {
                postCompletion(watch, summary, conclusion)
            } else {
                postError(watch, error)
            }
            store.update(watch.id) {
                it.copy(finished = true, notified = true, outcome = conclusion, error = error ?: it.error)
            }
        } else {
            store.update(watch.id) {
                it.copy(finished = true, outcome = conclusion, error = error ?: it.error)
            }
        }
        val current = store.all().firstOrNull { it.id == watch.id } ?: return
        deliverPendingWake(current, store)
    }

    private suspend fun deliverPendingWake(watch: StoredWatch, store: WatchStore) {
        if (watch.wakeSent) return
        if (watch.wakeAttempts >= StoredWatch.MAX_WAKE_ATTEMPTS) return
        // Count the attempt before sending: a crash mid-send must not turn into
        // an unbounded stream of duplicate prompts into the session.
        val attempt = store.update(watch.id) {
            it.copy(wakeAttempts = it.wakeAttempts + 1)
        } ?: return
        val text = wakeText(watch)
        when (val result = WakeMessageSender(applicationContext).send(
            DurableSessionId(watch.sessionId),
            text,
        )) {
            WakeResult.Sent -> store.update(watch.id) { it.copy(wakeSent = true) }
            is WakeResult.NeedsSignIn -> {
                if (attempt.wakeAttempts >= StoredWatch.MAX_WAKE_ATTEMPTS) {
                    postError(watch, "sign-in required to deliver the wake message")
                }
            }
            is WakeResult.Failed -> {
                if (attempt.wakeAttempts >= StoredWatch.MAX_WAKE_ATTEMPTS) {
                    postError(watch, "could not deliver the wake message: ${result.reason}")
                }
            }
        }
    }

    private fun wakeText(watch: StoredWatch): String = when (watch.conditionType) {
        WatchConditionType.RemindAt ->
            applicationContext.getString(
                R.string.watch_wake_reminder,
                formatInstant(watch.atEpochMillis),
                watch.note?.takeIf(String::isNotBlank)?.let { " ($it)" }.orEmpty(),
            )
        else -> applicationContext.getString(
            R.string.watch_wake_completed,
            watch.label,
            watch.outcome ?: "completed",
        )
    }

    private fun postCompletion(
        watch: StoredWatch,
        summary: GitHubRunSummary?,
        conclusion: String,
    ) {
        val body = if (watch.conditionType == WatchConditionType.RemindAt) {
            applicationContext.getString(
                R.string.watch_reminder_body,
                watch.note?.takeIf(String::isNotBlank) ?: formatInstant(watch.atEpochMillis),
            )
        } else {
            applicationContext.getString(
                R.string.watch_notification_body,
                summary?.label() ?: watch.label,
                conclusion,
            )
        }
        SessionNotificationPoster.postWatchComplete(
            context = applicationContext,
            watchNotificationId = watch.notificationId,
            sessionId = runCatching { DurableSessionId(watch.sessionId) }.getOrNull(),
            title = applicationContext.getString(
                if (watch.conditionType == WatchConditionType.RemindAt) {
                    R.string.watch_reminder_title
                } else {
                    R.string.watch_notification_title
                },
            ),
            body = body,
        )
    }

    private fun postError(watch: StoredWatch, reason: String) {
        SessionNotificationPoster.postWatchError(
            context = applicationContext,
            watchNotificationId = watch.notificationId,
            sessionId = runCatching { DurableSessionId(watch.sessionId) }.getOrNull(),
            title = applicationContext.getString(R.string.watch_error_title),
            body = applicationContext.getString(R.string.watch_error_body, watch.label, reason),
        )
    }

    private fun formatInstant(epochMillis: Long?): String {
        if (epochMillis == null) return ""
        val format = SimpleDateFormat("MMM d HH:mm", Locale.getDefault())
        return format.format(Date(epochMillis))
    }

    private companion object {
        const val FAILURE_ALERT_THRESHOLD = 3
        const val MAX_CHECK_ATTEMPTS = 40
    }
}
