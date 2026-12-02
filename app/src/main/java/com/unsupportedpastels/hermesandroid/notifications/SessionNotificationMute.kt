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

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun isMuted(
        context: Context,
        sessionId: DurableSessionId,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        val until = preferences(context).getLong(sessionId.value, 0L)
        if (until == 0L) return false
        if (until <= now) {
            preferences(context).edit().remove(sessionId.value).apply()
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
        preferences(context).edit().putLong(sessionId.value, now + durationMs).apply()
    }

    fun unmute(context: Context, sessionId: DurableSessionId) {
        preferences(context).edit().remove(sessionId.value).apply()
    }

    fun unmuteAll(context: Context) {
        preferences(context).edit().clear().apply()
    }

    /** Count of mutes still in force, pruning expired entries. */
    fun mutedCount(context: Context, now: Long = System.currentTimeMillis()): Int {
        val preferences = preferences(context)
        val expired = preferences.all.entries
            .filter { (_, value) -> value !is Long || value <= now }
            .map { (key, _) -> key }
        if (expired.isNotEmpty()) {
            val editor = preferences.edit()
            expired.forEach(editor::remove)
            editor.apply()
        }
        return preferences.all.size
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
