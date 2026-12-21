package com.swayink.studio.community

import com.swayink.studio.core.engine.ProjectDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Base64

@Serializable
private data class LikeRow(
    @SerialName("post_id") val postId: String = ""
)

class CommunityClient {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    private data class HttpResult(val code: Int, val body: String)

    private fun executeRequest(
        method: String,
        urlString: String,
        headers: Map<String, String> = emptyMap(),
        jsonBody: String? = null,
        connectTimeoutMs: Int = 12_000,
        readTimeoutMs: Int = 25_000
    ): HttpResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                setRequestProperty("Accept", "application/json")
                for ((k, v) in headers) {
                    setRequestProperty(k, v)
                }
                if (jsonBody != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    OutputStreamWriter(outputStream, Charsets.UTF_8).use { writer ->
                        writer.write(jsonBody)
                        writer.flush()
                    }
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            HttpResult(code, body)
        } catch (t: Throwable) {
            HttpResult(0, t.message ?: "Ağ hatası")
        } finally {
            conn?.disconnect()
        }
    }

    private fun baseHeaders(config: CommunityConfig, bearerToken: String? = null): Map<String, String> {
        val anonKey = config.anonKey.trim()
        val headers = mutableMapOf("apikey" to anonKey)
        val bearer = bearerToken?.takeIf { it.isNotBlank() }
            ?: anonKey.takeIf { it.startsWith("eyJ") }
        if (bearer != null) {
            headers["Authorization"] = "Bearer $bearer"
        }
        return headers
    }

    private fun extractErrorMessage(raw: String, fallback: String): String {
        if (raw.isBlank()) return fallback
        return runCatching {
            val obj = json.parseToJsonElement(raw).jsonObject
            obj["message"]?.jsonPrimitive?.contentOrNull
                ?: obj["msg"]?.jsonPrimitive?.contentOrNull
                ?: obj["error_description"]?.jsonPrimitive?.contentOrNull
                ?: obj["error"]?.jsonPrimitive?.contentOrNull
                ?: fallback
        }.getOrDefault(fallback)
    }

    private fun parseAuthSession(raw: String, fallbackName: String, fallbackAnon: Boolean): CommunitySession? {
        return runCatching {
            val obj = json.parseToJsonElement(raw).jsonObject
            val accessToken = obj["access_token"]?.jsonPrimitive?.contentOrNull ?: return null
            val refreshToken = obj["refresh_token"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val userObj: JsonObject? = obj["user"]?.jsonObject
            val userId = userObj?.get("id")?.jsonPrimitive?.contentOrNull ?: return null
            val email = userObj["email"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val meta = userObj["user_metadata"]?.jsonObject
            val metaName = meta?.get("display_name")?.jsonPrimitive?.contentOrNull.orEmpty()
            val isAnon = userObj["is_anonymous"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
                ?: (email.isBlank() && fallbackAnon)
            CommunitySession(
                accessToken = accessToken,
                refreshToken = refreshToken,
                userId = userId,
                displayName = metaName.ifBlank { fallbackName }.ifBlank { "Sanatçı" }.take(32),
                email = email,
                isAnonymous = isAnon
            )
        }.getOrNull()
    }

    suspend fun signInAnonymously(
        config: CommunityConfig,
        displayName: String
    ): CommunityAuthResult = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext CommunityAuthResult(false, message = "Supabase bağlantısı henüz ayarlanmadı.")
        }
        val cleanName = displayName.trim().ifBlank { "Sanatçı" }.take(32)
        val payload = buildJsonObject {
            put("data", buildJsonObject { put("display_name", cleanName) })
        }.toString()
        val res = executeRequest(
            method = "POST",
            urlString = "${config.normalizedUrl()}/auth/v1/signup",
            headers = baseHeaders(config),
            jsonBody = payload
        )
        if (res.code !in 200..299) {
            return@withContext CommunityAuthResult(
                false,
                message = extractErrorMessage(res.body, "Anonim giriş başarısız (HTTP ${res.code}). Anonymous Sign-Ins açık olmalı.")
            )
        }
        val session = parseAuthSession(res.body, cleanName, fallbackAnon = true)
            ?: return@withContext CommunityAuthResult(false, message = "Oturum yanıtı okunamadı.")
        upsertProfileInternal(config, session)
        CommunityAuthResult(true, session = session, message = "Anonim hesap oluşturuldu.")
    }

    suspend fun signUpWithEmail(
        config: CommunityConfig,
        email: String,
        password: String,
        displayName: String
    ): CommunityAuthResult = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext CommunityAuthResult(false, message = "Supabase bağlantısı henüz ayarlanmadı.")
        }
        val cleanEmail = email.trim()
        val cleanName = displayName.trim().ifBlank { "Sanatçı" }.take(32)
        val payload = buildJsonObject {
            put("email", cleanEmail)
            put("password", password)
            put("data", buildJsonObject { put("display_name", cleanName) })
        }.toString()
        val res = executeRequest(
            method = "POST",
            urlString = "${config.normalizedUrl()}/auth/v1/signup",
            headers = baseHeaders(config),
            jsonBody = payload
        )
        if (res.code !in 200..299) {
            return@withContext CommunityAuthResult(
                false,
                message = extractErrorMessage(res.body, "Kayıt başarısız (HTTP ${res.code}).")
            )
        }
        val session = parseAuthSession(res.body, cleanName, fallbackAnon = false)
            ?: return@withContext CommunityAuthResult(
                true,
                session = null,
                message = "Kayıt oluşturuldu. E-posta doğrulaması açıksa kutunu kontrol et."
            )
        upsertProfileInternal(config, session)
        CommunityAuthResult(true, session = session, message = "Hesap oluşturuldu.")
    }

    suspend fun signInWithEmail(
        config: CommunityConfig,
        email: String,
        password: String
    ): CommunityAuthResult = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext CommunityAuthResult(false, message = "Supabase bağlantısı henüz ayarlanmadı.")
        }
        val payload = buildJsonObject {
            put("email", email.trim())
            put("password", password)
        }.toString()
        val res = executeRequest(
            method = "POST",
            urlString = "${config.normalizedUrl()}/auth/v1/token?grant_type=password",
            headers = baseHeaders(config),
            jsonBody = payload
        )
        if (res.code !in 200..299) {
            return@withContext CommunityAuthResult(
                false,
                message = extractErrorMessage(res.body, "Giriş başarısız (HTTP ${res.code}).")
            )
        }
        val session = parseAuthSession(res.body, "Sanatçı", fallbackAnon = false)
            ?: return@withContext CommunityAuthResult(false, message = "Oturum yanıtı okunamadı.")
        CommunityAuthResult(true, session = session, message = "Giriş yapıldı.")
    }

    suspend fun linkEmailToAnonymousAccount(
        config: CommunityConfig,
        session: CommunitySession,
        email: String,
        password: String
    ): CommunityAuthResult = withContext(Dispatchers.IO) {
        if (!config.isConfigured || !session.isSignedIn) {
            return@withContext CommunityAuthResult(false, message = "Aktif oturum bulunamadı.")
        }
        val payload = buildJsonObject {
            put("email", email.trim())
            put("password", password)
        }.toString()
        val res = executeRequest(
            method = "PUT",
            urlString = "${config.normalizedUrl()}/auth/v1/user",
            headers = baseHeaders(config, session.accessToken),
            jsonBody = payload
        )
        if (res.code !in 200..299) {
            return@withContext CommunityAuthResult(
                false,
                message = extractErrorMessage(res.body, "E-posta bağlanamadı (HTTP ${res.code}).")
            )
        }
        val updated = session.copy(email = email.trim(), isAnonymous = false)
        upsertProfileInternal(config, updated)
        CommunityAuthResult(true, session = updated, message = "E-posta hesabına bağlandı.")
    }

    suspend fun refreshSession(
        config: CommunityConfig,
        refreshToken: String,
        fallbackDisplayName: String = "Sanatçı"
    ): CommunityAuthResult = withContext(Dispatchers.IO) {
        if (!config.isConfigured || refreshToken.isBlank()) {
            return@withContext CommunityAuthResult(false, message = "Yenileme anahtarı eksik.")
        }
        val payload = buildJsonObject {
            put("refresh_token", refreshToken)
        }.toString()
        val res = executeRequest(
            method = "POST",
            urlString = "${config.normalizedUrl()}/auth/v1/token?grant_type=refresh_token",
            headers = baseHeaders(config),
            jsonBody = payload
        )
        if (res.code !in 200..299) {
            return@withContext CommunityAuthResult(false, message = "Oturum yenilenemedi.")
        }
        val session = parseAuthSession(res.body, fallbackDisplayName, fallbackAnon = true)
            ?: return@withContext CommunityAuthResult(false, message = "Oturum yanıtı okunamadı.")
        CommunityAuthResult(true, session = session)
    }

    private fun upsertProfileInternal(config: CommunityConfig, session: CommunitySession) {
        val payload = buildJsonObject {
            put("id", session.userId)
            put("display_name", session.displayName.trim().ifBlank { "Sanatçı" }.take(32))
            put("is_anonymous", session.isAnonymous)
        }.toString()
        executeRequest(
            method = "POST",
            urlString = "${config.normalizedUrl()}/rest/v1/profiles",
            headers = baseHeaders(config, session.accessToken) + mapOf("Prefer" to "resolution=merge-duplicates"),
            jsonBody = payload
        )
    }

    suspend fun updateDisplayName(
        config: CommunityConfig,
        session: CommunitySession,
        newName: String
    ): CommunityAuthResult = withContext(Dispatchers.IO) {
        val clean = newName.trim().take(32)
        if (clean.isBlank()) return@withContext CommunityAuthResult(false, message = "Takma ad boş olamaz.")
        if (CommunityTextPreFilter.containsBlockedLanguage(clean)) {
            return@withContext CommunityAuthResult(false, message = "Takma adda uygunsuz ifade var.")
        }
        val updated = session.copy(displayName = clean)
        if (config.isConfigured && session.isSignedIn) {
            val payload = buildJsonObject {
                put("data", buildJsonObject { put("display_name", clean) })
            }.toString()
            executeRequest(
                method = "PUT",
                urlString = "${config.normalizedUrl()}/auth/v1/user",
                headers = baseHeaders(config, session.accessToken),
                jsonBody = payload
            )
            upsertProfileInternal(config, updated)
        }
        CommunityAuthResult(true, session = updated, message = "Takma ad güncellendi.")
    }

    suspend fun fetchPosts(
        config: CommunityConfig,
        sortMode: CommunitySortMode = CommunitySortMode.NEWEST,
        searchQuery: String = "",
        templatesOnly: Boolean = false,
        limit: Int = 30,
        offset: Int = 0,
        session: CommunitySession? = null
    ): CommunityFeedResult = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext CommunityFeedResult(false, message = "Supabase URL ve Publishable Key henüz ayarlanmadı.")
        }
        val orderParam = when (sortMode) {
            CommunitySortMode.NEWEST -> "created_at.desc"
            CommunitySortMode.POPULAR -> "likes_count.desc,created_at.desc"
        }
        val cleanSearch = searchQuery.trim()
        val searchClause = if (cleanSearch.isNotEmpty()) {
            val encoded = URLEncoder.encode("*$cleanSearch*", "UTF-8")
            "&or=(title.ilike.$encoded,author_name.ilike.$encoded)"
        } else {
            ""
        }
        val templateClause = if (templatesOnly) "&is_template=eq.true" else ""
        val url = "${config.normalizedUrl()}/rest/v1/community_posts?status=eq.published$templateClause&order=$orderParam&limit=$limit&offset=$offset$searchClause"
        val res = executeRequest("GET", url, headers = baseHeaders(config, session?.accessToken))
        if (res.code !in 200..299) {
            return@withContext CommunityFeedResult(
                false,
                message = extractErrorMessage(res.body, "Akış yüklenemedi (HTTP ${res.code}).")
            )
        }
        val posts = runCatching { json.decodeFromString<List<CommunityPost>>(res.body) }
            .getOrElse { return@withContext CommunityFeedResult(false, message = "Gönderi verisi çözülemedi.") }

        val likedIds = if (session?.isSignedIn == true) {
            val likesUrl = "${config.normalizedUrl()}/rest/v1/community_likes?select=post_id&user_id=eq.${URLEncoder.encode(session.userId, "UTF-8")}"
            val likesRes = executeRequest("GET", likesUrl, headers = baseHeaders(config, session.accessToken))
            if (likesRes.code in 200..299) {
                runCatching { json.decodeFromString<List<LikeRow>>(likesRes.body).map { it.postId }.toSet() }
                    .getOrDefault(emptySet())
            } else {
                emptySet()
            }
        } else {
            emptySet()
        }
        CommunityFeedResult(true, posts = posts, likedPostIds = likedIds)
    }

    suspend fun publishPost(
        config: CommunityConfig,
        session: CommunitySession,
        title: String,
        description: String,
        authorName: String,
        mediaType: String,
        mediaBytes: ByteArray,
        projectJsonString: String? = null,
        width: Int,
        height: Int,
        submitAsTemplate: Boolean = false
    ): CommunityPublishResult = withContext(Dispatchers.IO) {
        if (!config.isConfigured || !session.isSignedIn) {
            return@withContext CommunityPublishResult(false, message = "Önce giriş yapmalısın.")
        }
        val payload = buildJsonObject {
            put("title", title.trim().take(80))
            put("description", description.trim().take(400))
            put("authorName", authorName.trim().ifBlank { "Sanatçı" }.take(32))
            put("mediaType", if (mediaType == "gif") "gif" else "png")
            put("mediaBase64", Base64.getEncoder().encodeToString(mediaBytes))
            if (!projectJsonString.isNullOrBlank()) {
                put("projectJson", projectJsonString)
            }
            put("width", width)
            put("height", height)
            put("submitAsTemplate", submitAsTemplate)
        }.toString()

        val res = executeRequest(
            method = "POST",
            urlString = "${config.normalizedUrl()}/functions/v1/publish-post",
            headers = baseHeaders(config, session.accessToken),
            jsonBody = payload,
            readTimeoutMs = 45_000
        )
        runCatching { json.decodeFromString<CommunityPublishResult>(res.body) }.getOrElse {
            CommunityPublishResult(
                ok = false,
                message = extractErrorMessage(res.body, "Paylaşım başarısız (HTTP ${res.code}).")
            )
        }
    }

    suspend fun toggleLike(
        config: CommunityConfig,
        session: CommunitySession,
        postId: String,
        currentlyLiked: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        if (!config.isConfigured || !session.isSignedIn) return@withContext false
        val encodedPost = URLEncoder.encode(postId, "UTF-8")
        val encodedUser = URLEncoder.encode(session.userId, "UTF-8")
        val res = if (currentlyLiked) {
            executeRequest(
                method = "DELETE",
                urlString = "${config.normalizedUrl()}/rest/v1/community_likes?post_id=eq.$encodedPost&user_id=eq.$encodedUser",
                headers = baseHeaders(config, session.accessToken)
            )
        } else {
            val payload = buildJsonObject {
                put("post_id", postId)
                put("user_id", session.userId)
            }.toString()
            executeRequest(
                method = "POST",
                urlString = "${config.normalizedUrl()}/rest/v1/community_likes",
                headers = baseHeaders(config, session.accessToken),
                jsonBody = payload
            )
        }
        res.code in 200..299
    }

    suspend fun fetchComments(
        config: CommunityConfig,
        postId: String
    ): List<CommunityComment> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) return@withContext emptyList()
        val encodedPost = URLEncoder.encode(postId, "UTF-8")
        val res = executeRequest(
            method = "GET",
            urlString = "${config.normalizedUrl()}/rest/v1/community_comments?post_id=eq.$encodedPost&status=eq.published&order=created_at.asc",
            headers = baseHeaders(config)
        )
        if (res.code !in 200..299) return@withContext emptyList()
        runCatching { json.decodeFromString<List<CommunityComment>>(res.body) }.getOrDefault(emptyList())
    }

    suspend fun postComment(
        config: CommunityConfig,
        session: CommunitySession,
        postId: String,
        authorName: String,
        body: String
    ): CommunityCommentResult = withContext(Dispatchers.IO) {
        if (!config.isConfigured || !session.isSignedIn) {
            return@withContext CommunityCommentResult(false, message = "Yorum yapmak için giriş yapmalısın.")
        }
        val payload = buildJsonObject {
            put("postId", postId)
            put("authorName", authorName.trim().ifBlank { "Sanatçı" }.take(32))
            put("body", body.trim().take(400))
        }.toString()
        val res = executeRequest(
            method = "POST",
            urlString = "${config.normalizedUrl()}/functions/v1/post-comment",
            headers = baseHeaders(config, session.accessToken),
            jsonBody = payload,
            readTimeoutMs = 30_000
        )
        runCatching { json.decodeFromString<CommunityCommentResult>(res.body) }.getOrElse {
            CommunityCommentResult(
                ok = false,
                message = extractErrorMessage(res.body, "Yorum gönderilemedi (HTTP ${res.code}).")
            )
        }
    }

    suspend fun reportPost(
        config: CommunityConfig,
        session: CommunitySession,
        postId: String,
        reason: String
    ): Boolean = withContext(Dispatchers.IO) {
        if (!config.isConfigured || !session.isSignedIn) return@withContext false
        val payload = buildJsonObject {
            put("post_id", postId)
            put("reporter_id", session.userId)
            put("reason", reason.trim().ifBlank { "Uygunsuz içerik" }.take(200))
        }.toString()
        val res = executeRequest(
            method = "POST",
            urlString = "${config.normalizedUrl()}/rest/v1/community_reports",
            headers = baseHeaders(config, session.accessToken),
            jsonBody = payload
        )
        res.code in 200..299
    }

    suspend fun downloadBytes(urlString: String): ByteArray? = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 10_000
                readTimeout = 20_000
            }
            if (conn.responseCode !in 200..299) return@withContext null
            conn.inputStream.use { it.readBytes() }
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun downloadRemixProject(projectJsonUrl: String): ProjectDocument? = withContext(Dispatchers.IO) {
        val bytes = downloadBytes(projectJsonUrl) ?: return@withContext null
        runCatching {
            json.decodeFromString<ProjectDocument>(bytes.toString(Charsets.UTF_8))
        }.getOrNull()
    }

    suspend fun fetchPublicCollabRooms(config: CommunityConfig): List<PublicCollabRoom> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) return@withContext emptyList()
        val url = "${config.normalizedUrl()}/rest/v1/public_collab_rooms_feed?select=*&limit=40"
        val res = executeRequest("GET", url, headers = baseHeaders(config))
        if (res.code !in 200..299 || res.body.isBlank()) return@withContext emptyList()
        runCatching { json.decodeFromString<List<PublicCollabRoom>>(res.body) }.getOrDefault(emptyList())
    }

    suspend fun publishPublicCollabRoom(
        config: CommunityConfig,
        roomCode: String,
        roomName: String,
        hostName: String,
        currentCount: Int,
        maxParticipants: Int,
        hasPin: Boolean,
        canvasWidth: Int,
        canvasHeight: Int
    ): PublicRoomCreateResult = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext PublicRoomCreateResult(false, message = "Supabase bağlantısı ayarlanmadı.")
        }
        val payload = buildJsonObject {
            put("action", "create")
            put("roomCode", roomCode)
            put("roomName", roomName.trim().ifBlank { "SwayInk Room" }.take(60))
            put("hostName", hostName.trim().ifBlank { "Host" }.take(32))
            put("currentCount", currentCount.coerceIn(1, 8))
            put("maxParticipants", maxParticipants.coerceIn(2, 8))
            put("hasPin", hasPin)
            put("canvasWidth", canvasWidth.coerceIn(64, 4096))
            put("canvasHeight", canvasHeight.coerceIn(64, 4096))
        }.toString()
        val res = executeRequest(
            method = "POST",
            urlString = "${config.normalizedUrl()}/functions/v1/manage-collab-room",
            headers = baseHeaders(config),
            jsonBody = payload
        )
        runCatching { json.decodeFromString<PublicRoomCreateResult>(res.body) }.getOrElse {
            PublicRoomCreateResult(false, message = extractErrorMessage(res.body, "Oda yayınlanamadı (HTTP ${res.code})."))
        }
    }

    suspend fun heartbeatPublicCollabRoom(
        config: CommunityConfig,
        roomCode: String,
        hostSecret: String,
        currentCount: Int,
        maxParticipants: Int
    ): Boolean = withContext(Dispatchers.IO) {
        if (!config.isConfigured || roomCode.isBlank() || hostSecret.isBlank()) return@withContext false
        val payload = buildJsonObject {
            put("action", "heartbeat")
            put("roomCode", roomCode)
            put("hostSecret", hostSecret)
            put("currentCount", currentCount.coerceIn(1, 8))
            put("maxParticipants", maxParticipants.coerceIn(2, 8))
        }.toString()
        val res = executeRequest(
            method = "POST",
            urlString = "${config.normalizedUrl()}/functions/v1/manage-collab-room",
            headers = baseHeaders(config),
            jsonBody = payload
        )
        res.code in 200..299
    }

    suspend fun closePublicCollabRoom(
        config: CommunityConfig,
        roomCode: String,
        hostSecret: String
    ): Boolean = withContext(Dispatchers.IO) {
        if (!config.isConfigured || roomCode.isBlank() || hostSecret.isBlank()) return@withContext false
        val payload = buildJsonObject {
            put("action", "close")
            put("roomCode", roomCode)
            put("hostSecret", hostSecret)
        }.toString()
        val res = executeRequest(
            method = "POST",
            urlString = "${config.normalizedUrl()}/functions/v1/manage-collab-room",
            headers = baseHeaders(config),
            jsonBody = payload
        )
        res.code in 200..299
    }
}
