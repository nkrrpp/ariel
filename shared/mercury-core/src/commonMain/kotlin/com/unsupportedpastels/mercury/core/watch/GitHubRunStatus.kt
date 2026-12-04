package com.unsupportedpastels.mercury.core.watch

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * The subset of a GitHub Actions run the watch needs, parsed from the REST
 * payload. Kept in the shared core so both clients agree on what "completed"
 * means and on the label shown to the user.
 */
data class GitHubRunSummary(
    val id: Long? = null,
    val name: String? = null,
    val status: String? = null,
    val conclusion: String? = null,
    val headBranch: String? = null,
    val htmlUrl: String? = null,
) {
    val isCompleted: Boolean
        get() = status.equals("completed", ignoreCase = true)

    /** `success`, `failure`, `cancelled`, … — null while the run is not completed. */
    val terminalConclusion: String?
        get() = conclusion?.takeIf(String::isNotBlank)?.lowercase()?.takeIf { isCompleted }

    fun label(): String = buildString {
        name?.takeIf(String::isNotBlank)?.let { append(it) }
        id?.let { if (isNotEmpty()) append(' ') ; append('#').append(it) }
    }.ifEmpty { "GitHub Actions run" }
}

object GitHubRunPayload {
    private val json = Json { ignoreUnknownKeys = true }

    /** Parses `GET /repos/{owner}/{repo}/actions/runs/{run_id}`. */
    fun parseRun(body: String): GitHubRunSummary? {
        val root = parseObject(body) ?: return null
        return summary(root)
    }

    /** Parses `GET /repos/{owner}/{repo}/actions/runs?per_page=N` and takes the newest run. */
    fun parseLatestRun(body: String): GitHubRunSummary? {
        val root = parseObject(body) ?: return null
        val runs = root["workflow_runs"] as? JsonArray ?: return null
        val latest = runs.firstOrNull() as? JsonObject ?: return null
        return summary(latest)
    }

    private fun parseObject(body: String): JsonObject? =
        runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()

    private fun summary(objectBody: JsonObject): GitHubRunSummary = GitHubRunSummary(
        id = objectBody["id"]?.jsonPrimitive?.longOrNull,
        name = objectBody["name"]?.jsonPrimitive?.contentOrNull,
        status = objectBody["status"]?.jsonPrimitive?.contentOrNull,
        conclusion = objectBody["conclusion"]?.jsonPrimitive?.contentOrNull,
        headBranch = objectBody["head_branch"]?.jsonPrimitive?.contentOrNull,
        htmlUrl = objectBody["html_url"]?.jsonPrimitive?.contentOrNull,
    )
}

/**
 * Backoff for repeated failed checks. GitHub's anonymous API can rate-limit a
 * poller, and a run can stay queued for a while, so interval grows to a cap
 * instead of hammering the endpoint every cycle.
 */
object WatchSchedule {
    const val FIRST_CHECK_MILLIS = 15 * 60 * 1_000L
    const val MAX_INTERVAL_MILLIS = 4 * 60 * 60 * 1_000L
    /** A GitHub watch that never resolves expires so the list cannot grow forever. */
    const val MAX_WATCH_AGE_MILLIS = 7 * 24 * 60 * 60 * 1_000L

    fun nextCheckIntervalMillis(consecutiveChecks: Int): Long {
        val step = consecutiveChecks.coerceIn(0, 8)
        var interval = FIRST_CHECK_MILLIS
        repeat(step) {
            interval = (interval * 2).coerceAtMost(MAX_INTERVAL_MILLIS)
        }
        return interval
    }

    fun expired(createdAtMillis: Long, nowMillis: Long): Boolean =
        nowMillis - createdAtMillis >= MAX_WATCH_AGE_MILLIS
}
