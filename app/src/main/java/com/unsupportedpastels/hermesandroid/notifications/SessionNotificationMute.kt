package com.unsupportedpastels.hermesandroid.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.unsupportedpastels.hermesandroid.app.DurableSessionId

/**
 * Device-local, self-expiring mute for one session's notifications.
 *
 * Session notifications are the noisiest part of running several turns at
 * once; muting is per device and per session, so it never travels to the
 * server and never hides another session's work. Mutes expire on their own
 * (one work day) instead of needing an "unmute" step — an easy thing to
 * forget, and forgotten mutes read as "notifications are broken".
 */
internal object SessionNotificationMute {
    private const val PREFERENCES_NAME = "notification_mute"
    private const val DEFAULT_DURATION_MS = 8 * 60 * 60 * 1_000L

    /**
     * Notifications post on the main thread, so a mute check must not touch
     * disk each time. The map is the authority; SharedPreferences mirrors it.
     */
    @Volatile
    private var cache: MutableMap<String, Long>? = null

    private fun entries(context: Context): MutableMap<String, Long> =
        cache ?: synchronized(this) {
            cache ?: load(context).also { cache = it }
        }

    private fun load(context: Context): MutableMap<String, Long> =
        preferences(context).all.entries
            .mapNotNull { (key, value) -> (value as? Long)?.let { key to it } }
            .toMap()
            .toMutableMap()

    private fun persist(context: Context) {
        val snapshot = entries(context).toMap()
        val editor = preferences(context).edit().clear()
        snapshot.forEach { (key, until) -> editor.putLong(key, until) }
        editor.apply()
    }

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun isMuted(
        context: Context,
        sessionId: DurableSessionId,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        val until = entries(context)[sessionId.value] ?: return false
        if (until <= now) {
            entries(context).remove(sessionId.value)
            persist(context)
            return false
        }
        return true
    }

    fun mute(
        context: Context,
        sessionId: DurableSessionId,
        now: Long = System.currentTimeMillis(),
        durationMs: Long = DEFAULT_DURATION_MS,
    ) {
        entries(context)[sessionId.value] = now + durationMs
        persist(context)
    }

    fun unmute(context: Context, sessionId: DurableSessionId) {
        if (entries(context).remove(sessionId.value) != null) persist(context)
    }

    fun unmuteAll(context: Context) {
        entries(context).clear()
        preferences(context).edit().clear().apply()
    }

    /** Count of mutes still in force, pruning expired entries. */
    fun mutedCount(context: Context, now: Long = System.currentTimeMillis()): Int {
        val entries = entries(context)
        val expired = entries.filterValues { it <= now }.keys
        if (expired.isNotEmpty()) {
            expired.forEach(entries::remove)
            persist(context)
        }
        return entries.size
    }
}

/** Notification action: mute this session's notifications for the work day. */
class SessionMuteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val sessionIdValue = intent.getStringExtra(EXTRA_SESSION_ID) ?: return
        val sessionId = DurableSessionId(sessionIdValue)
        SessionNotificationMute.mute(context, sessionId)
        SessionNotificationPoster.cancelSession(context, sessionId)
    }

    companion object {
        internal const val ACTION_MUTE = "com.unsupportedpastels.hermesandroid.notifications.MUTE"
        internal const val EXTRA_SESSION_ID = "mute_session_id"

        internal fun intent(context: Context, sessionId: DurableSessionId): Intent =
            Intent(context, SessionMuteReceiver::class.java)
                .setAction(ACTION_MUTE)
                .putExtra(EXTRA_SESSION_ID, sessionId.value)
    }
}
