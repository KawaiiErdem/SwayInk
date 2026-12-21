package com.swayink.studio.templates

import com.swayink.studio.community.CommunityConfig
import com.swayink.studio.community.CommunityPost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL

class TemplateCatalogClient {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private fun httpGet(urlString: String, headers: Map<String, String> = emptyMap()): Pair<Int, String> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 10_000
                readTimeout = 20_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "SwayInkStudio/1.5")
                for ((k, v) in headers) {
                    setRequestProperty(k, v)
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            code to body
        } catch (_: Throwable) {
            0 to ""
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun fetchOnlineTemplates(
        config: CommunityConfig,
        customCatalogUrl: String = ""
    ): List<DrawingTemplate> = withContext(Dispatchers.IO) {
        val cleanCustom = customCatalogUrl.trim()
        if (cleanCustom.startsWith("https://") || cleanCustom.startsWith("http://")) {
            val (code, body) = httpGet(cleanCustom)
            if (code in 200..299 && body.isNotBlank()) {
                val entries = parseCustomCatalog(body)
                if (entries.isNotEmpty()) {
                    return@withContext entries.map { it.toDrawingTemplate() }
                }
            }
        }
        if (!config.isConfigured) return@withContext emptyList()
        val anonKey = config.anonKey.trim()
        val headers = mutableMapOf("apikey" to anonKey)
        if (anonKey.startsWith("eyJ")) {
            headers["Authorization"] = "Bearer $anonKey"
        }
        val url = "${config.normalizedUrl()}/rest/v1/template_catalog?is_active=eq.true&order=created_at.desc&limit=200"
        val (code, body) = httpGet(url, headers)
        if (code !in 200..299 || body.isBlank()) return@withContext emptyList()
        runCatching {
            json.decodeFromString<List<RemoteTemplateEntry>>(body).map { it.toDrawingTemplate() }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchCommunityTemplates(config: CommunityConfig): List<DrawingTemplate> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) return@withContext emptyList()
        val anonKey = config.anonKey.trim()
        val headers = mutableMapOf("apikey" to anonKey)
        if (anonKey.startsWith("eyJ")) {
            headers["Authorization"] = "Bearer $anonKey"
        }
        val url = "${config.normalizedUrl()}/rest/v1/community_posts?status=eq.published&is_template=eq.true&order=created_at.desc&limit=100"
        val (code, body) = httpGet(url, headers)
        if (code !in 200..299 || body.isBlank()) return@withContext emptyList()
        runCatching {
            json.decodeFromString<List<CommunityPost>>(body).map { post ->
                DrawingTemplate(
                    id = "comm_${post.id}",
                    titleTr = post.title,
                    category = TemplateCategory.fromSlug(post.templateCategory),
                    tags = listOf("topluluk", post.authorName),
                    source = TemplateSource.COMMUNITY,
                    canvasWidth = post.width.coerceIn(256, 4096),
                    canvasHeight = post.height.coerceIn(256, 4096),
                    license = "Topluluk Paylaşımı",
                    sourceName = post.authorName,
                    authorName = post.authorName,
                    imageUrl = post.mediaUrl,
                    thumbnailUrl = post.mediaUrl
                )
            }
        }.getOrDefault(emptyList())
    }

    internal fun parseCustomCatalog(raw: String): List<RemoteTemplateEntry> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        return if (trimmed.startsWith("[")) {
            runCatching { json.decodeFromString<List<RemoteTemplateEntry>>(trimmed) }.getOrDefault(emptyList())
        } else {
            runCatching { json.decodeFromString<RemoteTemplateCatalogEnvelope>(trimmed).templates }.getOrDefault(emptyList())
        }
    }

    private fun RemoteTemplateEntry.toDrawingTemplate(): DrawingTemplate = DrawingTemplate(
        id = "remote_$id",
        titleTr = titleTr.ifBlank { id },
        category = TemplateCategory.fromSlug(category),
        tags = tags,
        source = TemplateSource.REMOTE_CATALOG,
        canvasWidth = width.coerceIn(256, 4096),
        canvasHeight = height.coerceIn(256, 4096),
        license = license.ifBlank { "CC0" },
        sourceName = sourceName.ifBlank { "Public Domain" },
        imageUrl = imageUrl.ifBlank { thumbnailUrl },
        thumbnailUrl = thumbnailUrl.ifBlank { imageUrl }
    )
}
