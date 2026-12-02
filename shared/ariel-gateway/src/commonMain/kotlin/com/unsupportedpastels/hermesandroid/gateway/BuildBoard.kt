package com.unsupportedpastels.hermesandroid.gateway

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * One CI run the host is following (`state/builds.json`).
 *
 * The host writes this board — the phone never talks to GitHub, so no token ships to the device.
 * [step] is the runner's current step name when GitHub reports one; "which job is running" is the
 * finest granularity the API offers, so nothing here pretends to be a percentage.
 */
data class BuildRun(
    val repo: String,
    val runId: Long,
    val workflow: String? = null,
    val status: String? = null,
    val conclusion: String? = null,
    val runner: String? = null,
    val step: String? = null,
    val label: String? = null,
    val htmlUrl: String? = null,
    val stale: Boolean = false,
) {
    val isActive: Boolean get() = conclusion == null && status != "completed"
    val isFailure: Boolean get() = conclusion?.lowercase() in setOf("failure", "timed_out", "cancelled", "startup_failure")
}

/**
 * The board as the app reads it: active runs first, then whatever finished inside the host's
 * retention window. An empty or unreadable board is simply "nothing running".
 */
data class BuildBoard(val runs: List<BuildRun> = emptyList(), val updatedAtEpochSeconds: Long = 0) {
    val active: List<BuildRun> get() = runs.filter { it.isActive }
    val hasActive: Boolean get() = active.isNotEmpty()
}

internal fun parseBuildBoard(text: String): BuildBoard {
    val root = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()
        ?: return BuildBoard()
    val runs = (root["runs"] as? JsonArray).orEmpty().mapNotNull { element ->
        val run = element as? JsonObject ?: return@mapNotNull null
        val repo = run.string("repo") ?: return@mapNotNull null
        val runId = run.long("run_id") ?: return@mapNotNull null
        BuildRun(
            repo = repo,
            runId = runId,
            workflow = run.string("workflow"),
            status = run.string("status"),
            conclusion = run.string("conclusion"),
            runner = run.string("runner"),
            step = run.string("step"),
            label = run.string("label")?.takeIf { it.isNotBlank() },
            htmlUrl = run.string("html_url"),
            stale = (run["stale"] as? JsonPrimitive)?.booleanOrNull == true,
        )
    }
    val updated = (root["updated"] as? JsonPrimitive)?.longOrNull ?: 0
    return BuildBoard(
        runs = runs.sortedWith(compareBy({ !it.isActive }, { it.repo }, { -it.runId })),
        updatedAtEpochSeconds = updated,
    )
}

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
