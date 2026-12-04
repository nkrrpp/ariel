package com.unsupportedpastels.hermesandroid.watch

import com.unsupportedpastels.mercury.core.watch.GitHubRunPayload
import com.unsupportedpastels.mercury.core.watch.GitHubRunSummary
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Outcome of polling a GitHub Actions run from the phone. */
sealed interface GitHubCheckResult {
    data class Run(val summary: GitHubRunSummary) : GitHubCheckResult

    /** The endpoint could not answer (network, private repo, rate limit). */
    data class Unavailable(val reason: String) : GitHubCheckResult
}

/**
 * Anonymous GitHub REST poller. Public repositories answer without a token;
 * private ones return 404, which is surfaced to the user instead of retried
 * silently (the phone has no GitHub credential of its own).
 */
class GitHubRunChecker(
    private val apiBase: String = "https://api.github.com",
    private val connectTimeoutMillis: Int = 15_000,
    private val readTimeoutMillis: Int = 15_000,
) {
    suspend fun check(
        repo: String,
        runId: Long?,
        workflow: String?,
        branch: String?,
    ): GitHubCheckResult = withContext(Dispatchers.IO) {
        val path = when {
            runId != null -> "/repos/$repo/actions/runs/$runId"
            workflow != null -> buildString {
                append("/repos/").append(repo)
                append("/actions/workflows/").append(encode(workflow))
                append("/runs?per_page=1")
                branch?.let { append("&branch=").append(encode(it)) }
            }
            else -> buildString {
                append("/repos/").append(repo).append("/actions/runs?per_page=1")
                branch?.let { append("&branch=").append(encode(it)) }
            }
        }
        val connection = try {
            (URL(apiBase + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "Ariel-Android")
                connectTimeout = connectTimeoutMillis
                readTimeout = readTimeoutMillis
            }
        } catch (error: Exception) {
            return@withContext GitHubCheckResult.Unavailable("network")
        }
        try {
            when (val code = connection.responseCode) {
                200 -> {
                    val body = connection.inputStream.use { stream ->
                        val buffer = java.io.ByteArrayOutputStream()
                        val chunk = ByteArray(8 * 1024)
                        while (buffer.size() < MAX_RESPONSE_BYTES) {
                            val read = stream.read(chunk)
                            if (read <= 0) break
                            val keep = minOf(read, MAX_RESPONSE_BYTES - buffer.size())
                            buffer.write(chunk, 0, keep)
                        }
                        String(buffer.toByteArray(), Charsets.UTF_8)
                    }
                    val summary = if (runId != null) {
                        GitHubRunPayload.parseRun(body)
                    } else {
                        GitHubRunPayload.parseLatestRun(body)
                    }
                    if (summary == null) {
                        GitHubCheckResult.Unavailable("unreadable response")
                    } else {
                        GitHubCheckResult.Run(summary)
                    }
                }
                401, 403, 404 -> GitHubCheckResult.Unavailable(
                    if (code == 404) "not found (private repository or missing run)"
                    else "rate limited or forbidden (HTTP $code)",
                )
                429 -> GitHubCheckResult.Unavailable("rate limited (HTTP 429)")
                else -> GitHubCheckResult.Unavailable("GitHub returned HTTP $code")
            }
        } catch (error: Exception) {
            GitHubCheckResult.Unavailable("network")
        } finally {
            connection.disconnect()
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private companion object {
        const val MAX_RESPONSE_BYTES = 256 * 1024
    }
}
