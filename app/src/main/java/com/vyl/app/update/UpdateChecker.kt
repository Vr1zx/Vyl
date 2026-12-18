package com.vyl.app.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.vyl.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val releaseUrl: String,
)

/**
 * In-app updates from GitHub Releases. This is the ONLY feature that uses the
 * internet, and only when the user taps "Check for updates" in Settings.
 *
 * Release tag convention: v<versionCode>-<versionName>   e.g. v12-1.4.0
 */
object UpdateChecker {

    private const val REPO = "Vr1zx/Vyl"
    private const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"

    /** Extracts the version code from tags like "v12-1.4.0". Returns null for other shapes. */
    fun parseVersionCode(tag: String): Int? {
        val match = Regex("""^v(\d+)-.+""").matchEntire(tag.trim())
        return match?.groupValues?.get(1)?.toIntOrNull()
    }

    suspend fun checkForUpdate(): UpdateInfo? = withContext(Dispatchers.IO) {
        val connection = (URL(LATEST_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "Vyl-Android/${BuildConfig.VERSION_NAME}")
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                error("GitHub returned ${connection.responseCode}")
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name")
            val code = parseVersionCode(tag) ?: return@withContext null
            if (code <= BuildConfig.VERSION_CODE) return@withContext null

            var apkUrl = ""
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = asset.optString("browser_download_url")
                        break
                    }
                }
            }
            if (apkUrl.isBlank()) return@withContext null
            UpdateInfo(
                versionCode = code,
                versionName = tag.removePrefix("v${code}-"),
                apkUrl = apkUrl,
                releaseUrl = "https://github.com/$REPO/releases/tag/$tag",
            )
        } catch (e: Exception) {
            // Network/parse failures are failures, not "you are up to date".
            if (e is kotlinx.coroutines.CancellationException) throw e
            throw e
        } finally {
            connection.disconnect()
        }
    }

    suspend fun download(
        context: Context,
        info: UpdateInfo,
        onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val file = File(dir, "vyl-update.apk")
        val connection = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", "Vyl-Android/${BuildConfig.VERSION_NAME}")
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                error("Download failed (${connection.responseCode})")
            }
            val total = connection.contentLengthLong.coerceAtLeast(1L)
            var downloaded = 0L
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded.toFloat() / total)
                    }
                }
            }
            file
        } finally {
            connection.disconnect()
        }
    }

    fun canInstallPackages(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                android.net.Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) { }
    }

    /** Launches the system installer for a downloaded APK. Returns false when permission is missing. */
    fun installApk(context: Context, apk: File): Boolean {
        if (!canInstallPackages(context)) return false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}
