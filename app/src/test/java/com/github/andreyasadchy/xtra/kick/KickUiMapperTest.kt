package com.github.andreyasadchy.xtra.kick

import com.github.andreyasadchy.xtra.kick.model.KickBrowseLivestream
import com.github.andreyasadchy.xtra.kick.model.KickChannelResponse
import com.github.andreyasadchy.xtra.kick.model.KickChannelVideoItem
import com.github.andreyasadchy.xtra.kick.model.KickLivestream
import com.github.andreyasadchy.xtra.kick.model.KickSubcategory
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KickUiMapperTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `livestream maps to shared Stream model with kick platform and raw thumbnail`() {
        val item: KickLivestream = json.decodeFromString(
            """
            {
              "id": 10,
              "channel_id": 111,
              "session_title": "LiveTitle",
              "viewer_count": 42,
              "thumbnail": {"url": "https://example.invalid/thumb.jpg"},
              "categories": [{"id": 9, "name": "Slots", "slug": "slots"}],
              "channel": {"id": 111, "slug": "somechannel", "user": {"username": "SomeChannel", "profilepic": "https://example.invalid/p.png"}}
            }
            """.trimIndent()
        )
        val stream = KickUiMapper.toStream(item)
        assertEquals(PlatformMode.KICK, stream?.platform)
        assertEquals("somechannel", stream?.channelLogin)
        assertEquals("SomeChannel", stream?.channelName)
        assertEquals("9", stream?.gameId)
        assertEquals("slots", stream?.gameSlug)
        assertEquals(42, stream?.viewerCount)
        // Kick mode: raw URLs, no Twitch size-template rewriting or 404 fallback.
        assertEquals("https://example.invalid/thumb.jpg", stream?.thumbnail)
        assertEquals("https://example.invalid/p.png", stream?.channelImage)
    }

    @Test
    fun `subcategory maps to shared Game model with kick platform`() {
        val item: KickSubcategory = json.decodeFromString(
            """{"id": 9, "category_id": 9, "name": "Slots", "slug": "slots", "viewers": 123, "banner": {"url": "https://example.invalid/b.jpg"}}"""
        )
        val game = KickUiMapper.toGame(item)
        assertEquals(PlatformMode.KICK, game?.platform)
        assertEquals("slots", game?.slug)
        assertEquals(123, game?.viewerCount)
        assertEquals("https://example.invalid/b.jpg", game?.boxArt)
        assertTrue(game?.name == "Slots")
    }

    @Test
    fun `browse livestream maps real viewer count and thumbnail`() {
        val item: KickBrowseLivestream = json.decodeFromString(
            """
            {
              "id": "01a29f82-a508-7b8f-a703-b13a54d857a5",
              "title": "LiveTitle",
              "viewer_count": 59003,
              "show_view_count": true,
              "thumbnail": {"src": "https://web.kick.com/api/v1/channels/669746/thumbnail.jpeg?height=720"},
              "start_time": "2026-12-22T20:47:49Z",
              "channel": {"id": 669746, "slug": "westcol", "username": "Westcol", "profile_pic": "https://example.invalid/p.webp"},
              "category": {"id": 8549, "name": "IRL", "slug": "irl"},
              "language": "es"
            }
            """.trimIndent()
        )
        val stream = KickUiMapper.toStream(item)
        assertEquals(PlatformMode.KICK, stream.platform)
        assertEquals(59003, stream.viewerCount)
        assertEquals("westcol", stream.channelLogin)
        assertEquals("8549", stream.gameId)
        assertEquals("https://web.kick.com/api/v1/channels/669746/thumbnail.jpeg?height=720", stream.thumbnail)
    }

    @Test
    fun `channel stream without thumbnail falls back to channel thumbnail endpoint`() {
        val channel: KickChannelResponse = json.decodeFromString(
            """
            {
              "id": 669746,
              "slug": "westcol",
              "user": {"username": "Westcol"},
              "livestream": {"id": 5, "session_title": "LiveTitle", "viewer_count": 59003}
            }
            """.trimIndent()
        )
        val stream = KickUiMapper.toStream(channel)
        assertEquals(59003, stream?.viewerCount)
        assertEquals(
            "https://web.kick.com/api/v1/channels/669746/thumbnail.jpeg?height=720",
            stream?.thumbnailURL,
        )
    }

    @Test
    fun `normalizeKickDate converts space separated UTC to ISO and passes ISO through`() {
        assertEquals("2026-12-22T21:06:37Z", KickUiMapper.normalizeKickDate("2026-12-22 21:06:37"))
        assertEquals("2026-12-22T13:01:06Z", KickUiMapper.normalizeKickDate("2026-12-22T13:01:06Z"))
        assertEquals(
            "2026-12-22T21:06:40.000000Z",
            KickUiMapper.normalizeKickDate("2026-12-22T21:06:40.000000Z"),
        )
        assertNull(KickUiMapper.normalizeKickDate(null))
        assertNull(KickUiMapper.normalizeKickDate("  "))
    }

    @Test
    fun `channel video maps space separated start time to ISO createdAt`() {
        // Real shape of GET /api/v2/channels/{slug}/videos (space-separated UTC).
        val item: KickChannelVideoItem = json.decodeFromString(
            """
            {
              "id": 145195891,
              "channel_id": 668,
              "created_at": "2026-12-22 21:06:40",
              "session_title": "LiveTitle",
              "start_time": "2026-12-22 21:06:37",
              "duration": 38490000,
              "viewer_count": 16490,
              "views": 139876,
              "video": {"id": 140893395, "uuid": "01a29f93-db48-7a41-8128-3baedfebf436", "created_at": "2026-12-22T21:06:40.000000Z", "views": 139876}
            }
            """.trimIndent()
        )
        val video = KickUiMapper.toVideo(item, slug = "xqc", channelName = "xQc", channelImageURL = null)
        assertEquals(PlatformMode.KICK, video.platform)
        assertEquals("2026-12-22T21:06:37Z", video.createdAt)
        assertEquals(38490, video.durationSeconds)
        assertEquals(139876, video.viewCount)
    }

    @Test
    fun `channel video falls back to nested video created_at`() {
        val item: KickChannelVideoItem = json.decodeFromString(
            """{"id": 1, "session_title": "x", "video": {"created_at": "2026-12-22T21:06:40.000000Z"}}"""
        )
        val video = KickUiMapper.toVideo(item, slug = "xqc", channelName = null, channelImageURL = null)
        assertEquals("2026-12-22T21:06:40.000000Z", video.createdAt)
    }

    @Test
    fun `livestream without slug or channel id maps to null`() {
        val item: KickLivestream = json.decodeFromString("""{"id": 1, "session_title": "x"}""")
        assertNull(KickUiMapper.toStream(item))
    }
}
