package com.unsupportedpastels.hermesandroid.watch

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * WorkManager is the only scheduler used for watches: unlike an in-process
 * timer or a foreground service, a periodic unique work survives Doze, app
 * death, and reboots, which is what the previous "watches never fire"
 * behaviour was missing.
 */
object WatchScheduler {
    private const val PERIODIC_WORK = "ariel_watch_periodic"
    private const val SOON_WORK = "ariel_watch_soon"
    private const val REMINDER_PREFIX = "ariel_watch_at_"

    /** Minimum interval WorkManager allows; every 15 minutes is the fastest legal cadence. */
    private const val PERIODIC_MINUTES = 15L

    fun ensurePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<WatchWorker>(
            PERIODIC_MINUTES,
            TimeUnit.MINUTES,
        )
            .setConstraints(networkConstraints())
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            // KEEP preserves the existing schedule so app launches do not reset
            // the 15-minute phase and starve the check.
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    /** Checks new watches immediately instead of waiting for the periodic slot. */
    fun runSoon(context: Context) {
        val request = OneTimeWorkRequestBuilder<WatchWorker>()
            .setConstraints(networkConstraints())
            .setInitialDelay(5, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            SOON_WORK,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    /**
     * A one-shot wake at the reminder instant. No network constraint: the alert
     * must be allowed to fire on time, and the wake delivery retries through
     * the network-constrained periodic check when the phone is offline.
     */
    fun scheduleReminder(context: Context, watch: StoredWatch) {
        val at = watch.atEpochMillis ?: return
        val delay = (at - System.currentTimeMillis()).coerceAtLeast(0L)
        val request = OneTimeWorkRequestBuilder<WatchWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            REMINDER_PREFIX + watch.notificationId,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun cancelReminder(context: Context, watch: StoredWatch) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(REMINDER_PREFIX + watch.notificationId)
    }

    private fun networkConstraints(): Constraints =
        Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
}
