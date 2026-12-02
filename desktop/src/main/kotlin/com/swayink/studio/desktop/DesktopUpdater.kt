package com.swayink.studio.desktop

import com.swayink.studio.update.GithubLatestRelease
import com.swayink.studio.update.GithubReleaseAsset
import com.swayink.studio.update.SemVerComparator
import com.swayink.studio.update.UpdateRepoHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.awt.Desktop
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

const val DESKTOP_APP_VERSION = "1.2.2"

sealed class DesktopUpdateState {
    data object Idle : DesktopUpdateState()
    data object Checking : DesktopUpdateState()
    data object RepoNotConfigured : DesktopUpdateState()
    data object UpToDate : DesktopUpdateState()

    data class Available(
        val tagName: String,
        val title: String,
        val changelog: String,
        val downloadUrl: String?,
        val assetName: String?,
        val sizeBytes: Long,
        val htmlUrl: String
    ) : DesktopUpdateState()

    data class Downloading(
        val tagName: String,
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : DesktopUpdateState()

    data class Applied(
        val tagName: String,
        val installDir: File,
        val restartExecutable: File?
    ) : DesktopUpdateState()

    data class Downloaded(
        val tagName: String,
        val file: File,
        val htmlUrl: String
    ) : DesktopUpdateState()

    data class Error(val message: String) : DesktopUpdateState()
}

object DesktopUpdater {
    private val json = Json { ignoreUnknownKeys = true }

    fun isWindowsOs(osName: String = System.getProperty("os.name").orEmpty()): Boolean {
        return osName.contains("win", ignoreCase = true)
    }

    fun selectBestAsset(
        assets: List<GithubReleaseAsset>,
        isWindows: Boolean = isWindowsOs()
    ): GithubReleaseAsset? {
        if (assets.isEmpty()) return null
        return if (isWindows) {
            assets.firstOrNull {
                it.name.contains("windows", ignoreCase = true) && it.name.endsWith(".zip", ignoreCase = true)
            } ?: assets.firstOrNull {
                it.name.contains("windows", ignoreCase = true) && it.name.endsWith(".jar", ignoreCase = true)
            } ?: assets.firstOrNull {
                it.name.endsWith(".exe", ignoreCase = true)
            } ?: assets.firstOrNull {
                it.name.endsWith(".zip", ignoreCase = true)
            }
        } else {
            assets.firstOrNull {
                it.name.contains("linux", ignoreCase = true) && it.name.endsWith(".tar.gz", ignoreCase = true)
            } ?: assets.firstOrNull {
                it.name.contains("linux", ignoreCase = true) && it.name.endsWith(".jar", ignoreCase = true)
            } ?: assets.firstOrNull {
                it.name.endsWith(".tar.gz", ignoreCase = true)
            } ?: assets.firstOrNull {
                it.name.endsWith(".jar", ignoreCase = true)
            }
        }
    }

    suspend fun checkLatestRelease(
        repoSlug: String,
        currentVersionName: String
    ): DesktopUpdateState = withContext(Dispatchers.IO) {
        val cleanSlug = UpdateRepoHelper.normalizeRepoSlug(repoSlug)
        if (!cleanSlug.contains('/') || cleanSlug.split('/').size != 2) {
            return@withContext DesktopUpdateState.RepoNotConfigured
        }

        val apiUrl = "https://api.github.com/repos/$cleanSlug/releases/latest"
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "SwayInk-Desktop/$currentVersionName")
            }

            val code = conn.responseCode
            if (code == 404) {
                return@withContext DesktopUpdateState.Error("Release not found (404): $cleanSlug")
            }
            if (code !in 200..299) {
                return@withContext DesktopUpdateState.Error("GitHub API error: HTTP $code")
            }

            val bodyText = conn.inputStream.bufferedReader().use { it.readText() }
            val release = json.decodeFromString<GithubLatestRelease>(bodyText)
            if (release.tagName.isBlank()) {
                return@withContext DesktopUpdateState.Error("Missing tag_name in release payload.")
            }

            if (!SemVerComparator.isNewerVersion(release.tagName, currentVersionName)) {
                return@withContext DesktopUpdateState.UpToDate
            }

            val bestAsset = selectBestAsset(release.assets)
            DesktopUpdateState.Available(
                tagName = release.tagName,
                title = release.name.ifBlank { release.tagName },
                changelog = release.body.trim(),
                downloadUrl = bestAsset?.browserDownloadUrl,
                assetName = bestAsset?.name,
                sizeBytes = bestAsset?.size ?: 0L,
                htmlUrl = release.htmlUrl.ifBlank { "https://github.com/$cleanSlug/releases/latest" }
            )
        } catch (t: Throwable) {
            DesktopUpdateState.Error(t.message ?: "Update check failed")
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun downloadAndApply(
        available: DesktopUpdateState.Available,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): DesktopUpdateState = withContext(Dispatchers.IO) {
        val url = available.downloadUrl
            ?: return@withContext DesktopUpdateState.Error("No desktop asset found in release.")
        val fileName = available.assetName?.takeIf { it.isNotBlank() }
            ?: "swayink-update-${available.tagName}"
        val updatesDir = resolveUpdatesDir().apply { mkdirs() }
        val destFile = File(updatesDir, fileName)
        val tmpFile = File(updatesDir, "$fileName.part")

        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("User-Agent", "SwayInk-Desktop")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext DesktopUpdateState.Error("Download failed: HTTP $code")
            }

            val total = conn.contentLengthLong.takeIf { it > 0L } ?: available.sizeBytes
            var downloaded = 0L
            conn.inputStream.use { input ->
                FileOutputStream(tmpFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded, total)
                    }
                }
            }
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }

            val applied = tryApplyInPlace(available.tagName, destFile)
            applied ?: DesktopUpdateState.Downloaded(
                tagName = available.tagName,
                file = destFile,
                htmlUrl = available.htmlUrl
            )
        } catch (t: Throwable) {
            tmpFile.delete()
            DesktopUpdateState.Error(t.message ?: "Download failed")
        } finally {
            conn?.disconnect()
        }
    }

    private fun tryApplyInPlace(tagName: String, archiveFile: File): DesktopUpdateState.Applied? {
        if (isWindowsOs()) return null
        if (!archiveFile.name.endsWith(".tar.gz", ignoreCase = true)) return null

        val installDir = resolveLinuxInstallDir() ?: return null
        if (!installDir.exists() && !installDir.mkdirs()) return null
        if (!installDir.canWrite()) return null

        val proc = ProcessBuilder(
            "tar",
            "-xzf",
            archiveFile.absolutePath,
            "--strip-components=1",
            "-C",
            installDir.absolutePath
        ).redirectErrorStream(true).start()
        val exitCode = proc.waitFor()
        if (exitCode != 0) return null

        val executable = File(installDir, "bin/SwayInk").takeIf { it.exists() }
        executable?.setExecutable(true)
        return DesktopUpdateState.Applied(
            tagName = tagName,
            installDir = installDir,
            restartExecutable = executable
        )
    }

    private fun resolveLinuxInstallDir(): File? {
        val codeSource = DesktopUpdater::class.java.protectionDomain?.codeSource?.location?.toURI()
        val jarFile = codeSource?.let { runCatching { File(it) }.getOrNull() }
        // Packaged Linux layout: <installDir>/lib/app/<jar>
        val parentApp = jarFile?.parentFile
        val parentLib = parentApp?.parentFile
        val rootFromJar = parentLib?.parentFile
        if (rootFromJar != null && File(rootFromJar, "bin/SwayInk").exists() && rootFromJar.canWrite()) {
            return rootFromJar
        }
        val defaultLocalOpt = File(System.getProperty("user.home"), ".local/opt/SwayInk")
        return if (defaultLocalOpt.exists() && defaultLocalOpt.canWrite()) defaultLocalOpt else null
    }

    private fun resolveUpdatesDir(): File {
        return if (isWindowsOs()) {
            val appData = System.getenv("APPDATA")
                ?.takeIf { it.isNotBlank() }
                ?: System.getProperty("user.home")
            File(File(appData, "SwayInk"), "updates")
        } else {
            File(System.getProperty("user.home"), ".local/share/swayink/updates")
        }
    }

    fun openUrl(url: String) {
        if (url.isBlank()) return
        runCatching {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI(url))
                return
            }
        }
        if (!isWindowsOs()) {
            runCatching { ProcessBuilder("xdg-open", url).start() }
        }
    }

    fun openFileLocation(file: File) {
        val target = if (file.isDirectory) file else (file.parentFile ?: file)
        runCatching {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(target)
                return
            }
        }
        if (!isWindowsOs()) {
            runCatching { ProcessBuilder("xdg-open", target.absolutePath).start() }
        }
    }

    fun launchAndExit(executable: File) {
        runCatching {
            ProcessBuilder(executable.absolutePath).start()
            kotlin.system.exitProcess(0)
        }
    }
}
