package com.swayink.studio.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

object SemVerComparator {
    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val (rNums, rPre) = parseVersion(remoteTag)
        val (cNums, cPre) = parseVersion(currentVersion)
        val len = maxOf(rNums.size, cNums.size)
        for (i in 0 until len) {
            val r = rNums.getOrElse(i) { 0 }
            val c = cNums.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        // Stable release (no pre-release suffix) is newer than a pre-release of the same core numbers
        if (rPre == null && cPre != null) return true
        if (rPre != null && cPre == null) return false
        if (rPre != null && cPre != null) return rPre > cPre
        return false
    }

    private fun parseVersion(raw: String): Pair<List<Int>, String?> {
        val trimmed = raw.trim().removePrefix("v").removePrefix("V")
        val dashIdx = trimmed.indexOf('-')
        val core = if (dashIdx >= 0) trimmed.substring(0, dashIdx) else trimmed
        val suffix = if (dashIdx >= 0) trimmed.substring(dashIdx + 1).ifBlank { null } else null
        val nums = core.split('.').map { part ->
            part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        }
        return nums to suffix
    }
}

@Serializable
data class GithubReleaseAsset(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val size: Long = 0L
)

@Serializable
data class GithubLatestRelease(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<GithubReleaseAsset> = emptyList()
)

object UpdateRepoHelper {
    fun normalizeRepoSlug(raw: String): String {
        var s = raw.trim()
        val lower = s.lowercase()
        when {
            lower.startsWith("https://github.com/") -> s = s.substring("https://github.com/".length)
            lower.startsWith("http://github.com/") -> s = s.substring("http://github.com/".length)
            lower.startsWith("github.com/") -> s = s.substring("github.com/".length)
        }
        s = s.trim('/')
        if (s.endsWith(".git", ignoreCase = true)) {
            s = s.dropLast(4).trimEnd('/')
        }
        val parts = s.split('/').filter { it.isNotBlank() }
        return if (parts.size >= 2) "${parts[0]}/${parts[1]}" else s
    }
}
