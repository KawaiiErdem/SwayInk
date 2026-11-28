package com.swayink.studio.data

import android.content.Context
import com.swayink.studio.core.engine.SPenSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.io.File
import java.io.FileOutputStream

class SettingsRepository(context: Context) {

    private val settingsFile = File(context.filesDir, "spen_settings.json")

    suspend fun load(): SPenSettings = withContext(Dispatchers.IO) {
        if (!settingsFile.exists()) return@withContext SPenSettings()
        val decoded = runCatching {
            StudioJson.codec.decodeFromString<SPenSettings>(settingsFile.readText())
        }.getOrDefault(SPenSettings())
        if (decoded.updateRepoSlug.isBlank() ||
            decoded.updateRepoSlug.equals("emnokr87-del/SwayInk", ignoreCase = true)
        ) {
            decoded.copy(updateRepoSlug = SPenSettings.DEFAULT_UPDATE_REPO)
        } else {
            decoded
        }
    }

    suspend fun save(settings: SPenSettings) = withContext(Dispatchers.IO) {
        settingsFile.parentFile?.mkdirs()
        val bytes = StudioJson.codec.encodeToString(settings).toByteArray(Charsets.UTF_8)
        val tmp = File(settingsFile.parentFile, "${settingsFile.name}.tmp")
        FileOutputStream(tmp).use { fos ->
            fos.write(bytes)
            fos.flush()
            fos.fd.sync()
        }
        if (!tmp.renameTo(settingsFile)) {
            settingsFile.writeBytes(bytes)
            tmp.delete()
        }
    }
}
