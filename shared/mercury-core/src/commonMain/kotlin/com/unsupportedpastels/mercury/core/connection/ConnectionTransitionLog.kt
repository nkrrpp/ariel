package com.unsupportedpastels.mercury.core.connection

/** One link-state change, kept so a reconnect loop can be read back instead of guessed. */
data class ConnectionTransition(
    val atMillis: Long,
    val from: String,
    val to: String,
    val reason: String? = null,
) {
    /** "12:04:31  disconnected → reconnecting (socket closed)". */
    fun describe(): String {
        val tail = reason?.takeIf(String::isNotBlank)?.let { " ($it)" }.orEmpty()
        return "${clockLabel(atMillis)}  $from → $to$tail"
    }

    private fun clockLabel(millis: Long): String {
        val totalSeconds = (millis.coerceAtLeast(0L) / 1000L) % 86_400L
        fun part(value: Long) = value.toString().padStart(2, '0')
        return "${part(totalSeconds / 3_600L)}:${part((totalSeconds % 3_600L) / 60L)}:${part(totalSeconds % 60L)}"
    }
}

/**
 * Bounded, newest-first log of link-state changes.
 *
 * Counts matter more than prose: "3 sign-in required in 10 minutes" names a token
 * problem, "11 reconnects" names a transport one. The buffer keeps only its last
 * [capacity] entries so a flapping link cannot grow the app's memory.
 */
class ConnectionTransitionLog(private val capacity: Int = 50) {
    private val entries = ArrayDeque<ConnectionTransition>()

    /** Newest first. */
    fun entries(): List<ConnectionTransition> = entries.reversed()

    fun record(transition: ConnectionTransition): Boolean {
        val previous = entries.firstOrNull()
        if (previous != null && previous.to == transition.to && previous.reason == transition.reason) {
            return false
        }
        entries.addLast(transition)
        while (entries.size > capacity) entries.removeFirst()
        return true
    }

    fun clear() = entries.clear()

    fun countOf(to: String): Int = entries.count { it.to == to }
}
