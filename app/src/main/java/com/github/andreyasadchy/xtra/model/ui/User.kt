package com.github.andreyasadchy.xtra.model.ui

import android.os.Parcelable
import com.github.andreyasadchy.xtra.kick.PlatformMode
import com.github.andreyasadchy.xtra.util.TwitchApiHelper
import kotlinx.parcelize.Parcelize

@Parcelize
class User(
    val id: String? = null,
    val login: String? = null,
    val name: String? = null,
    var profileImageURL: String? = null,
    val type: String? = null,
    val broadcasterType: String? = null,
    val createdAt: String? = null,
    val followerCount: Int? = null,
    val bannerImageURL: String? = null,
    var lastBroadcast: String? = null,
    val isLive: Boolean? = false,
    var followedAt: String? = null,
    var accountFollow: Boolean = false,
    val localFollow: Boolean = false,
    /** TV, followed channels: the category and the viewers of the stream when the channel is live. */
    var liveGame: String? = null,
    var liveViewers: Int? = null,
    /** Configured channel broadcast title (also available when offline). */
    var broadcastTitle: String? = null,
    /** XtraDual: platform of this channel (Kick rows reuse Twitch channel UI). */
    val platform: PlatformMode = PlatformMode.TWITCH,
) : Parcelable {

    val profileImage: String?
        get() = if (platform == PlatformMode.KICK) profileImageURL?.takeIf { it.isNotBlank() }
        else TwitchApiHelper.getProfileImage(profileImageURL)
}