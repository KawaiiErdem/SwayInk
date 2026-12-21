package com.swayink.studio

import com.swayink.studio.community.CommunityComment
import com.swayink.studio.community.CommunityConfig
import com.swayink.studio.community.CommunityPost
import com.swayink.studio.community.CommunityPublishResult
import com.swayink.studio.community.CommunityTextPreFilter
import com.swayink.studio.core.engine.SPenSettings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityModelsTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun communityConfigNormalizesUrlAndValidatesConfiguration() {
        val empty = CommunityConfig()
        assertFalse(empty.isConfigured)

        val valid = CommunityConfig("  https://demo.supabase.co///  ", "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9")
        assertEquals("https://demo.supabase.co", valid.normalizedUrl())
        assertTrue(valid.isConfigured)
    }

    @Test
    fun textPreFilterBlocksProfanityAndAllowsNormalArtTitles() {
        assertFalse(CommunityTextPreFilter.containsBlockedLanguage("Sakura Eskizi 2026"))
        assertFalse(CommunityTextPreFilter.containsBlockedLanguage("Classroom Animation Study"))
        assertTrue(CommunityTextPreFilter.containsBlockedLanguage("burada amk yaziyor"))
        assertTrue(CommunityTextPreFilter.containsBlockedLanguage("bad nsfw sketch"))
    }

    @Test
    fun communityModelsRoundTripJsonCleanly() {
        val post = CommunityPost(
            id = "p-1",
            authorId = "u-1",
            authorName = "Kawaii",
            title = "Kedi Eskizi",
            mediaType = "gif",
            mediaUrl = "https://example.com/cat.gif",
            projectJsonUrl = "https://example.com/cat.json",
            width = 1024,
            height = 768,
            likesCount = 12,
            commentsCount = 3
        )
        val decodedPost = json.decodeFromString<CommunityPost>(json.encodeToString(post))
        assertEquals(post, decodedPost)

        val comment = CommunityComment(
            id = "c-1",
            postId = "p-1",
            authorName = "Deniz",
            body = "Cok tatli olmus!"
        )
        val decodedComment = json.decodeFromString<CommunityComment>(json.encodeToString(comment))
        assertEquals(comment, decodedComment)

        val publishRes = json.decodeFromString<CommunityPublishResult>(
            """{"ok":true,"status":"published","message":"OK","post":{"id":"p-1","title":"Kedi Eskizi","media_type":"gif","media_url":"https://example.com/cat.gif"}}"""
        )
        assertTrue(publishRes.ok)
        assertEquals("published", publishRes.status)
        assertEquals("p-1", publishRes.post?.id)
    }

    @Test
    fun spenSettingsFallsBackToDefaultCommunityServerWhenBlank() {
        val blank = SPenSettings(communitySupabaseUrl = "", communitySupabaseAnonKey = "")
        assertTrue(blank.resolvedCommunitySupabaseUrl().startsWith("https://"))
        assertTrue(blank.resolvedCommunitySupabaseAnonKey().isNotBlank())
        assertEquals(SPenSettings.DEFAULT_COMMUNITY_SUPABASE_URL, blank.resolvedCommunitySupabaseUrl())
        assertEquals(SPenSettings.DEFAULT_COMMUNITY_SUPABASE_ANON_KEY, blank.resolvedCommunitySupabaseAnonKey())

        val custom = SPenSettings(
            communitySupabaseUrl = "https://custom.supabase.co",
            communitySupabaseAnonKey = "sb_publishable_custom"
        )
        assertEquals("https://custom.supabase.co", custom.resolvedCommunitySupabaseUrl())
        assertEquals("sb_publishable_custom", custom.resolvedCommunitySupabaseAnonKey())
    }
}
