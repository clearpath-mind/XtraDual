package com.github.andreyasadchy.xtra.kick

import com.github.andreyasadchy.xtra.kick.model.KickBrowseLivestream
import com.github.andreyasadchy.xtra.kick.model.KickChannelResponse
import com.github.andreyasadchy.xtra.kick.model.KickV1VideoItem
import com.github.andreyasadchy.xtra.kick.model.KickLivestream
import com.github.andreyasadchy.xtra.kick.model.KickSearchChannel
import com.github.andreyasadchy.xtra.kick.model.KickSubcategory
import com.github.andreyasadchy.xtra.model.ui.Game
import com.github.andreyasadchy.xtra.model.ui.Stream
import com.github.andreyasadchy.xtra.model.ui.User
import com.github.andreyasadchy.xtra.model.ui.Video

/**
 * Maps ported Kick API models onto the existing Twitch UI models so Kick
 * content renders through the exact same fragments/adapters/layouts.
 * `channelLogin` carries the Kick slug (the identity used everywhere:
 * player lookup, chatroom resolution, follows).
 */
object KickUiMapper {

    /**
     * Kick v2 timestamps are UTC wall-clock without a separator
     * ("2026-12-22 21:06:37"), which the shared cards' ISO-8601 parser
     * rejects (no date shown). Normalize to ISO-8601 UTC; values already
     * in ISO form (browse endpoint) pass through untouched.
     */
    internal fun normalizeKickDate(value: String?): String? {
        val trimmed = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.contains('T')) return trimmed
        return trimmed.replace(' ', 'T') + "Z"
    }

    fun toStream(item: KickLivestream): Stream? {
        val channel = item.channel
        val slug = channel?.slug ?: item.channelId?.toString()
        if (slug.isNullOrBlank()) return null
        val category = item.categories?.firstOrNull()
        return Stream(
            id = item.id?.toString() ?: slug,
            channelId = item.channelId?.toString() ?: channel?.id?.toString(),
            channelLogin = slug,
            channelName = channel?.user?.username ?: slug,
            channelImageURL = channel?.user?.profileImage,
            gameId = category?.id?.toString(),
            gameSlug = category?.slug,
            gameName = category?.name,
            title = item.title,
            thumbnailURL = item.thumbnail?.imageUrl,
            createdAt = normalizeKickDate(item.createdAt),
            viewerCount = item.viewerCount,
            tags = item.tags,
            language = item.language,
            platform = PlatformMode.KICK,
        )
    }

    fun toGame(item: KickSubcategory): Game? {
        val name = item.name ?: return null
        return Game(
            id = item.id?.toString() ?: item.categoryId?.toString(),
            slug = item.slug,
            name = name,
            boxArtURL = item.banner?.imageUrl,
            viewerCount = item.viewers,
            tags = item.tags?.mapNotNull { label -> com.github.andreyasadchy.xtra.model.ui.Tag(id = label, name = label) },
            platform = PlatformMode.KICK,
        )
    }

    /** Past-stream (VOD) row for the shared channel Videos screen, from the v1 videos list. */
    fun toVideo(
        item: KickV1VideoItem,
        slug: String,
        channelName: String?,
        channelImageURL: String?,
    ): Video {
        val uuid = item.id?.trim()?.takeIf { it.isNotBlank() }
        val category = item.category
        return Video(
            id = uuid,
            channelId = item.channel?.id?.toString(),
            channelLogin = slug,
            channelName = channelName ?: item.channel?.username ?: slug,
            channelImageURL = channelImageURL,
            gameId = category?.id?.toString(),
            gameSlug = category?.slug,
            gameName = category?.name,
            title = item.title,
            // Per-video thumbnail endpoint (same pattern as the VOD page's
            // og:image). The retired v2 list reused one channel thumbnail
            // for every VOD, so never fall back to a channel-level URL here.
            thumbnailURL = uuid?.let { "https://web.kick.com/api/v1/videos/$it/thumbnail.jpeg" }
                ?: item.thumbnail?.src?.takeIf { it.isNotBlank() },
            createdAt = normalizeKickDate(item.startTime),
            viewCount = item.viewerCount,
            durationSeconds = item.duration?.toInt(),
            type = "archive",
            platform = PlatformMode.KICK,
        )
    }

    /** Live stream of a full channel response (followed-streams / search results). */
    /** Stream row from the web browse endpoint (real viewer counts + thumbnails). */
    fun toStream(item: KickBrowseLivestream): Stream = Stream(
        id = item.id,
        channelId = item.channel.id.toString(),
        channelLogin = item.channel.slug,
        channelName = item.channel.username ?: item.channel.slug,
        channelImageURL = item.channel.effectiveProfilePic,
        gameId = item.category?.id?.toString(),
        gameSlug = item.category?.slug,
        gameName = item.category?.name,
        title = item.title,
        thumbnailURL = item.thumbnail?.imageUrl,
        createdAt = normalizeKickDate(item.startTime),
        viewerCount = item.viewerCount.takeIf { item.showViewCount },
        tags = item.tags,
        language = item.language,
        platform = PlatformMode.KICK,
    )

    fun toStream(channel: KickChannelResponse): Stream? {
        val live = channel.livestream ?: return null
        val slug = channel.slug ?: return null
        val category = live.category ?: live.categories?.firstOrNull()
        return Stream(
            id = live.id?.toString() ?: slug,
            channelId = (channel.id ?: channel.userId)?.toString(),
            channelLogin = slug,
            channelName = channel.user?.username ?: slug,
            channelImageURL = channel.user?.profileImage,
            gameId = category?.id?.toString(),
            gameSlug = category?.slug,
            gameName = category?.name,
            title = live.title,
            // Channel responses often carry no thumbnail; the per-channel
            // thumbnail endpoint yields the current preview frame.
            thumbnailURL = live.thumbnail?.imageUrl
                ?: channel.id?.let { "https://web.kick.com/api/v1/channels/$it/thumbnail.jpeg?height=720" },
            createdAt = normalizeKickDate(live.createdAt),
            viewerCount = live.viewerCount,
            tags = live.tags,
            language = live.language,
            platform = PlatformMode.KICK,
            playbackUrl = live.playbackUrl ?: channel.playbackUrl,
        )
    }

    /** Followed/search channel row from a full channel response (live + offline). */
    fun toUser(channel: KickChannelResponse): User? {
        val slug = channel.slug ?: return null
        val live = channel.livestream
        return User(
            id = (channel.id ?: channel.userId)?.toString(),
            login = slug,
            name = channel.user?.username ?: slug,
            profileImageURL = channel.user?.profileImage,
            followerCount = channel.followersCount,
            bannerImageURL = channel.bannerUrl,
            isLive = live != null,
            liveGame = (live?.category ?: live?.categories?.firstOrNull())?.name,
            liveViewers = live?.viewerCount,
            broadcastTitle = live?.title,
            platform = PlatformMode.KICK,
        )
    }

    /** Channel row from website search results. */
    fun toUser(channel: KickSearchChannel): User? {
        val slug = channel.slug ?: return null
        return User(
            id = (channel.id ?: channel.userId)?.toString(),
            login = slug,
            name = channel.user?.username ?: slug,
            profileImageURL = channel.user?.profileImage,
            followerCount = channel.followersCount,
            isLive = channel.isLive == true,
            platform = PlatformMode.KICK,
        )
    }
}
