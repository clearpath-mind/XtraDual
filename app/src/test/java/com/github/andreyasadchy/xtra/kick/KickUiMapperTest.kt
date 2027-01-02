package com.github.andreyasadchy.xtra.kick

import com.github.andreyasadchy.xtra.kick.model.KickBrowseLivestream
import com.github.andreyasadchy.xtra.kick.model.KickChannelResponse
import com.github.andreyasadchy.xtra.kick.model.KickV1VideoItem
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
    fun `v1 channel video maps seconds duration, ISO start time and per-video thumbnail`() {
        // Real shape of GET web.kick.com/api/v1/channels/{id}/videos (trimmed).
        val item: KickV1VideoItem = json.decodeFromString(
            """
            {
              "id": "01a2cd8e-d660-74e2-87f7-d42802bb2978",
              "title": "LiveTitle",
              "duration": 36448,
              "start_time": "2026-12-31T19:23:40Z",
              "viewer_count": 215913,
              "status": "public",
              "category": {"id": 34, "name": "Vibe Coding", "slug": "vibe-coding"},
              "channel": {"id": 668, "slug": "xqc", "username": "xQc"},
              "thumbnail": {"frame_ms": 18224000, "src": "https://web.kick.com/api/v1/videos/01a2cd8e-d660-74e2-87f7-d42802bb2978/thumbnails/18224000.jpeg?cwt=token", "srcSet": ""}
            }
            """.trimIndent()
        )
        val video = KickUiMapper.toVideo(item, slug = "xqc", channelName = "xQc", channelImageURL = null)
        assertEquals(PlatformMode.KICK, video.platform)
        assertEquals("01a2cd8e-d660-74e2-87f7-d42802bb2978", video.id)
        assertEquals("668", video.channelId)
        assertEquals("2026-12-31T19:23:40Z", video.createdAt)
        assertEquals(36448, video.durationSeconds)
        assertEquals(215913, video.viewCount)
        assertEquals("34", video.gameId)
        assertEquals("vibe-coding", video.gameSlug)
        assertEquals("Vibe Coding", video.gameName)
        assertEquals(
            "https://web.kick.com/api/v1/videos/01a2cd8e-d660-74e2-87f7-d42802bb2978/thumbnail.jpeg",
            video.thumbnail,
        )
    }

    @Test
    fun `v1 videos from one channel get distinct per-video thumbnails`() {
        // Regression: the retired v2 videos endpoint returned the same
        // channel-level thumbnail URL for every VOD of a channel.
        fun item(uuid: String): KickV1VideoItem = json.decodeFromString<KickV1VideoItem>(
            """{"id": "$uuid", "title": "t", "thumbnail": {"src": "https://web.kick.com/api/v1/channels/668/thumbnail.jpeg?height=720"}}"""
        )
        val first = KickUiMapper.toVideo(
            item("01a2cd8e-d660-74e2-87f7-d42802bb2978"), slug = "xqc", channelName = null, channelImageURL = null,
        )
        val second = KickUiMapper.toVideo(
            item("01a2c408-c5d8-7399-a5ae-94aa744f8f2f"), slug = "xqc", channelName = null, channelImageURL = null,
        )
        assertTrue(first.thumbnail != second.thumbnail)
        assertEquals(
            "https://web.kick.com/api/v1/videos/01a2c408-c5d8-7399-a5ae-94aa744f8f2f/thumbnail.jpeg",
            second.thumbnail,
        )
        // Without a video id there is no per-video endpoint; keep the item thumbnail.
        val noId = KickUiMapper.toVideo(
            json.decodeFromString<KickV1VideoItem>(
                """{"title": "t", "thumbnail": {"src": "https://example.invalid/thumb.jpg"}}"""
            ),
            slug = "xqc", channelName = null, channelImageURL = null,
        )
        assertEquals("https://example.invalid/thumb.jpg", noId.thumbnail)
    }

    @Test
    fun `livestream without slug or channel id maps to null`() {
        val item: KickLivestream = json.decodeFromString("""{"id": 1, "session_title": "x"}""")
        assertNull(KickUiMapper.toStream(item))
    }
}
