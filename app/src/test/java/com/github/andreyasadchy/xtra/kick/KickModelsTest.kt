package com.github.andreyasadchy.xtra.kick

import com.github.andreyasadchy.xtra.kick.model.KickChannelResponse
import com.github.andreyasadchy.xtra.kick.model.KickLivestreamsResponse
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KickModelsTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `parse channel response with playback url and chatroom`() {
        val payload = """
            {
              "id": 111,
              "user_id": 222,
              "slug": "somechannel",
              "playback_url": "https://example.invalid/master.m3u8?token=secret",
              "followers_count": 12345,
              "chatroom": {"id": 333},
              "user": {"id": 222, "username": "SomeChannel", "profilepic": "https://example.invalid/p.png"},
              "livestream": {
                "id": 444,
                "session_title": "LiveTitle",
                "viewer_count": 42,
                "playback_url": "https://example.invalid/live.m3u8?token=secret",
                "categories": [{"id": 9, "name": "Slots", "slug": "slots"}]
              }
            }
        """.trimIndent()

        val channel: KickChannelResponse = json.decodeFromString(payload)
        assertEquals("somechannel", channel.slug)
        assertEquals(111L, channel.id)
        assertEquals(222L, channel.userId)
        assertEquals(12345, channel.followersCount)
        assertEquals(333L, channel.chatroom?.id)
        assertEquals("SomeChannel", channel.user?.username)
        assertEquals("https://example.invalid/p.png", channel.user?.profileImage)
        assertTrue(channel.playbackUrl?.contains("token=secret") == true)
        assertEquals("LiveTitle", channel.livestream?.title)
        assertEquals(42, channel.livestream?.viewerCount)
        assertEquals("Slots", channel.livestream?.category?.name)
    }

    @Test
    fun `parse livestreams response`() {
        val payload = """
            {
              "current_page": 1,
              "next_page_url": "https://kick.com/stream/livestreams/en?page=2",
              "data": [
                {
                  "id": 1,
                  "channel_id": 111,
                  "session_title": "Title",
                  "viewer_count": 7,
                  "channel": {"id": 111, "slug": "somechannel", "user": {"username": "SomeChannel"}}
                }
              ]
            }
        """.trimIndent()

        val response: KickLivestreamsResponse = json.decodeFromString(payload)
        assertEquals(1, response.data.size)
        assertEquals("somechannel", response.data[0].channel?.slug)
        assertEquals(7, response.data[0].viewerCount)
    }
}
