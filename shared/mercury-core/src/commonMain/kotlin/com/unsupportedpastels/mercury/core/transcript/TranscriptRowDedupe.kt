package com.unsupportedpastels.mercury.core.transcript

/**
 * Durable rows of one message can repeat after a gateway restart: the resume read
 * re-inserts the same `message_uid`, so the client draws the same reply twice and
 * the next turn's activity attaches to the wrong bubble.
 *
 * Keep the LAST occurrence of each uid (the newest row wins) and keep every row
 * that carries no uid — an unstamped row cannot be proven to be a repeat.
 */
object TranscriptRowDedupe {
    fun keepLastPerUid(uids: List<String?>): List<Int> {
        val last = HashMap<String, Int>()
        uids.forEachIndexed { index, uid ->
            if (!uid.isNullOrBlank()) last[uid] = index
        }
        return uids.indices.filter { index ->
            val uid = uids[index]
            uid.isNullOrBlank() || last[uid] == index
        }
    }
}
