package com.github.andreyasadchy.xtra.kick.chat

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Parses Kick realtime chat events (App\Events\ChatMessageEvent) into a UI-ready
 * message with emote segments. Emotes are inline tokens in the content:
 * `[emote:<id>:<name>]`, rendered from `https://files.kick.com/emotes/<id>/fullsize`.
 */
object KickChatParser {
    private val EMOTE_REGEX = Regex("\\[emote:(\\d+):([^\\]]+)\\]")

    sealed interface Segment {
        data class Text(val text: String) : Segment
        data class Emote(val id: String, val name: String, val url: String) : Segment
    }

    data class KickChatMessage(
        val id: String,
        val chatroomId: String?,
        val content: String,
        val segments: List<Segment>,
        val senderId: String?,
        val senderUsername: String,
        val senderSlug: String?,
        val color: String?,
        val badgeLabels: List<String>,
        val createdAt: String?,
        val isReply: Boolean,
        val replyToMessageId: String?,
        val originalSenderUsername: String?,
    )

    fun emoteUrl(emoteId: String): String = "https://files.kick.com/emotes/$emoteId/fullsize"

    fun segmentize(content: String): List<Segment> {
        val segments = mutableListOf<Segment>()
        var last = 0
        for (match in EMOTE_REGEX.findAll(content)) {
            if (match.range.first > last) {
                segments += Segment.Text(content.substring(last, match.range.first))
            }
            val id = match.groupValues[1]
            segments += Segment.Emote(id = id, name = match.groupValues[2], url = emoteUrl(id))
            last = match.range.last + 1
        }
        if (last < content.length) segments += Segment.Text(content.substring(last))
        return segments
    }

    /**
     * Parses a ChatMessageEvent `data` payload (JSON string from the Centrifugo
     * publication). Returns null when the payload is not a chat message.
     */
    fun parseChatMessage(payload: JsonElement): KickChatMessage? {
        val obj = payload as? JsonObject ?: return null
        val content = obj.str("content") ?: return null
        val sender = obj["sender"]?.jsonObject ?: return null
        val identity = sender["identity"]?.jsonObject
        val metadata = obj["metadata"]?.jsonObject
        val badges = mutableListOf<String>()
        identity?.get("badges")?.let { runCatching { it.jsonArray }.getOrNull() }
            ?.forEach { badge ->
                (badge as? JsonObject)?.let { b ->
                    val label = b.str("text") ?: b.str("type") ?: b.str("name")
                    if (!label.isNullOrBlank()) badges += label
                }
            }
        identity?.get("badges_v2")?.let { runCatching { it.jsonArray }.getOrNull() }
            ?.forEach { badge ->
                (badge as? JsonObject)?.let { b ->
                    val label = b.str("name") ?: b.str("badge_type")
                    if (!label.isNullOrBlank() && label !in badges) badges += label
                }
            }
        val originalMessage = metadata?.get("original_message")?.jsonObject
        val originalSender = metadata?.get("original_sender")?.jsonObject
        val type = obj.str("type")
        return KickChatMessage(
            id = obj.str("id") ?: return null,
            chatroomId = obj.str("chatroom_id"),
            content = content,
            segments = segmentize(content),
            senderId = sender.str("id"),
            senderUsername = sender.str("username") ?: sender.str("slug") ?: "",
            senderSlug = sender.str("slug"),
            color = identity?.str("color"),
            badgeLabels = badges,
            createdAt = obj.str("created_at"),
            isReply = type == "reply" || obj["thread_parent_id"] != null,
            replyToMessageId = originalMessage?.str("id") ?: obj.str("thread_parent_id"),
            originalSenderUsername = originalSender?.str("username"),
        )
    }

    private fun JsonObject.str(name: String): String? =
        (this[name] as? JsonPrimitive)?.contentOrNull
}
