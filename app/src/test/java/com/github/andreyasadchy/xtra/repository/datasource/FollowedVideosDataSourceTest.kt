package com.github.andreyasadchy.xtra.repository.datasource

import com.github.andreyasadchy.xtra.graphql.type.VideoSort
import com.github.andreyasadchy.xtra.model.ui.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FollowedVideosDataSourceTest {

    @Test
    fun parseHelixDurationParsesHoursMinutesSeconds() {
        assertEquals(3723, FollowedVideosDataSource.parseHelixDuration("1h2m3s"))
        assertEquals(2700, FollowedVideosDataSource.parseHelixDuration("45m"))
        assertEquals(2700, FollowedVideosDataSource.parseHelixDuration("45m0s"))
        assertEquals(30, FollowedVideosDataSource.parseHelixDuration("30s"))
        assertEquals(3600, FollowedVideosDataSource.parseHelixDuration("1h"))
        assertEquals(754, FollowedVideosDataSource.parseHelixDuration("12m34s"))
    }

    @Test
    fun parseHelixDurationReturnsNullForEmptyOrZero() {
        assertNull(FollowedVideosDataSource.parseHelixDuration(null))
        assertNull(FollowedVideosDataSource.parseHelixDuration(""))
        assertNull(FollowedVideosDataSource.parseHelixDuration("  "))
        assertNull(FollowedVideosDataSource.parseHelixDuration("0s"))
        assertNull(FollowedVideosDataSource.parseHelixDuration("garbage"))
    }

    @Test
    fun helixChannelsPrefersAccountFollowsWhenPresent() {
        val account = listOf(Triple("1", "alice", "Alice"))
        val local = listOf(Triple("2", "bob", "Bob"))
        assertEquals(account, FollowedVideosDataSource.helixChannels(account, local))
    }

    @Test
    fun helixChannelsFallsBackToLocalFollowsSignedOut() {
        val local = listOf(Triple("2", "bob", "Bob"), Triple("3", "carol", "Carol"))
        assertEquals(local, FollowedVideosDataSource.helixChannels(emptyList(), local))
        assertEquals(
            emptyList<Triple<String?, String?, String?>>(),
            FollowedVideosDataSource.helixChannels(emptyList(), emptyList()),
        )
    }

    private fun video(id: String, createdAt: String?, viewCount: Int?) = Video(
        id = id,
        createdAt = createdAt,
        viewCount = viewCount,
    )

    @Test
    fun guestVideoMapsGqlInfoOntoVideoWithChannelFields() {
        val info = FollowedVideosDataSource.GqlVideoInfo(
            id = "v1",
            title = "Title",
            thumbnailURL = "https://cdn/thumb.jpg",
            createdAt = "2026-01-02T00:00:00Z",
            viewCount = 1234,
            durationSeconds = 3661,
            type = "ARCHIVE",
            animatedPreviewURL = "https://cdn/preview.gif",
            gameId = "g1",
            gameSlug = "valorant",
            gameName = "Valorant",
        )
        val video = FollowedVideosDataSource.guestVideo(
            info,
            channelId = "42",
            channelLogin = "alice",
            channelName = "Alice",
            channelImageURL = "https://cdn/alice.png",
        )

        assertEquals("v1", video.id)
        assertEquals("42", video.channelId)
        assertEquals("alice", video.channelLogin)
        assertEquals("Alice", video.channelName)
        assertEquals("https://cdn/alice.png", video.channelImageURL)
        assertEquals("g1", video.gameId)
        assertEquals("valorant", video.gameSlug)
        assertEquals("Valorant", video.gameName)
        assertEquals("Title", video.title)
        assertEquals("https://cdn/thumb.jpg", video.thumbnailURL)
        assertEquals("2026-01-02T00:00:00Z", video.createdAt)
        assertEquals(1234, video.viewCount)
        assertEquals(3661, video.durationSeconds)
        assertEquals("ARCHIVE", video.type)
        assertEquals("https://cdn/preview.gif", video.animatedPreviewURL)
    }

    @Test
    fun sortHelixVideosByViewsDescendingWithNullsLast() {
        val videos = listOf(
            video("a", "2026-01-01T00:00:00Z", 10),
            video("b", "2026-01-03T00:00:00Z", null),
            video("c", "2026-01-02T00:00:00Z", 500),
        )
        assertEquals(
            listOf("c", "a", "b"),
            FollowedVideosDataSource.sortHelixVideos(videos, VideoSort.VIEWS).map { it.id },
        )
    }

    @Test
    fun sortHelixVideosNewestFirstByDefault() {
        val videos = listOf(
            video("a", "2026-01-01T00:00:00Z", 9999),
            video("b", "2026-01-03T00:00:00Z", 1),
            video("c", null, 500),
        )
        assertEquals(
            listOf("b", "a", "c"),
            FollowedVideosDataSource.sortHelixVideos(videos, VideoSort.TIME).map { it.id },
        )
        assertEquals(
            listOf("b", "a", "c"),
            FollowedVideosDataSource.sortHelixVideos(videos, null).map { it.id },
        )
    }
}
