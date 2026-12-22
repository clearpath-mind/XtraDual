package com.github.andreyasadchy.xtra.kick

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
    fun `livestream without slug or channel id maps to null`() {
        val item: KickLivestream = json.decodeFromString("""{"id": 1, "session_title": "x"}""")
        assertNull(KickUiMapper.toStream(item))
    }
}
