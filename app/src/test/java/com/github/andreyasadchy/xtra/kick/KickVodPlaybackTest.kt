package com.github.andreyasadchy.xtra.kick

import com.github.andreyasadchy.xtra.kick.api.parseKickVodPlaybackUrl
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KickVodPlaybackTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `playback response extracts vod manifest url`() {
        val raw = """
            {"playback_url": {"vod": "https://example.invalid/master.m3u8?token=x", "live": "", "dvr": ""}}
        """.trimIndent()
        assertEquals(
            "https://example.invalid/master.m3u8?token=x",
            parseKickVodPlaybackUrl(json, raw),
        )
    }

    @Test
    fun `playback response without vod url yields null`() {
        assertNull(parseKickVodPlaybackUrl(json, """{"playback_url": {"vod": ""}}"""))
        assertNull(parseKickVodPlaybackUrl(json, """{"playback_url": {}}"""))
        assertNull(parseKickVodPlaybackUrl(json, """{}"""))
        assertNull(parseKickVodPlaybackUrl(json, "not json"))
    }
}
