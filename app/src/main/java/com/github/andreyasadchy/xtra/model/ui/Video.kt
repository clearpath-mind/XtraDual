package com.github.andreyasadchy.xtra.model.ui

import android.os.Parcelable
import com.github.andreyasadchy.xtra.kick.PlatformMode
import com.github.andreyasadchy.xtra.util.TwitchApiHelper
import kotlinx.parcelize.Parcelize

@Parcelize
class Video(
    val id: String? = null,
    val channelId: String? = null,
    val channelLogin: String? = null,
    val channelName: String? = null,
    var channelImageURL: String? = null,
    var gameId: String? = null,
    var gameSlug: String? = null,
    var gameName: String? = null,
    val title: String? = null,
    val thumbnailURL: String? = null,
    val createdAt: String? = null,
    val viewCount: Int? = null,
    val durationSeconds: Int? = null,
    val type: String? = null,
    val animatedPreviewURL: String? = null,
    val subOnly: Boolean = false,
    /** XtraDual: platform of this video (Kick VODs reuse the same video UI/player). */
    val platform: PlatformMode = PlatformMode.TWITCH,
) : Parcelable {

    val channelImage: String?
        get() = if (platform == PlatformMode.KICK) channelImageURL?.takeIf { it.isNotBlank() }
        else TwitchApiHelper.getProfileImage(channelImageURL)
    val thumbnail: String?
        get() = if (platform == PlatformMode.KICK) thumbnailURL?.takeIf { it.isNotBlank() }
        else TwitchApiHelper.getVideoThumbnail(thumbnailURL)
}