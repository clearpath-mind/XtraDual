package com.github.andreyasadchy.xtra.kick

import com.github.andreyasadchy.xtra.kick.chat.KickCentrifugoChatWebSocket
import com.github.andreyasadchy.xtra.kick.chat.KickChatParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KickChatParserTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `parse chat message with emote badges and reply metadata`() {
        val payload = """
            {
              "id": "msg-1",
              "chatroom_id": 123,
              "content": "hello [emote:999:wave] world",
              "type": "reply",
              "created_at": "2026-12-22T00:00:00+00:00",
              "sender": {
                "id": 42,
                "username": "SomeUser",
                "slug": "someuser",
                "identity": {
                  "color": "#FF0000",
                  "badges": [{"type": "moderator", "text": "Moderator"}],
                  "badges_v2": [{"name": "Subscriber", "badge_type": "subscriber", "selected": true}]
                }
              },
              "metadata": {
                "original_message": {"id": "msg-0", "content": "hi"},
                "original_sender": {"id": 7, "username": "OtherUser"}
              }
            }
        """.trimIndent()

        val message = KickChatParser.parseChatMessage(json.parseToJsonElement(payload).jsonObject)
        assertEquals("msg-1", message?.id)
        assertEquals("123", message?.chatroomId)
        assertEquals("SomeUser", message?.senderUsername)
        assertEquals("someuser", message?.senderSlug)
        assertEquals("#FF0000", message?.color)
        assertEquals(listOf("Moderator", "Subscriber"), message?.badgeLabels)
        assertTrue(message?.isReply == true)
        assertEquals("msg-0", message?.replyToMessageId)
        assertEquals("OtherUser", message?.originalSenderUsername)

        val segments = message?.segments.orEmpty()
        assertEquals(3, segments.size)
        assertEquals(KickChatParser.Segment.Text("hello "), segments[0])
        assertEquals(
            KickChatParser.Segment.Emote("999", "wave", "https://files.kick.com/emotes/999/fullsize"),
            segments[1]
        )
        assertEquals(KickChatParser.Segment.Text(" world"), segments[2])
    }

    @Test
    fun `parse returns null without content or sender`() {
        assertNull(KickChatParser.parseChatMessage(json.parseToJsonElement("""{"id":"x"}""").jsonObject))
        assertNull(
            KickChatParser.parseChatMessage(
                json.parseToJsonElement("""{"id":"x","content":"hi"}""").jsonObject
            )
        )
    }

    @Test
    fun `centrifugo channel names include chat and channel feeds`() {
        val names = KickCentrifugoChatWebSocket.buildChannelNames("123", "456")
        assertEquals(
            listOf("chatrooms.123.v2", "chatroom_123", "channel.456", "channel_456", "predictions-channel-456"),
            names
        )
        val privateNames = KickCentrifugoChatWebSocket.buildPrivateChannelNames("user-1", "live-2")
        assertTrue("private-channelpoints-user-1" in privateNames)
        assertTrue("private-livestream.live-2" in privateNames)
    }
}
