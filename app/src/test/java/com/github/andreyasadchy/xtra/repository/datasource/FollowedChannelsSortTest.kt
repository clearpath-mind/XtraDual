package com.github.andreyasadchy.xtra.repository.datasource

import com.github.andreyasadchy.xtra.model.ui.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FollowedChannelsSortTest {

    private fun user(
        id: String,
        login: String,
        lastBroadcast: String? = null,
        followedAt: String? = null,
        profileImageURL: String? = null,
        liveGame: String? = null,
        liveViewers: Int? = null,
    ) = User(
        id = id,
        login = login,
        name = login.replaceFirstChar { it.uppercase() },
        profileImageURL = profileImageURL,
        lastBroadcast = lastBroadcast,
        followedAt = followedAt,
        liveGame = liveGame,
        liveViewers = liveViewers,
    )

    private val sampleChannels = listOf(
        user("1", "charlie", lastBroadcast = "2026-11-29T10:00:00Z", followedAt = "2024-01-10T00:00:00Z"),
        user("2", "alice", lastBroadcast = "2026-11-30T15:00:00Z", followedAt = "2025-06-01T00:00:00Z"),
        user("3", "bob", lastBroadcast = "2026-11-28T08:00:00Z", followedAt = "2023-03-20T00:00:00Z"),
        user("4", "diana", lastBroadcast = null, followedAt = null),
    )

    @Test
    fun sortBaseAlphabeticalAscAndDesc() {
        val asc = FollowedChannelsDataSource.sortBase(sampleChannels, sort = "login", order = "asc")
        assertEquals(listOf("alice", "bob", "charlie", "diana"), asc.map { it.login })

        val desc = FollowedChannelsDataSource.sortBase(sampleChannels, sort = "login", order = "desc")
        assertEquals(listOf("diana", "charlie", "bob", "alice"), desc.map { it.login })
    }

    @Test
    fun sortBaseFollowedAtAscAndDesc() {
        val asc = FollowedChannelsDataSource.sortBase(sampleChannels, sort = "created_at", order = "asc")
        assertEquals(listOf("bob", "charlie", "alice", "diana"), asc.map { it.login })

        val desc = FollowedChannelsDataSource.sortBase(sampleChannels, sort = "created_at", order = "desc")
        assertEquals(listOf("alice", "charlie", "bob", "diana"), desc.map { it.login })
    }

    @Test
    fun sortBaseLastBroadcastAscAndDesc() {
        val asc = FollowedChannelsDataSource.sortBase(sampleChannels, sort = "last_broadcast", order = "asc")
        assertEquals(listOf("bob", "charlie", "alice", "diana"), asc.map { it.login })

        val desc = FollowedChannelsDataSource.sortBase(sampleChannels, sort = "last_broadcast", order = "desc")
        assertEquals(listOf("alice", "charlie", "bob", "diana"), desc.map { it.login })
    }

    @Test
    fun liveFirstDescPlacesFavoriteLiveThenViewersThenFavoriteOfflineThenRest() {
        val baseSorted = FollowedChannelsDataSource.sortBase(sampleChannels, sort = "last_broadcast", order = "desc")
        val live = listOf(
            user("3", "bob", liveGame = "Valorant", liveViewers = 5_000),
            user("1", "charlie", liveGame = "Just Chatting", liveViewers = 1_200),
        )
        val merged = FollowedChannelsDataSource.mergeLiveAndSort(
            sorted = baseSorted,
            live = live,
            liveFirst = true,
            order = "desc",
            favorites = listOf("charlie", "diana"),
        )

        // Live: favorite charlie first even with fewer viewers, then bob
        // Offline: favorite diana first, then alice
        assertEquals(listOf("charlie", "bob", "diana", "alice"), merged.map { it.login })
        assertEquals(1_200, merged[0].liveViewers)
        assertEquals("Just Chatting", merged[0].liveGame)
        assertEquals(5_000, merged[1].liveViewers)
        assertNull(merged[2].liveViewers)
        assertNull(merged[3].liveViewers)
    }

    @Test
    fun liveFirstAscPlacesOfflineFirstThenLiveAscendingByViewers() {
        val baseSorted = FollowedChannelsDataSource.sortBase(sampleChannels, sort = "last_broadcast", order = "asc")
        val live = listOf(
            user("3", "bob", liveGame = "Valorant", liveViewers = 5_000),
            user("1", "charlie", liveGame = "Just Chatting", liveViewers = 1_200),
        )
        val merged = FollowedChannelsDataSource.mergeLiveAndSort(
            sorted = baseSorted,
            live = live,
            liveFirst = true,
            order = "asc",
            favorites = listOf("charlie"),
        )

        // Offline channels first in base order (alice, diana), then live channels ascending by viewers (charlie 1200, bob 5000)
        assertEquals(listOf("alice", "diana", "charlie", "bob"), merged.map { it.login })
    }

    @Test
    fun nonLiveFirstPreservesRequestedOrderWhileEnrichingLiveMetadata() {
        val baseSorted = FollowedChannelsDataSource.sortBase(sampleChannels, sort = "login", order = "asc")
        val live = listOf(
            user("3", "bob", profileImageURL = "https://cdn/bob.png", liveGame = "Minecraft", liveViewers = 3_400),
        )
        val merged = FollowedChannelsDataSource.mergeLiveAndSort(
            sorted = baseSorted,
            live = live,
            liveFirst = false,
            order = "asc",
            favorites = listOf("diana"),
        )

        // Strict alphabetical order preserved even though bob is live and diana is favorite
        assertEquals(listOf("alice", "bob", "charlie", "diana"), merged.map { it.login })
        assertNull(merged[0].liveViewers)
        assertEquals(3_400, merged[1].liveViewers)
        assertEquals("Minecraft", merged[1].liveGame)
        assertEquals("https://cdn/bob.png", merged[1].profileImageURL)
        assertNull(merged[2].liveViewers)
    }

    @Test
    fun nonLiveFirstLoginMatchedLiveEntryEnrichesRow() {
        val baseSorted = FollowedChannelsDataSource.sortBase(sampleChannels, sort = "login", order = "asc")
        // Live entry carries a different id than the followed row: match by login.
        val live = listOf(
            user("999", "BOB", liveGame = "Minecraft", liveViewers = 3_400),
        )
        val merged = FollowedChannelsDataSource.mergeLiveAndSort(
            sorted = baseSorted,
            live = live,
            liveFirst = false,
            order = "asc",
            favorites = emptyList(),
        )

        assertEquals(listOf("alice", "bob", "charlie", "diana"), merged.map { it.login })
        assertEquals(3_400, merged[1].liveViewers)
        assertEquals("Minecraft", merged[1].liveGame)
    }

    @Test
    fun liveFirstDescLoginMatchedLiveEntryDoesNotDuplicate() {
        val baseSorted = FollowedChannelsDataSource.sortBase(sampleChannels, sort = "last_broadcast", order = "desc")
        val live = listOf(
            user("999", "bob", liveGame = "Valorant", liveViewers = 5_000),
        )
        val merged = FollowedChannelsDataSource.mergeLiveAndSort(
            sorted = baseSorted,
            live = live,
            liveFirst = true,
            order = "desc",
            favorites = emptyList(),
        )

        // Bob appears once, in the live section; the offline copy is excluded.
        assertEquals(listOf("bob", "alice", "charlie", "diana"), merged.map { it.login })
        assertEquals(5_000, merged[0].liveViewers)
    }

    @Test
    fun liveFirstAscLoginMatchedLiveEntryDoesNotDuplicate() {
        val baseSorted = FollowedChannelsDataSource.sortBase(sampleChannels, sort = "last_broadcast", order = "asc")
        val live = listOf(
            user("999", "bob", liveGame = "Valorant", liveViewers = 5_000),
        )
        val merged = FollowedChannelsDataSource.mergeLiveAndSort(
            sorted = baseSorted,
            live = live,
            liveFirst = true,
            order = "asc",
            favorites = emptyList(),
        )

        // Ascending live-first is the inverse: bob's offline copy must not
        // show up at the top, only his live entry at the bottom.
        assertEquals(listOf("charlie", "alice", "diana", "bob"), merged.map { it.login })
        assertEquals(5_000, merged[3].liveViewers)
    }

    @Test
    fun liveUsersFromStreamsMatchesByLoginAndDropsUnknownChannels() {
        val streams: List<FollowedChannelsDataSource.StreamInfo> = listOf(
            // Matches bob by login (id differs), case-insensitively.
            FollowedChannelsDataSource.StreamInfo(id = "999", login = "BOB", game = "Valorant", viewers = 5_000),
            // Matches alice by id.
            FollowedChannelsDataSource.StreamInfo(id = "2", login = null, game = "Minecraft", viewers = 10),
            // Not a followed channel: excluded.
            FollowedChannelsDataSource.StreamInfo(id = "777", login = "stranger", game = "Chess", viewers = 1),
        )
        val live = FollowedChannelsDataSource.liveUsersFromStreams(sampleChannels, streams)

        assertEquals(listOf("3", "2"), live.map { it.id })
        assertEquals("bob", live[0].login)
        assertEquals("Valorant", live[0].liveGame)
        assertEquals(5_000, live[0].liveViewers)
        assertEquals(true, live[0].isLive)
        assertEquals("alice", live[1].login)
        assertEquals(10, live[1].liveViewers)
    }

    @Test
    fun liveUsersFromStreamsKeepsKnownRowFields() {
        val streams: List<FollowedChannelsDataSource.StreamInfo> = listOf(
            FollowedChannelsDataSource.StreamInfo(id = "1", login = "charlie", game = null, viewers = null),
        )
        val live = FollowedChannelsDataSource.liveUsersFromStreams(sampleChannels, streams)

        assertEquals(1, live.size)
        // Row fields are carried over from the followed row, not the stream entry.
        assertEquals("charlie", live[0].login)
        assertEquals("2024-01-10T00:00:00Z", live[0].followedAt)
        assertNull(live[0].liveGame)
        assertEquals(0, live[0].liveViewers)
    }

    @Test
    fun matchedLiveIdsReturnsSortedRowIdsMatchedByIdOrLogin() {
        val live = listOf(
            user("2", "alice", liveViewers = 10),
            user("999", "BOB", liveViewers = 20),
        )
        assertEquals(
            setOf("2", "3"),
            FollowedChannelsDataSource.matchedLiveIds(sampleChannels, live),
        )
        assertEquals(
            emptySet<String>(),
            FollowedChannelsDataSource.matchedLiveIds(sampleChannels, emptyList()),
        )
    }
}
