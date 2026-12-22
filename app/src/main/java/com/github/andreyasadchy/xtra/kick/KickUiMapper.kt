package com.github.andreyasadchy.xtra.kick

import com.github.andreyasadchy.xtra.kick.model.KickLivestream
import com.github.andreyasadchy.xtra.kick.model.KickSubcategory
import com.github.andreyasadchy.xtra.model.ui.Game
import com.github.andreyasadchy.xtra.model.ui.Stream

/**
 * Maps ported Kick API models onto the existing Twitch UI models so Kick
 * content renders through the exact same fragments/adapters/layouts.
 * `channelLogin` carries the Kick slug (the identity used everywhere:
 * player lookup, chatroom resolution, follows).
 */
object KickUiMapper {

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
            createdAt = item.createdAt,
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
}
