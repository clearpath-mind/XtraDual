package com.github.andreyasadchy.xtra.kick.follows

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class KickFollow(
    val slug: String,
    val username: String? = null,
    val addedAtMs: Long = 0L,
)

/**
 * Local Kick follows, persisted as JSON in private SharedPreferences.
 * Deliberately separate from the Twitch Room database so adding Kick state
 * never forces a migration (or data wipe) of existing Twitch accounts.
 * The official Kick API has no "my followings" endpoint, so account-level
 * follow sync is a later phase; these local follows drive the Following
 * row and live notifications.
 */
class KickFollowStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    @Synchronized
    fun getAll(): List<KickFollow> {
        val raw = prefs.getString(KEY_FOLLOWS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<KickFollow>>(raw) }.getOrDefault(emptyList())
    }

    fun isFollowing(slug: String): Boolean {
        val key = normalize(slug)
        return getAll().any { normalize(it.slug) == key }
    }

    /** Adds the follow if absent, removes it if present. Returns the new following state. */
    @Synchronized
    fun toggle(follow: KickFollow): Boolean {
        val key = normalize(follow.slug)
        val current = getAll()
        return if (current.any { normalize(it.slug) == key }) {
            saveAll(current.filterNot { normalize(it.slug) == key })
            false
        } else {
            saveAll(current + follow.copy(slug = follow.slug.trim()))
            true
        }
    }

    fun getFollowedGameSlugs(): Set<String> =
        prefs.getStringSet(KEY_GAMES, emptySet()) ?: emptySet()

    fun isFollowingGame(slug: String): Boolean =
        normalize(slug) in getFollowedGameSlugs()

    /** Toggles a local Kick category follow. Returns the new following state. */
    @Synchronized
    fun toggleGame(slug: String): Boolean {
        val key = normalize(slug)
        val set = getFollowedGameSlugs().toMutableSet()
        return if (key in set) {
            set.remove(key)
            prefs.edit().putStringSet(KEY_GAMES, set).apply()
            false
        } else {
            set.add(key)
            prefs.edit().putStringSet(KEY_GAMES, set).apply()
            true
        }
    }

    @Synchronized
    private fun saveAll(follows: List<KickFollow>) {
        prefs.edit().putString(KEY_FOLLOWS, json.encodeToString(follows)).apply()
    }

    fun lastNotifiedStreamKey(slug: String): String? =
        notifiedKeys()[normalize(slug)]

    @Synchronized
    fun markNotified(slug: String, streamKey: String) {
        val keys = notifiedKeys().toMutableMap()
        keys[normalize(slug)] = streamKey
        prefs.edit().putString(KEY_NOTIFIED, json.encodeToString(keys)).apply()
    }

    private fun notifiedKeys(): Map<String, String> {
        val raw = prefs.getString(KEY_NOTIFIED, null) ?: return emptyMap()
        return runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
    }

    companion object {
        private const val PREFS = "kick_follows"
        private const val KEY_FOLLOWS = "follows_json"
        private const val KEY_NOTIFIED = "notified_json"
        private const val KEY_GAMES = "game_follows"

        fun normalize(slug: String): String = slug.trim().lowercase()
    }
}
