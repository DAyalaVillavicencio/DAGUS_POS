package com.example.dagus.data.service

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class GitHubReleaseInfo(
    val tagName: String,
    val releaseName: String,
    val body: String,
    val publishedAtIso: String,
    val updatedAtMillis: Long,
    val assetName: String,
    val downloadUrl: String,
    val assetSizeBytes: Long
) {
    fun formattedSizeMb(): String {
        if (assetSizeBytes <= 0L) return ""
        val mb = assetSizeBytes.toDouble() / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }

    fun formattedBuildDate(): String {
        if (updatedAtMillis <= 0L) return publishedAtIso.ifBlank { "Desconocida" }
        val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        return fmt.format(Date(updatedAtMillis))
    }
}

data class AppUpdateUiState(
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val installedVersionLabel: String = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
    val installedDateLabel: String = "",
    val availableRelease: GitHubReleaseInfo? = null,
    val isUpdateAvailable: Boolean = false,
    val statusMessage: String? = null,
    val errorDetail: String? = null
)

/**
 * In-app updater that checks GitHub Releases (`DAyalaVillavicencio/DAGUS_POS`, tag `latest`),
 * compares the release build timestamp/version against the installed APK, downloads `app-debug.apk`
 * into the app cache directory, and launches Android's native package installer via FileProvider.
 */
class AppUpdaterService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun getInstalledBuildTimestampMillis(context: Context): Long {
        val pkgTime = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.lastUpdateTime.takeIf { it > 0L } ?: info.firstInstallTime
        }.getOrDefault(0L)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedReleaseTime = prefs.getLong(KEY_LAST_INSTALLED_RELEASE_TS, 0L)
        return maxOf(pkgTime, savedReleaseTime)
    }

    fun formatTimestamp(millis: Long): String {
        if (millis <= 0L) return ""
        val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        return fmt.format(Date(millis))
    }

    suspend fun checkForUpdate(context: Context): Result<Pair<GitHubReleaseInfo, Boolean>> =
        withContext(Dispatchers.IO) {
            if (SupabaseConfigResolver.disableNetworkForTests) {
                return@withContext Result.failure(IllegalStateException("Modo prueba local sin red"))
            }
            runCatching {
                val request = Request.Builder()
                    .url(GITHUB_LATEST_RELEASE_URL)
                    .addHeader("Accept", "application/vnd.github+json")
                    .addHeader("User-Agent", "DAGUS-POS-Android/${BuildConfig.VERSION_NAME}")
                    .get()
                    .build()

                client.newCall(request).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.code == 404) {
                        throw IllegalStateException("No se encontró el release 'latest' en GitHub.")
                    }
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("GitHub API respondió HTTP ${resp.code}: ${body.take(160)}")
                    }
                    val release = parseGitHubReleaseJson(body)
                        ?: throw IllegalStateException("El release 'latest' no contiene el archivo $TARGET_APK_NAME.")
                    val installedTs = getInstalledBuildTimestampMillis(context)
                    val newer = isRemoteReleaseNewer(
                        remote = release,
                        installedTimeMillis = installedTs,
                        installedVersionName = BuildConfig.VERSION_NAME,
                        installedVersionCode = BuildConfig.VERSION_CODE
                    )
                    release to newer
                }
            }
        }

    suspend fun downloadApkToCache(
        context: Context,
        release: GitHubReleaseInfo,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!isAllowedGitHubDownloadUrl(release.downloadUrl)) {
            return@withContext Result.failure(IllegalArgumentException("URL de descarga de APK no autorizada."))
        }
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val apkFile = File(updatesDir, TARGET_APK_NAME)
            val tempFile = File(updatesDir, "$TARGET_APK_NAME.part")
            if (tempFile.exists()) tempFile.delete()

            val request = Request.Builder()
                .url(release.downloadUrl)
                .addHeader("User-Agent", "DAGUS-POS-Android/${BuildConfig.VERSION_NAME}")
                .get()
                .build()

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Error al descargar APK (HTTP ${resp.code}).")
                }
                val respBody = resp.body ?: throw IllegalStateException("Respuesta vacía al descargar el APK.")
                val totalBytes = respBody.contentLength().takeIf { it > 0L } ?: release.assetSizeBytes

                respBody.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(8192)
                        var downloaded = 0L
                        var lastReported = -1f
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                val pct = (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                if (pct - lastReported >= 0.02f || pct >= 1f) {
                                    lastReported = pct
                                    onProgress(pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (!tempFile.exists() || tempFile.length() < 1024L) {
                tempFile.delete()
                throw IllegalStateException("El APK descargado está incompleto o vacío.")
            }
            if (apkFile.exists()) apkFile.delete()
            if (!tempFile.renameTo(apkFile)) {
                tempFile.copyTo(apkFile, overwrite = true)
                tempFile.delete()
            }

            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_LAST_INSTALLED_RELEASE_TS, release.updatedAtMillis)
                .apply()

            onProgress(1f)
            apkFile
        }
    }

    /**
     * Launches Android's native package installer for the cached APK via FileProvider.
     * Returns `Result.success(true)` if the installer opened, or `Result.success(false)` if Android
     * first redirected the user to grant "Install unknown apps" permission.
     */
    fun launchNativeApkInstaller(context: Context, apkFile: File): Result<Boolean> = runCatching {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            throw IllegalStateException("No se encontró el archivo APK descargado en caché.")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(permIntent)
            return@runCatching false
        }

        val authority = "${context.packageName}.fileprovider"
        val apkUri = FileProvider.getUriForFile(context, authority, apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(installIntent)
        true
    }

    companion object {
        const val GITHUB_LATEST_RELEASE_URL =
            "https://api.github.com/repos/DAyalaVillavicencio/DAGUS_POS/releases/tags/latest"
        const val TARGET_APK_NAME = "app-debug.apk"
        private const val PREFS_NAME = "dagus_app_updater_prefs"
        private const val KEY_LAST_INSTALLED_RELEASE_TS = "last_installed_release_ts"
        private val SEMVER_REGEX = Regex("""v?(\d+\.\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
        private val BUILD_CODE_REGEX = Regex("""(?:build|code|versionCode)\s*[:#-]?\s*(\d+)""", RegexOption.IGNORE_CASE)

        fun isAllowedGitHubDownloadUrl(rawUrl: String): Boolean {
            val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return false
            if (parsed.scheme != "https") return false
            val host = parsed.host.lowercase(Locale.ROOT)
            return host == "github.com" ||
                host.endsWith(".github.com") ||
                host == "githubusercontent.com" ||
                host.endsWith(".githubusercontent.com")
        }

        fun parseGitHubReleaseJson(jsonStr: String): GitHubReleaseInfo? {
            if (jsonStr.isBlank()) return null
            val root = runCatching { JSONObject(jsonStr) }.getOrNull() ?: return null
            val assets = root.optJSONArray("assets") ?: return null

            var chosenAsset: JSONObject? = null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name").trim()
                if (name.equals(TARGET_APK_NAME, ignoreCase = true)) {
                    chosenAsset = asset
                    break
                }
                if (chosenAsset == null && name.endsWith(".apk", ignoreCase = true)) {
                    chosenAsset = asset
                }
            }
            val asset = chosenAsset ?: return null
            val downloadUrl = asset.optString("browser_download_url").trim()
            if (!isAllowedGitHubDownloadUrl(downloadUrl)) return null

            val assetUpdatedIso = asset.optString("updated_at").trim()
            val publishedIso = root.optString("published_at").trim()
            val createdIso = root.optString("created_at").trim()

            val updatedAtMillis = maxOf(
                parseIsoUtcMillis(assetUpdatedIso),
                parseIsoUtcMillis(publishedIso),
                parseIsoUtcMillis(createdIso)
            )
            val bestIso = assetUpdatedIso.ifBlank { publishedIso.ifBlank { createdIso } }

            return GitHubReleaseInfo(
                tagName = root.optString("tag_name").trim().ifBlank { "latest" },
                releaseName = root.optString("name").trim().ifBlank { "DAGUS POS (latest)" },
                body = root.optString("body").trim(),
                publishedAtIso = bestIso,
                updatedAtMillis = updatedAtMillis,
                assetName = asset.optString("name").trim().ifBlank { TARGET_APK_NAME },
                downloadUrl = downloadUrl,
                assetSizeBytes = asset.optLong("size", 0L)
            )
        }

        fun isRemoteReleaseNewer(
            remote: GitHubReleaseInfo,
            installedTimeMillis: Long,
            installedVersionName: String,
            installedVersionCode: Int
        ): Boolean {
            val combinedMeta = "${remote.releaseName} ${remote.body}"
            BUILD_CODE_REGEX.find(combinedMeta)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { remoteCode ->
                if (remoteCode > installedVersionCode) return true
            }
            SEMVER_REGEX.find(remote.releaseName)?.groupValues?.getOrNull(1)?.let { remoteVer ->
                if (compareVersionNames(remoteVer, installedVersionName) > 0) return true
            }
            if (remote.updatedAtMillis > 0L && installedTimeMillis > 0L) {
                return remote.updatedAtMillis > installedTimeMillis + 60_000L
            }
            return remote.updatedAtMillis > 0L
        }

        internal fun compareVersionNames(a: String, b: String): Int {
            val partsA = a.split('.').mapNotNull { it.toIntOrNull() }
            val partsB = b.split('.').mapNotNull { it.toIntOrNull() }
            val len = maxOf(partsA.size, partsB.size)
            for (i in 0 until len) {
                val va = partsA.getOrElse(i) { 0 }
                val vb = partsB.getOrElse(i) { 0 }
                if (va != vb) return va.compareTo(vb)
            }
            return 0
        }

        internal fun parseIsoUtcMillis(raw: String): Long {
            val trimmed = raw.trim()
            if (trimmed.length < 10) return 0L
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
                "yyyy-MM-dd'T'HH:mm:ssXXX"
            )
            for (pattern in patterns) {
                val parsed = runCatching {
                    val fmt = SimpleDateFormat(pattern, Locale.US)
                    if (pattern.endsWith("'Z'")) {
                        fmt.timeZone = TimeZone.getTimeZone("UTC")
                    }
                    fmt.parse(trimmed)?.time ?: 0L
                }.getOrDefault(0L)
                if (parsed > 0L) return parsed
            }
            return 0L
        }
    }
}
