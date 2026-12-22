package com.github.andreyasadchy.xtra.model.ui

import android.os.Parcelable
import com.github.andreyasadchy.xtra.kick.PlatformMode
import com.github.andreyasadchy.xtra.util.TwitchApiHelper
import kotlinx.parcelize.Parcelize

@Parcelize
class Game(
    val id: String? = null,
    val slug: String? = null,
    val name: String? = null,
    val boxArtURL: String? = null,
    var viewerCount: Int? = null,
    var broadcasterCount: Int? = null,
    val followerCount: Int? = null,
    var tags: List<Tag>? = null,
    val vodPosition: Int? = null,
    val vodDuration: Int? = null,
    var accountFollow: Boolean = false,
    val localFollow: Boolean = false,
    /** XtraDual: category owner platform (Kick subcategories reuse this model/UI). */
    val platform: PlatformMode = PlatformMode.TWITCH,
) : Parcelable {

    val boxArt: String?
        get() = if (platform == PlatformMode.KICK) boxArtURL?.takeIf { it.isNotBlank() }
        else TwitchApiHelper.getGameBoxArt(boxArtURL)
}