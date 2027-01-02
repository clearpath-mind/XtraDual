package com.github.andreyasadchy.xtra.kick.datasource

import android.content.Context
import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.github.andreyasadchy.xtra.kick.KickUiMapper
import com.github.andreyasadchy.xtra.kick.api.KickWebsiteApi
import com.github.andreyasadchy.xtra.kick.follows.KickFollowStore
import com.github.andreyasadchy.xtra.model.ui.Game
import com.github.andreyasadchy.xtra.model.ui.Stream
import com.github.andreyasadchy.xtra.model.ui.User
import com.github.andreyasadchy.xtra.model.ui.Video
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.IOException

/**
 * Kick live streams for the existing Popular/category Twitch screens.
 * Uses the web.kick.com browse endpoint (real viewer counts, cursor paging);
 * [categoryId] is the numeric Kick category id (subcategory id) for category pages.
 */
class KickStreamsPagingSource(
    private val api: KickWebsiteApi,
    private val categoryId: Long? = null,
) : PagingSource<Int, Stream>() {
    private var nextCursor: String? = null

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Stream> {
        return try {
            val response = api.getBrowseLivestreams(
                limit = params.loadSize,
                categoryId = categoryId,
                after = nextCursor,
            ).data
            val items = response.livestreams.map { KickUiMapper.toStream(it) }
            nextCursor = response.pagination.nextCursor
            val nextPage = if (items.isEmpty() || nextCursor.isNullOrBlank()) null else (params.key ?: 1) + 1
            LoadResult.Page(data = items, prevKey = null, nextKey = nextPage)
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, Stream>): Int? {
        return state.anchorPosition?.let { anchorPosition ->
            val anchorPage = state.closestPageToPosition(anchorPosition)
            anchorPage?.prevKey?.plus(1) ?: anchorPage?.nextKey?.minus(1)
        }
    }
}

/** Kick subcategories for the existing Games Twitch screen. */
class KickGamesPagingSource(
    private val api: KickWebsiteApi,
) : PagingSource<Int, Game>() {

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Game> {
        return try {
            val page = params.key ?: 1
            val response = api.getSubcategories(page = page, limit = params.loadSize)
            val items = response.data.mapNotNull { KickUiMapper.toGame(it) }
            val nextPage = if (items.isEmpty()) null
            else if (!response.nextPageUrl.isNullOrBlank() || response.data.size >= params.loadSize) page + 1
            else null
            LoadResult.Page(data = items, prevKey = null, nextKey = nextPage)
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, Game>): Int? {
        return state.anchorPosition?.let { anchorPosition ->
            val anchorPage = state.closestPageToPosition(anchorPosition)
            anchorPage?.prevKey?.plus(1) ?: anchorPage?.nextKey?.minus(1)
        }
    }
}

/**
 * Live streams of locally followed Kick channels (all follows are fetched in
 * one load and filtered to live ones; local follows are a personal list, so
 * this stays small). Sorted by viewers descending to match the Twitch screen.
 */
class KickFollowedStreamsPagingSource(
    context: Context,
    private val api: KickWebsiteApi,
) : PagingSource<Int, Stream>() {
    private val followStore = KickFollowStore(context.applicationContext)

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Stream> {
        return try {
            val follows = followStore.getAll()
            val streams = coroutineScope {
                follows.map { follow ->
                    async(Dispatchers.IO) {
                        runCatching { KickUiMapper.toStream(api.getChannel(follow.slug)) }.getOrNull()
                    }
                }.awaitAll()
            }.filterNotNull().sortedByDescending { it.viewerCount ?: 0 }
            LoadResult.Page(data = streams, prevKey = null, nextKey = null)
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, Stream>): Int? = null
}

/** All locally followed Kick channels (live first, then name) for the Following channels tab. */
class KickFollowedChannelsPagingSource(
    context: Context,
    private val api: KickWebsiteApi,
) : PagingSource<Int, User>() {
    private val followStore = KickFollowStore(context.applicationContext)

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, User> {
        return try {
            val follows = followStore.getAll()
            val users = coroutineScope {
                follows.map { follow ->
                    async(Dispatchers.IO) {
                        runCatching { KickUiMapper.toUser(api.getChannel(follow.slug)) }.getOrNull()
                    }
                }.awaitAll()
            }.filterNotNull().sortedWith(
                compareByDescending<User> { it.isLive == true }.thenBy { it.name?.lowercase() ?: it.login.orEmpty() }
            )
            LoadResult.Page(data = users, prevKey = null, nextKey = null)
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, User>): Int? = null
}

/** Kick stream search: website search channels that are live, resolved to streams. */
class KickSearchStreamsPagingSource(
    private val api: KickWebsiteApi,
    private val query: String,
) : PagingSource<Int, Stream>() {

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Stream> {
        return try {
            if (query.trim().length < 3) return LoadResult.Page(emptyList(), null, null)
            val channels = api.searchWebsite(query).channels.filter { it.isLive == true && !it.slug.isNullOrBlank() }
            val streams = coroutineScope {
                channels.map { channel ->
                    async(Dispatchers.IO) {
                        runCatching { KickUiMapper.toStream(api.getChannel(channel.slug.orEmpty())) }.getOrNull()
                    }
                }.awaitAll()
            }.filterNotNull()
            LoadResult.Page(data = streams, prevKey = null, nextKey = null)
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, Stream>): Int? = null
}

/** Kick channel search from website search results. */
class KickSearchChannelsPagingSource(
    private val api: KickWebsiteApi,
    private val query: String,
) : PagingSource<Int, User>() {

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, User> {
        return try {
            if (query.trim().length < 3) return LoadResult.Page(emptyList(), null, null)
            val users = api.searchWebsite(query).channels.mapNotNull { KickUiMapper.toUser(it) }
            LoadResult.Page(data = users, prevKey = null, nextKey = null)
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, User>): Int? = null
}

/** Kick past streams (VODs) for the shared channel Videos screen. Single page from the channel videos endpoint. */
class KickChannelVideosPagingSource(
    private val api: KickWebsiteApi,
    private val slug: String,
    private val channelName: String?,
    private val channelImageURL: String?,
) : PagingSource<Int, Video>() {

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Video> {
        return try {
            val channel = api.getChannel(slug)
            val numericId = channel.id ?: channel.userId
                ?: throw IOException("Kick channel $slug has no numeric id")
            val items = api.getChannelVideosV1(numericId)
                .map {
                    KickUiMapper.toVideo(
                        it, slug,
                        channelName ?: channel.user?.username,
                        channelImageURL ?: channel.user?.profileImage,
                    )
                }
            LoadResult.Page(data = items, prevKey = null, nextKey = null)
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, Video>): Int? = null
}

/**
 * Recent past streams (VODs) across all locally followed Kick channels for the
 * shared Following Videos screen. Fetches each followed channel's videos once
 * and merges newest-first (local follow lists are personal in size).
 */
class KickFollowedVideosPagingSource(
    context: Context,
    private val api: KickWebsiteApi,
) : PagingSource<Int, Video>() {
    private val followStore = KickFollowStore(context.applicationContext)

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Video> {
        return try {
            val follows = followStore.getAll()
            val videos = coroutineScope {
                follows.map { follow ->
                    async(Dispatchers.IO) {
                        runCatching {
                            val channel = api.getChannel(follow.slug)
                            val numericId = channel.id ?: channel.userId
                            if (numericId == null) {
                                emptyList()
                            } else {
                                api.getChannelVideosV1(numericId).map { item ->
                                    KickUiMapper.toVideo(
                                        item, follow.slug,
                                        follow.username ?: channel.user?.username,
                                        channel.user?.profileImage,
                                    )
                                }
                            }
                        }.getOrDefault(emptyList())
                    }
                }.awaitAll()
            }.flatten().sortedByDescending { it.createdAt.orEmpty() }
            LoadResult.Page(data = videos, prevKey = null, nextKey = null)
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, Video>): Int? = null
}

/** Kick category search from website search results. */
class KickSearchGamesPagingSource(
    private val api: KickWebsiteApi,
    private val query: String,
) : PagingSource<Int, Game>() {

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Game> {
        return try {
            if (query.trim().length < 3) return LoadResult.Page(emptyList(), null, null)
            val games = api.searchWebsite(query).categories.mapNotNull { KickUiMapper.toGame(it) }
            LoadResult.Page(data = games, prevKey = null, nextKey = null)
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, Game>): Int? = null
}
