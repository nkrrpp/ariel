package com.unsupportedpastels.hermesandroid.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Fork-only self update. The fork is not on Play, so a public dist repo carries the
 * newest debug APK plus a manifest: the app reads the manifest, compares version
 * codes, downloads the APK over HTTPS and hands it to the system installer.
 */
@Serializable
data class ForkUpdate(
    val versionCode: Int,
    val versionName: String,
    val file: String = "mercury-fork.apk",
    val sha256: String? = null,
    val size: Long? = null,
    val commit: String? = null,
    val notes: String? = null,
)

object ForkUpdatePolicy {
    private const val DIST_BASE = "https://github.com/nkrrpp/mercury-dist/releases/latest/download"

    val manifestUrl: String = "$DIST_BASE/update.json"

    fun apkUrl(update: ForkUpdate): String = "$DIST_BASE/${update.file}"

    fun isNewer(remote: ForkUpdate, currentVersionCode: Int): Boolean = remote.versionCode > currentVersionCode
}

class ForkUpdater(
    private val fetch: suspend (String) -> ByteArray = ::fetchBytes,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Returns the published build only when it is newer than [currentVersionCode]. */
    suspend fun check(currentVersionCode: Int): ForkUpdate? = runCatching {
        checkOrThrow(currentVersionCode)
    }.getOrNull()

    /**
     * Same lookup, but a failed or unparsable manifest surfaces instead of reading as
     * "up to date". A cached or blocked response used to look exactly like a phone
     * that already had the newest build.
     */
    suspend fun checkOrThrow(currentVersionCode: Int): ForkUpdate? {
        val manifest = json.decodeFromString<ForkUpdate>(fetch(ForkUpdatePolicy.manifestUrl).decodeToString())
        return manifest.takeIf { ForkUpdatePolicy.isNewer(it, currentVersionCode) }
    }

    /**
     * Streams the APK into [target] and returns it once the bytes match the manifest.
     * A mismatch deletes the file so the installer never sees a truncated build.
     */
    suspend fun download(
        update: ForkUpdate,
        target: File,
        onProgress: (Float) -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        val expected = update.sha256?.lowercase()
        val connection = (URL(ForkUpdatePolicy.apkUrl(update)).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            requestMethod = "GET"
        }
        try {
            if (connection.responseCode !in 200..299) {
                error("Download failed: HTTP ${connection.responseCode}")
            }
            val total = connection.contentLengthLong.takeIf { it > 0 } ?: update.size ?: -1L
            val digest = MessageDigest.getInstance("SHA-256")
            target.parentFile?.mkdirs()
            var written = 0L
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        written += read
                        if (total > 0) onProgress((written.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
            if (expected != null && actual != expected) {
                target.delete()
                error("Downloaded build does not match the published checksum")
            }
            target
        } finally {
            connection.disconnect()
        }
    }

    /** Opens the system installer for a downloaded APK via our FileProvider. */
    fun install(context: Context, apk: File) {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    companion object {
        /** Version code of the installed app, used as the comparison baseline. */
        fun installedVersionCode(context: Context): Int {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            @Suppress("DEPRECATION")
            return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                info.longVersionCode.toInt()
            } else {
                info.versionCode
            }
        }

        fun updateDir(context: Context): File = File(context.cacheDir, "fork-update")
    }
}

private suspend fun fetchBytes(url: String): ByteArray = withContext(Dispatchers.IO) {
    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 20_000
        instanceFollowRedirects = true
        requestMethod = "GET"
        // The dist repo answers from a rolling `latest` tag behind a CDN. A cached
        // manifest keeps offering the build the phone already installed, which reads
        // as "you are up to date" while a newer APK exists.
        useCaches = false
        setRequestProperty("Cache-Control", "no-cache")
        setRequestProperty("Pragma", "no-cache")
    }
    try {
        if (connection.responseCode !in 200..299) error("HTTP ${connection.responseCode}")
        connection.inputStream.use { it.readBytes() }
    } finally {
        connection.disconnect()
    }
}
