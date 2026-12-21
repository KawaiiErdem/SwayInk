package com.swayink.studio.community

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class CommunitySortMode {
    NEWEST,
    POPULAR
}

data class CommunityConfig(
    val supabaseUrl: String = "",
    val anonKey: String = ""
) {
    fun normalizedUrl(): String = supabaseUrl.trim().trimEnd('/')

    val isConfigured: Boolean
        get() {
            val u = normalizedUrl()
            return (u.startsWith("https://") || u.startsWith("http://")) && anonKey.trim().length >= 16
        }
}

data class CommunitySession(
    val accessToken: String = "",
    val refreshToken: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val isAnonymous: Boolean = true
) {
    val isSignedIn: Boolean get() = accessToken.isNotBlank() && userId.isNotBlank()
}

@Serializable
data class CommunityPost(
    val id: String = "",
    @SerialName("author_id") val authorId: String? = null,
    @SerialName("author_name") val authorName: String = "Sanatçı",
    val title: String = "",
    val description: String = "",
    @SerialName("media_type") val mediaType: String = "png",
    @SerialName("media_url") val mediaUrl: String = "",
    @SerialName("project_json_url") val projectJsonUrl: String? = null,
    val width: Int = 1024,
    val height: Int = 1024,
    @SerialName("likes_count") val likesCount: Int = 0,
    @SerialName("comments_count") val commentsCount: Int = 0,
    @SerialName("reports_count") val reportsCount: Int = 0,
    val status: String = "published",
    @SerialName("moderation_reason") val moderationReason: String? = null,
    @SerialName("is_template") val isTemplate: Boolean = false,
    @SerialName("template_category") val templateCategory: String? = null,
    @SerialName("template_status") val templateStatus: String = "none",
    @SerialName("template_reason_tr") val templateReasonTr: String? = null,
    @SerialName("created_at") val createdAt: String = ""
)

@Serializable
data class CommunityComment(
    val id: String = "",
    @SerialName("post_id") val postId: String = "",
    @SerialName("author_id") val authorId: String? = null,
    @SerialName("author_name") val authorName: String = "Sanatçı",
    val body: String = "",
    val status: String = "published",
    @SerialName("created_at") val createdAt: String = ""
)

@Serializable
data class CommunityPublishResult(
    val ok: Boolean = false,
    val status: String = "",
    val isTemplate: Boolean = false,
    val templateStatus: String = "none",
    val templateCategory: String? = null,
    val templateReasonTr: String? = null,
    val message: String = "",
    val post: CommunityPost? = null
)

@Serializable
data class PublicCollabRoom(
    @SerialName("room_code") val roomCode: String = "",
    @SerialName("room_name") val roomName: String = "",
    @SerialName("host_name") val hostName: String = "Host",
    @SerialName("current_count") val currentCount: Int = 1,
    @SerialName("max_participants") val maxParticipants: Int = 4,
    @SerialName("has_pin") val hasPin: Boolean = false,
    @SerialName("canvas_width") val canvasWidth: Int = 1920,
    @SerialName("canvas_height") val canvasHeight: Int = 1080,
    @SerialName("expires_at") val expiresAt: String = ""
)

@Serializable
data class PublicRoomCreateResult(
    val ok: Boolean = false,
    val roomCode: String = "",
    val hostSecret: String = "",
    val expiresAt: String = "",
    val message: String = ""
)

@Serializable
data class CommunityCommentResult(
    val ok: Boolean = false,
    val hidden: Boolean = false,
    val message: String = "",
    val comment: CommunityComment? = null
)

data class CommunityAuthResult(
    val ok: Boolean,
    val session: CommunitySession? = null,
    val message: String = ""
)

data class CommunityFeedResult(
    val ok: Boolean,
    val posts: List<CommunityPost> = emptyList(),
    val likedPostIds: Set<String> = emptySet(),
    val message: String = ""
)

object CommunityTextPreFilter {
    private val blockedRegex = Regex(
        """\b(amk|aq|oç|oc|siktir|sikim|sikeyim|yarrak|yarak|orospu|piç|pic|götveren|pezevenk|kahpe|ibne|yavşak|yavsak|amcık|amcik|göt|gotunu|porn|porno|nsfw|nude|hentai|sex|fuck|shit|bitch|nigger|faggot|rape|suicide|intihar|swastika)\b""",
        setOf(RegexOption.IGNORE_CASE)
    )

    fun containsBlockedLanguage(text: String): Boolean {
        if (text.isBlank()) return false
        return blockedRegex.containsMatchIn(text)
    }
}
