package com.unsupportedpastels.mercury.core.delegation

/**
 * Elapsed-time label for one delegated child: `0:07`, `3:12`, `1:02:33`.
 *
 * Returns `null` while the host has not reported a start time, or when the
 * clock runs backwards — callers show nothing rather than inventing a
 * duration the gateway never claimed.
 */
fun delegationElapsedLabel(startedAtEpochSeconds: Long?, nowEpochSeconds: Long): String? {
    val start = startedAtEpochSeconds ?: return null
    val elapsed = nowEpochSeconds - start
    if (elapsed < 0L) return null
    val hours = elapsed / 3600L
    val minutes = (elapsed % 3600L) / 60L
    val seconds = elapsed % 60L
    val text = StringBuilder()
    if (hours > 0L) {
        text.append(hours).append(':')
        if (minutes < 10L) text.append('0')
        text.append(minutes).append(':')
    } else {
        text.append(minutes).append(':')
    }
    if (seconds < 10L) text.append('0')
    text.append(seconds)
    return text.toString()
}

/**
 * Header badge text for the session's delegation roster: the running count,
 * or `Paused` when the host reports that spawns are paused. `null` means the
 * header shows no badge at all.
 */
fun delegationBadgeLabel(activeCount: Int, paused: Boolean): String? = when {
    paused && activeCount > 0 -> "Paused · $activeCount"
    paused -> "Paused"
    activeCount > 0 -> activeCount.toString()
    else -> null
}
