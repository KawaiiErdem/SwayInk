package com.swayink.studio.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

sealed class UpdateUiState {
    data object Idle : UpdateUiState()
    data object Checking : UpdateUiState()
    data object RepoNotConfigured : UpdateUiState()
    data object UpToDate : UpdateUiState()
    data class Available(
        val tagName: String,
        val title: String,
        val changelog: String,
        val apkDownloadUrl: String?,
        val sizeBytes: Long,
        val htmlUrl: String
    ) : UpdateUiState()

    data class Downloading(
        val tagName: String,
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateUiState()

    data class ReadyToInstall(
        val tagName: String,
        val apkFile: File
    ) : UpdateUiState()

    data class Error(val message: String) : UpdateUiState()
}

enum class InstallLaunchResult {
    LAUNCHED,
    NEEDS_PERMISSION
}

class AppUpdater(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        fun normalizeRepoSlug(raw: String): String = UpdateRepoHelper.normalizeRepoSlug(raw)
    }

    suspend fun checkLatestRelease(
        repoSlug: String,
        currentVersionName: String
    ): UpdateUiState = withContext(Dispatchers.IO) {
        val cleanSlug = normalizeRepoSlug(repoSlug)
        if (!cleanSlug.contains('/') || cleanSlug.split('/').size != 2) {
            return@withContext UpdateUiState.RepoNotConfigured
        }

        val apiUrl = "https://api.github.com/repos/$cleanSlug/releases/latest"
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "SwayInk-Android/$currentVersionName")
            }

            val code = conn.responseCode
            if (code == 404) {
                return@withContext UpdateUiState.Error("Yayınlanmış sürüm bulunamadı (404): $cleanSlug")
            }
            if (code !in 200..299) {
                return@withContext UpdateUiState.Error("GitHub API hatası: HTTP $code")
            }

            val bodyText = conn.inputStream.bufferedReader().use { it.readText() }
            val release = json.decodeFromString<GithubLatestRelease>(bodyText)
            if (release.tagName.isBlank()) {
                return@withContext UpdateUiState.UpToDate
            }

            if (!SemVerComparator.isNewerVersion(release.tagName, currentVersionName)) {
                return@withContext UpdateUiState.UpToDate
            }

            val apkAsset = release.assets.firstOrNull { asset ->
                asset.name.endsWith(".apk", ignoreCase = true)
            }
            UpdateUiState.Available(
                tagName = release.tagName,
                title = release.name.ifBlank { release.tagName },
                changelog = release.body.trim(),
                apkDownloadUrl = apkAsset?.browserDownloadUrl,
                sizeBytes = apkAsset?.size ?: 0L,
                htmlUrl = release.htmlUrl.ifBlank { "https://github.com/$cleanSlug/releases/latest" }
            )
        } catch (e: Exception) {
            UpdateUiState.Error(e.localizedMessage ?: "Bağlantı hatası")
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun downloadReleaseApk(
        downloadUrl: String,
        tagName: String,
        expectedSizeBytes: Long,
        onProgress: (Float, Long, Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Remove previous cached APKs to keep storage clean
        updatesDir.listFiles()?.forEach { old ->
            if (old.isFile && old.name.endsWith(".apk")) old.delete()
        }

        val safeTag = tagName.replace(Regex("[^a-zA-Z0-9._-]+"), "_")
        val destFile = File(updatesDir, "SwayInk-$safeTag.apk")
        val tmpFile = File(updatesDir, "SwayInk-$safeTag.apk.tmp")

        var currentUrl = downloadUrl
        var redirects = 0
        var conn: HttpURLConnection? = null

        try {
            while (redirects < 6) {
                val c = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "SwayInk-Android")
                }
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location")
                    c.disconnect()
                    if (loc.isNullOrBlank()) error("Yönlendirme adresi boş")
                    currentUrl = loc
                    redirects++
                } else {
                    conn = c
                    break
                }
            }

            val activeConn = conn ?: error("İndirme bağlantısı açılamadı")
            if (activeConn.responseCode !in 200..299) {
                error("İndirme başarısız: HTTP ${activeConn.responseCode}")
            }

            val total = activeConn.contentLengthLong.takeIf { it > 0 } ?: expectedSizeBytes.coerceAtLeast(1L)
            val buffer = ByteArray(16 * 1024)
            var downloaded = 0L

            activeConn.inputStream.use { input ->
                FileOutputStream(tmpFile).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f), downloaded, total)
                    }
                    output.flush()
                }
            }
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
            destFile
        } finally {
            conn?.disconnect()
        }
    }

    fun installDownloadedApk(apkFile: File): InstallLaunchResult {
        if (!context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(permIntent)
            return InstallLaunchResult.NEEDS_PERMISSION
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return InstallLaunchResult.LAUNCHED
    }
}
