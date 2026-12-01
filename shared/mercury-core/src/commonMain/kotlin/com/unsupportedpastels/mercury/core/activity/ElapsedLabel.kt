package com.unsupportedpastels.mercury.core.activity

/**
 * Compact wait label for a queued prompt ("12s", "2m 05s", "1h 03m").
 *
 * The item carries its own waited duration: a queued message gives no progress
 * signal, so the only honest thing to show is how long it has been waiting.
 */
object ElapsedLabel {
    fun format(millis: Long): String {
        val seconds = (millis.coerceAtLeast(0L)) / 1000L
        return when {
            seconds < 60L -> "${seconds}s"
            seconds < 3_600L -> "${seconds / 60L}m ${(seconds % 60L).toString().padStart(2, '0')}s"
            else -> "${seconds / 3_600L}h ${((seconds % 3_600L) / 60L).toString().padStart(2, '0')}m"
        }
    }
}
