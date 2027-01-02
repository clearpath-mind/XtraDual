package com.github.andreyasadchy.xtra.kick.api

import com.github.andreyasadchy.xtra.kick.model.KickBrowseResponse
import com.github.andreyasadchy.xtra.kick.model.KickChannelLink
import com.github.andreyasadchy.xtra.kick.model.KickV1VideoItem
import com.github.andreyasadchy.xtra.kick.model.KickV1VideosResponse
import com.github.andreyasadchy.xtra.kick.model.KickChannelResponse
import com.github.andreyasadchy.xtra.kick.model.KickLivestreamsResponse
import com.github.andreyasadchy.xtra.kick.model.KickMessagesData
import com.github.andreyasadchy.xtra.kick.model.KickMessagesEnvelope
import com.github.andreyasadchy.xtra.kick.model.KickSubcategoriesResponse
import com.github.andreyasadchy.xtra.kick.model.KickSubcategory
import com.github.andreyasadchy.xtra.kick.model.KickWebsiteSearchResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder

/**
 * Slim port of the Kick website endpoints used by Xtra-Kick's KickRepository:
 * channel (+ signed playback_url), livestream listing, subcategories and
 * recent chat history, plus the anonymous Centrifugo realtime negotiation
 * endpoints (web.kick.com). All calls are unauthenticated.
 *
 * NOTE: `playback_url` values returned here are signed HLS URLs — treat them
 * as credentials: never log, persist or share them.
 */
class KickWebsiteApi(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) {
    suspend fun getChannel(slug: String): KickChannelResponse {
        val raw = getRaw("https://kick.com/api/v2/channels/${urlEncode(slug.trim())}")
        return json.decodeFromString(raw)
    }

    /** Social/promo links of a channel (bare JSON array), for the About tab. */
    suspend fun getChannelLinks(slug: String): List<KickChannelLink> {
        val raw = getRaw("https://kick.com/api/v2/channels/${urlEncode(slug.trim())}/links")
        return json.decodeFromString(raw)
    }

    /**
     * Past streams (VODs) of a channel by numeric channel id, newest first.
     * The v1 list carries the current video ids and per-video thumbnails;
     * the retired v2 endpoint returned one shared channel thumbnail for
     * every VOD plus stale legacy ids for older streams.
     */
    suspend fun getChannelVideosV1(channelId: Long): List<KickV1VideoItem> {
        val raw = getRaw("https://web.kick.com/api/v1/channels/$channelId/videos")
        return json.decodeFromString<KickV1VideosResponse>(raw).data
    }

    /**
     * Fresh signed HLS manifest for a VOD, resolved from its video uuid via
     * the stream playback endpoint. The returned URL is a credential:
     * never log, persist or share it.
     */
    suspend fun getVodPlaybackUrl(videoUuid: String): String {
        val uuid = videoUuid.trim()
        require(uuid.isNotBlank()) { "Kick VOD playback needs a video uuid" }
        val body = buildJsonObject {
            put("video_player", buildJsonObject { put("player", buildJsonObject {}) })
            put("video_session", buildJsonObject {})
            put("user_session", buildJsonObject { put("non_personalised_ads", true) })
        }.toString()
        val raw = postJson("https://web.kick.com/api/v1/stream/${urlEncode(uuid)}/playback", body)
        return parseKickVodPlaybackUrl(json, raw)
            ?: throw IOException("Kick VOD $uuid has no playback URL")
    }

    suspend fun getLivestreams(
        page: Int,
        limit: Int,
        sort: String? = null,
        subcategory: String? = null,
    ): KickLivestreamsResponse {
        val query = buildMap {
            put("page", page.toString())
            put("limit", limit.toString())
            sort?.takeIf { it.isNotBlank() }?.let { put("sort", it) }
            subcategory?.takeIf { it.isNotBlank() }?.let { put("subcategory", it) }
        }
        val raw = getRaw("https://kick.com/stream/livestreams/en${encodeQuery(query)}")
        return json.decodeFromString(raw)
    }

    /**
     * Browse live streams sorted by viewers (web.kick.com). Unlike
     * kick.com/stream/livestreams/en, this endpoint reports real
     * viewer_count values (the en endpoint returns 0).
     */
    suspend fun getBrowseLivestreams(
        limit: Int,
        categoryId: Long? = null,
        after: String? = null,
    ): KickBrowseResponse {
        val url = "https://web.kick.com/api/v1/livestreams".toHttpUrlOrNull()!!.newBuilder()
            .addQueryParameter("limit", limit.coerceIn(1, 100).toString())
            .addQueryParameter("sort", "viewer_count_desc")
        categoryId?.let { url.addQueryParameter("category_id", it.toString()) }
        after?.takeIf { it.isNotBlank() }?.let { url.addQueryParameter("after", it) }
        val raw = getRaw(url.build().toString())
        return json.decodeFromString(raw)
    }

    suspend fun getSubcategories(page: Int, limit: Int): KickSubcategoriesResponse {
        val raw = getRaw(
            "https://kick.com/api/v1/subcategories${encodeQuery(mapOf("page" to page.toString(), "limit" to limit.toString()))}"
        )
        return json.decodeFromString(raw)
    }

    suspend fun getSubcategory(slug: String): KickSubcategory? {
        val normalized = slug.trim()
        if (normalized.isBlank()) return null
        return runCatching {
            val raw = getRaw("https://kick.com/api/v1/subcategories/${urlEncode(normalized)}")
            json.decodeFromString<KickSubcategory>(raw)
        }.getOrNull()
    }

    suspend fun searchWebsite(query: String): KickWebsiteSearchResponse {
        val normalized = query.trim()
        require(normalized.length >= 3) { "Kick search needs at least 3 characters" }
        val raw = getRaw("https://kick.com/api/search?searched_word=${urlEncode(normalized)}")
        return json.decodeFromString(raw)
    }

    suspend fun getRecentMessages(channelId: String): KickMessagesData {
        val raw = getRaw("https://kick.com/api/v2/channels/${urlEncode(channelId.trim())}/messages")
        return runCatching { json.decodeFromString<KickMessagesEnvelope>(raw).data }
            .getOrNull()
            ?: json.decodeFromString<KickMessagesData>(raw)
    }

    /**
     * Negotiates a Centrifugo connection URL for a channel chat.
     * Returns null on any failure; callers fall back to the default region URL.
     */
    suspend fun fetchRealtimeConnectionUrl(channelId: Long, clientId: String): String? = runCatching {
        val body = realtimeClientBody(clientId)
        val raw = postJson(
            "https://web.kick.com/api/v1/realtime/channels/$channelId/chat/connection",
            body,
        )
        val connections = json.parseToJsonElement(raw).jsonObject["data"]
            ?.jsonObject?.get("connections")?.jsonArray
        connections?.firstOrNull()
            ?.jsonObject?.get("credentials")?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    /** Anonymous guest JWT for the Centrifugo socket (45 min lifetime). */
    suspend fun fetchRealtimeGuestToken(clientId: String): String? = runCatching {
        val body = buildJsonObject { put("client_id", clientId) }.toString()
        val raw = postJson("https://web.kick.com/api/v1/realtime/auth/connection", body)
        json.parseToJsonElement(raw).jsonObject["data"]
            ?.jsonObject?.get("token")?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    private fun realtimeClientBody(clientId: String): String =
        org.json.JSONObject()
            .put("client", org.json.JSONObject().put("id", clientId).put("type", "web"))
            .put(
                "capabilities",
                org.json.JSONObject()
                    .put(
                        "accepted_providers",
                        org.json.JSONArray()
                            .put(org.json.JSONObject().put("provider", "centrifugo"))
                            .put(org.json.JSONObject().put("provider", "pusher"))
                    )
            )
            .toString()

    private suspend fun getRaw(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("Kick request failed (${response.code}) for $url")
            body
        }
    }

    private suspend fun postJson(url: String, body: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .header("Origin", "https://kick.com")
            .header("Referer", "https://kick.com/")
            .post(body.toRequestBody("application/json".toMediaTypeOrNull()))
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("Kick request failed (${response.code}) for $url")
            text
        }
    }

    private fun encodeQuery(query: Map<String, String>): String {
        if (query.isEmpty()) return ""
        return query.entries.joinToString(prefix = "?", separator = "&") { (k, v) ->
            "${urlEncode(k)}=${urlEncode(v)}"
        }
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Android) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/145.0.0.0 Mobile Safari/537.36"
    }
}

/** Extracts `playback_url.vod` (signed VOD manifest) from a stream playback response. */
internal fun parseKickVodPlaybackUrl(json: Json, raw: String): String? = runCatching {
    json.parseToJsonElement(raw).jsonObject["playback_url"]?.jsonObject
        ?.get("vod")?.jsonPrimitive?.contentOrNull
        ?.takeIf { it.isNotBlank() }
}.getOrNull()
