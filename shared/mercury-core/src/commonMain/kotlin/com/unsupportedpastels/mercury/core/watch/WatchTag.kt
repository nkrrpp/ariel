package com.unsupportedpastels.mercury.core.watch

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * A watch requested by the model inside an assistant response.
 *
 * The tag is a single HTML comment so it stays invisible in rendered
 * markdown, and the payload is JSON so new condition types can be added
 * without a new tag grammar:
 *
 * ```
 * <!-- ariel:watch {"v":1,"type":"github_run","repo":"owner/name","run_id":123,"note":"CI"} -->
 * <!-- ariel:watch {"v":1,"type":"remind_at","at":"2026-12-05T09:00:00+09:00","note":"standup"} -->
 * ```
 *
 * Parsing lives in the shared core because both clients must decode the same
 * contract; Android owns the WorkManager alarm and iOS owns its BGTask
 * equivalent.
 */
enum class WatchConditionType {
    GitHubRun,
    RemindAt,
    ;

    val wireValue: String
        get() = when (this) {
            GitHubRun -> "github_run"
            RemindAt -> "remind_at"
        }

    companion object {
        fun fromWire(value: String?): WatchConditionType? = when (value) {
            "github_run" -> GitHubRun
            "remind_at" -> RemindAt
            else -> null
        }
    }
}

data class WatchRequest(
    val type: WatchConditionType,
    val repo: String? = null,
    val runId: Long? = null,
    val workflow: String? = null,
    val branch: String? = null,
    /** Absolute instant in epoch milliseconds; null for GitHub watches. */
    val atEpochMillis: Long? = null,
    val note: String? = null,
) {
    /** Stable identity that makes a repeated tag idempotent. */
    fun canonicalKey(sessionId: String): String = buildString {
        append(sessionId)
        append('|').append(type.wireValue)
        append('|').append(repo.orEmpty())
        append('|').append(runId?.toString().orEmpty())
        append('|').append(workflow.orEmpty())
        append('|').append(branch.orEmpty())
        append('|').append(atEpochMillis?.toString().orEmpty())
    }

    /** Human-readable one-line label for notifications and the watch list. */
    fun label(): String = when (type) {
        WatchConditionType.GitHubRun -> buildString {
            append(repo.orEmpty())
            runId?.let { append(" #").append(it) }
            workflow?.takeIf(String::isNotBlank)?.let { append(" ").append(it) }
        }.trim().ifEmpty { "GitHub Actions" }
        WatchConditionType.RemindAt -> "Reminder"
    }
}

/**
 * Result of scanning one assistant message. The count is bounded so a runaway
 * model cannot schedule an unbounded number of background checks.
 */
data class WatchTagScan(
    val requests: List<WatchRequest>,
    val truncated: Boolean,
) {
    companion object {
        val EMPTY = WatchTagScan(emptyList(), truncated = false)
    }
}

object WatchTagParser {
    const val OPEN = "<!--"
    const val CLOSE = "-->"
    const val PREFIX = "ariel:watch"
    const val MAX_TAGS_PER_MESSAGE = 3
    const val MAX_TAG_BODY_CHARS = 2_048
    const val MAX_NOTE_CHARS = 200
    const val MAX_REPO_CHARS = 140
    const val MAX_WORKFLOW_CHARS = 200
    const val MAX_BRANCH_CHARS = 200

    private val json = Json { ignoreUnknownKeys = true }

    /** Owner/name with GitHub's allowed character set; no path traversal, no spaces. */
    private val repoPattern = Regex("^[A-Za-z0-9_.-]{1,39}/[A-Za-z0-9_.-]{1,100}$")

    /**
     * Extracts every well-formed watch tag from [text]. Malformed tags are
     * ignored rather than failing the message: a model typo must not turn a
     * completed turn into an error.
     */
    fun parse(text: String): WatchTagScan {
        if (text.isEmpty() || !text.contains(PREFIX)) return WatchTagScan.EMPTY
        val requests = mutableListOf<WatchRequest>()
        var index = 0
        while (index < text.length && requests.size < MAX_TAGS_PER_MESSAGE) {
            val open = text.indexOf(OPEN, index)
            if (open < 0) break
            val close = text.indexOf(CLOSE, open + OPEN.length)
            if (close < 0) break
            index = close + CLOSE.length
            val inner = text.substring(open + OPEN.length, close).trim()
            if (!inner.startsWith(PREFIX)) continue
            if (inner.length > MAX_TAG_BODY_CHARS) continue
            val body = inner.removePrefix(PREFIX).trim()
            parseBody(body)?.let(requests::add)
        }
        val truncated = text.indexOf(OPEN, index).let { it >= 0 } &&
            requests.size >= MAX_TAGS_PER_MESSAGE
        return WatchTagScan(requests.distinctBy { it.canonicalKey("") }, truncated)
    }

    /** Removes watch tags from text shown to the user (markdown, previews). */
    fun strip(text: String): String {
        if (!text.contains(PREFIX)) return text
        val builder = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            val open = text.indexOf(OPEN, index)
            if (open < 0) {
                builder.append(text, index, text.length)
                break
            }
            val close = text.indexOf(CLOSE, open + OPEN.length)
            if (close < 0) {
                builder.append(text, index, text.length)
                break
            }
            val inner = text.substring(open + OPEN.length, close)
            if (inner.trimStart().startsWith(PREFIX)) {
                builder.append(text, index, open)
                // Drop the trailing newline the tag usually owns so a stripped
                // message does not end with a blank line.
                index = if (text.getOrNull(close + CLOSE.length) == '\n') {
                    close + CLOSE.length + 1
                } else {
                    close + CLOSE.length
                }
            } else {
                builder.append(text, index, close + CLOSE.length)
                index = close + CLOSE.length
            }
        }
        return builder.toString()
    }

    private fun parseBody(body: String): WatchRequest? {
        if (body.isEmpty()) return null
        val element = runCatching { json.parseToJsonElement(body) }.getOrNull() ?: return null
        val objectBody = element as? JsonObject ?: return null
        val version = objectBody.string("v")?.toIntOrNull()
        if (version != null && version != 1) return null
        val type = WatchConditionType.fromWire(objectBody.string("type")) ?: return null
        val note = objectBody.string("note")?.take(MAX_NOTE_CHARS)?.trim()?.ifEmpty { null }
        return when (type) {
            WatchConditionType.GitHubRun -> {
                val repo = objectBody.string("repo")?.trim()?.take(MAX_REPO_CHARS)
                    ?.takeIf(repoPattern::matches) ?: return null
                val runId = objectBody.long("run_id") ?: objectBody.long("runId")
                val workflow = objectBody.string("workflow")?.trim()?.take(MAX_WORKFLOW_CHARS)
                    ?.ifEmpty { null }
                val branch = objectBody.string("branch")?.trim()?.take(MAX_BRANCH_CHARS)
                    ?.ifEmpty { null }
                WatchRequest(
                    type = type,
                    repo = repo,
                    runId = runId?.takeIf { it > 0 },
                    workflow = workflow,
                    branch = branch,
                    note = note,
                )
            }
            WatchConditionType.RemindAt -> {
                val at = objectBody.string("at")?.let(IsoInstant::parseToEpochMillis)
                val epoch = objectBody.long("epoch_ms") ?: objectBody.long("epochMs")
                val instant = at ?: epoch?.takeIf { it > 0 } ?: return null
                WatchRequest(
                    type = type,
                    atEpochMillis = instant,
                    note = note,
                )
            }
        }
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.longOrNull
}

/**
 * ISO-8601 instant subset used by `remind_at`.
 *
 * Supports `YYYY-MM-DDTHH:MM[:SS][.fraction](Z|±HH:MM|±HHMM)`. A missing
 * offset means UTC, matching ISO 8601; the tag documentation asks models to
 * include the user's offset.
 */
object IsoInstant {
    private val pattern = Regex(
        "^(\\d{4})-(\\d{2})-(\\d{2})[T ](\\d{2}):(\\d{2})(?::(\\d{2}))?(?:\\.\\d{1,9})?(Z|[+-]\\d{2}:?\\d{2})?$",
    )

    fun parseToEpochMillis(text: String): Long? {
        val match = pattern.matchEntire(text.trim()) ?: return null
        val groups = match.groupValues
        val year = groups[1].toInt()
        val month = groups[2].toInt()
        val day = groups[3].toInt()
        val hour = groups[4].toInt()
        val minute = groups[5].toInt()
        val second = groups[6].toIntOrNull() ?: 0
        if (month !in 1..12 || day !in 1..daysInMonth(year, month)) return null
        if (hour !in 0..23 || minute !in 0..59 || second !in 0..60) return null
        val offsetMillis = parseOffsetMillis(groups[7]) ?: return null
        val epochDays = daysFromCivil(year, month, day)
        val seconds = epochDays * 86_400L + hour * 3_600L + minute * 60L + second
        return seconds * 1_000L - offsetMillis
    }

    private fun parseOffsetMillis(zone: String): Long? = when {
        zone.isEmpty() || zone == "Z" -> 0L
        else -> {
            val sign = if (zone[0] == '-') -1 else 1
            val digits = zone.drop(1).replace(":", "")
            if (digits.length != 4) return null
            val hours = digits.substring(0, 2).toIntOrNull() ?: return null
            val minutes = digits.substring(2, 4).toIntOrNull() ?: return null
            if (hours > 18 || minutes > 59) return null
            sign * (hours * 3_600L + minutes * 60L) * 1_000L
        }
    }

    private fun daysInMonth(year: Int, month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (isLeapYear(year)) 29 else 28
        else -> 0
    }

    private fun isLeapYear(year: Int): Boolean =
        year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)

    /** Days since 1970-01-01 for a proleptic Gregorian date (Howard Hinnant's algorithm). */
    private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
        val y = if (month <= 2) year - 1 else year
        val era = (if (y >= 0) y else y - 399) / 400
        val yearOfEra = y - era * 400
        val monthIndex = (month + 9) % 12
        val dayOfYear = (153 * monthIndex + 2) / 5 + day - 1
        val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
        return era * 146_097L + dayOfEra - 719_468L
    }
}
