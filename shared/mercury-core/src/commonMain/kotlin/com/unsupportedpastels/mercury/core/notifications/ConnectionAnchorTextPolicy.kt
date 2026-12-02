package com.unsupportedpastels.mercury.core.notifications

/**
 * Text for the persistent connection surface: the Android foreground service
 * notification that keeps the app process (and therefore the live socket)
 * alive while the user is away, and the equivalent iOS background status.
 *
 * Decided here so both clients show the same words. The surface has two
 * states that share one slot — running turns win over plain connection
 * status, because "Hermes is working" is what the user cares about.
 */
object ConnectionAnchorTextPolicy {
    /** Fallback server label when the snapshot has none yet. */
    const val UNKNOWN_SERVER_LABEL = "Hermes"

    /** Notification title for the anchor slot. */
    fun title(activeCount: Int, connected: Boolean): String = when {
        activeCount > 0 -> NotificationTextPolicy.activeTurnTitle(activeCount)
        connected -> "Hermes is connected"
        else -> "Reconnecting to Hermes"
    }

    /** Notification body for the anchor slot. */
    fun text(activeCount: Int, connected: Boolean, serverLabel: String?): String {
        if (activeCount > 0) return "Keeping live responses connected"
        val label = serverLabel?.trim()?.takeIf(String::isNotEmpty) ?: UNKNOWN_SERVER_LABEL
        return when {
            connected -> "$label · Connected"
            else -> "$label · Reconnecting"
        }
    }
}
