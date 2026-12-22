package com.github.andreyasadchy.xtra.kick.datasource

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.github.andreyasadchy.xtra.kick.KickUiMapper
import com.github.andreyasadchy.xtra.kick.api.KickWebsiteApi
import com.github.andreyasadchy.xtra.model.ui.Game
import com.github.andreyasadchy.xtra.model.ui.Stream

/** Kick live streams for the existing Popular/category Twitch screens. */
class KickStreamsPagingSource(
    private val api: KickWebsiteApi,
    private val subcategory: String? = null,
) : PagingSource<Int, Stream>() {

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Stream> {
        return try {
            val page = params.key ?: 1
            val response = api.getLivestreams(page = page, limit = params.loadSize, subcategory = subcategory)
            val items = response.data.mapNotNull { KickUiMapper.toStream(it) }
            val nextPage = if (items.isEmpty()) null
            else if (!response.nextPageUrl.isNullOrBlank()) page + 1
            else if (response.data.size >= params.loadSize) page + 1
            else null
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
