package com.github.andreyasadchy.xtra.repository.datasource

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.github.andreyasadchy.xtra.graphql.type.BroadcastType
import com.github.andreyasadchy.xtra.graphql.type.VideoSort
import com.github.andreyasadchy.xtra.model.ui.Video
import com.github.andreyasadchy.xtra.repository.GraphQLRepository
import com.github.andreyasadchy.xtra.repository.HelixRepository
import com.github.andreyasadchy.xtra.repository.LocalChannelFollowsRepository
import com.github.andreyasadchy.xtra.util.C

class FollowedVideosDataSource(
    private val gqlQueryType: BroadcastType?,
    private val gqlQuerySort: VideoSort?,
    private val gqlHeaders: Map<String, String>,
    private val graphQLRepository: GraphQLRepository,
    private val enableIntegrity: Boolean,
    private val networkLibrary: String?,
    // XtraDual Helix fallback (used when both GQL paths fail, e.g. web-only login).
    private val helixHeaders: Map<String, String> = emptyMap(),
    private val helixRepository: HelixRepository? = null,
    private val userId: String? = null,
    // XtraDual: channels followed locally on this device also feed the list (works signed out).
    private val localChannelFollowsRepository: LocalChannelFollowsRepository? = null,
) : PagingSource<Int, Video>() {
    private var api: String? = null
    private var offset: String? = null

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Video> {
        return if (!offset.isNullOrBlank()) {
            try {
                loadFromApi(params)
            } catch (e: Exception) {
                LoadResult.Error(e)
            }
        } else {
            val page = try {
                api = C.GQL
                loadFromApi(params)
            } catch (e: Exception) {
                try {
                    api = C.GQL_PERSISTED_QUERY
                    loadFromApi(params)
                } catch (e: Exception) {
                    null
                }
            }
            // XtraDual: fall back to per-channel videos when GQL failed
            // OR returned an empty first page.
            if (page == null || (page is LoadResult.Page && page.data.isEmpty())) {
                try {
                    helixLoad(params)
                } catch (he: Exception) {
                    // Everything failed: surface the error instead of a
                    // silent empty list.
                    if (page is LoadResult.Page && page.data.isEmpty()) LoadResult.Error(he)
                    else page ?: LoadResult.Error(he)
                }
            } else {
                page
            }
        }
    }

    private suspend fun loadFromApi(params: LoadParams<Int>): LoadResult<Int, Video> {
        return when (api) {
            C.GQL -> if (!gqlHeaders[C.HEADER_TOKEN].isNullOrBlank()) gqlQueryLoad(params) else throw Exception()
            C.GQL_PERSISTED_QUERY -> if (!gqlHeaders[C.HEADER_TOKEN].isNullOrBlank() && gqlQueryType == BroadcastType.ARCHIVE && gqlQuerySort == VideoSort.TIME) gqlLoad(params) else throw Exception()
            else -> throw Exception()
        }
    }

    private suspend fun gqlQueryLoad(params: LoadParams<Int>): LoadResult<Int, Video> {
        val response = graphQLRepository.loadQueryUserFollowedVideos(networkLibrary, gqlHeaders, gqlQuerySort, gqlQueryType?.let { listOf(it) }, params.loadSize, offset)
        if (enableIntegrity) {
            response.errors?.find { it.message == C.FAILED_INTEGRITY_CHECK }?.let { return LoadResult.Error(Exception(it.message)) }
        }
        val data = response.data!!.user!!.followedVideos!!
        val items = data.edges!!
        val list = items.mapNotNull { item ->
            item?.node?.let {
                Video(
                    id = it.id,
                    channelId = it.owner?.id,
                    channelLogin = it.owner?.login,
                    channelName = it.owner?.displayName,
                    channelImageURL = it.owner?.profileImageURL,
                    gameId = it.game?.id,
                    gameSlug = it.game?.slug,
                    gameName = it.game?.displayName,
                    title = it.title,
                    thumbnailURL = it.previewThumbnailURL,
                    createdAt = it.createdAt?.toString(),
                    viewCount = it.viewCount,
                    durationSeconds = it.lengthSeconds,
                    type = it.broadcastType?.toString(),
                    animatedPreviewURL = it.animatedPreviewURL,
                )
            }
        }
        offset = items.lastOrNull()?.cursor?.toString()
        val nextPage = data.pageInfo?.hasNextPage != false
        return LoadResult.Page(
            data = list,
            prevKey = null,
            nextKey = if (!offset.isNullOrBlank() && nextPage) {
                (params.key ?: 1) + 1
            } else null
        )
    }

    private suspend fun gqlLoad(params: LoadParams<Int>): LoadResult<Int, Video> {
        val response = graphQLRepository.loadFollowedVideos(networkLibrary, gqlHeaders, params.loadSize, offset)
        if (enableIntegrity) {
            response.errors?.find { it.message == C.FAILED_INTEGRITY_CHECK }?.let { return LoadResult.Error(Exception(it.message)) }
        }
        val data = response.data!!.currentUser.followedVideos
        val items = data.edges
        val list = items.map { item ->
            item.node.let {
                Video(
                    id = it.id,
                    channelId = it.owner?.id,
                    channelLogin = it.owner?.login,
                    channelName = it.owner?.displayName,
                    channelImageURL = it.owner?.profileImageURL,
                    gameId = it.game?.id,
                    gameSlug = it.game?.slug,
                    gameName = it.game?.displayName,
                    title = it.title,
                    thumbnailURL = it.previewThumbnailURL,
                    createdAt = it.publishedAt,
                    viewCount = it.viewCount,
                    durationSeconds = it.lengthSeconds,
                    animatedPreviewURL = it.animatedPreviewURL,
                )
            }
        }
        offset = items.lastOrNull()?.cursor
        val nextPage = data.pageInfo?.hasNextPage != false
        return LoadResult.Page(
            data = list,
            prevKey = null,
            nextKey = if (!offset.isNullOrBlank() && nextPage) {
                (params.key ?: 1) + 1
            } else null
        )
    }

    /**
     * Per-channel fallback: recent videos of every followed channel, merged
     * newest-first. Single page (no cursor) — only used when both GQL paths fail.
     *
     * Account follows are fetched with Helix (needs a user token). Signed out,
     * local follows are fetched with the public GQL user-videos query (web
     * headers), the same query the channel Videos tab uses — Helix /videos
     * rejects client-id-only headers. Each channel is isolated: one failing
     * channel must not empty the whole list.
     */
    private suspend fun helixLoad(params: LoadParams<Int>): LoadResult<Int, Video> {
        val repository = helixRepository
        val accountFollows = if (repository != null) {
            userId?.takeIf { it.isNotBlank() }?.let { uid ->
                runCatching { repository.getUserFollows(networkLibrary, helixHeaders, uid, limit = 100).data }.getOrNull()
            }.orEmpty()
        } else {
            emptyList()
        }
        val channels = helixChannels(
            accountFollows.map { Triple(it.id, it.login, it.displayName) },
            localChannelFollowsRepository?.getAll().orEmpty()
                .map { Triple(it.userId, it.userLogin, it.userName) },
        )
        val useHelix = accountFollows.isNotEmpty()
        val all = mutableListOf<Video>()
        var attempted = 0
        var succeeded = 0
        for ((channelId, channelLogin, _) in channels) {
            if (channelId.isNullOrBlank() && channelLogin.isNullOrBlank()) continue
            attempted++
            val videos = if (useHelix) {
                runCatching {
                    repository!!.getVideos(
                        networkLibrary = networkLibrary,
                        headers = helixHeaders,
                        channelId = channelId!!,
                        period = "all",
                        broadcastType = when (gqlQueryType) {
                            BroadcastType.ARCHIVE -> "archive"
                            BroadcastType.HIGHLIGHT -> "highlight"
                            BroadcastType.UPLOAD -> "upload"
                            else -> "all"
                        },
                        sort = when (gqlQuerySort) {
                            VideoSort.VIEWS -> "views"
                            else -> "time"
                        },
                        limit = 30,
                    ).data.map { v ->
                        Video(
                            id = v.id,
                            channelId = v.channelId,
                            channelLogin = v.channelLogin,
                            channelName = v.channelName,
                            title = v.title,
                            thumbnailURL = v.thumbnailURL,
                            createdAt = v.createdAt,
                            viewCount = v.viewCount,
                            durationSeconds = parseHelixDuration(v.duration),
                        )
                    }
                }.getOrNull()
            } else {
                runCatching { gqlChannelVideos(channelId, channelLogin) }.getOrNull()
            } ?: continue
            succeeded++
            all += videos
        }
        if (attempted > 0 && succeeded == 0) throw Exception()
        val sortedVideos = sortHelixVideos(all, gqlQuerySort)
        return LoadResult.Page(
            data = sortedVideos.take(params.loadSize),
            prevKey = null,
            nextKey = null,
        )
    }

    /** One locally followed channel's videos via the public GQL user-videos query. */
    private suspend fun gqlChannelVideos(channelId: String?, channelLogin: String?): List<Video> {
        val response = graphQLRepository.loadQueryUserVideos(
            networkLibrary,
            gqlHeaders,
            channelId,
            channelLogin.takeIf { channelId.isNullOrBlank() },
            gqlQuerySort,
            gqlQueryType?.let { listOf(it) },
            30,
            null,
        )
        if (enableIntegrity) {
            response.errors?.find { it.message == C.FAILED_INTEGRITY_CHECK }?.let { throw Exception(it.message) }
        }
        val data = response.data!!.user!!
        return data.videos!!.edges.orEmpty().mapNotNull { item ->
            item?.node?.let { node ->
                guestVideo(
                    GqlVideoInfo(
                        id = node.id,
                        title = node.title,
                        thumbnailURL = node.previewThumbnailURL,
                        createdAt = node.createdAt?.toString(),
                        viewCount = node.viewCount,
                        durationSeconds = node.lengthSeconds,
                        type = node.broadcastType?.toString(),
                        animatedPreviewURL = node.animatedPreviewURL,
                        gameId = node.game?.id,
                        gameSlug = node.game?.slug,
                        gameName = node.game?.displayName,
                    ),
                    channelId = channelId,
                    channelLogin = data.login,
                    channelName = data.displayName,
                    channelImageURL = data.profileImageURL,
                )
            }
        }
    }

    companion object {
        /** One video row from the public GQL user-videos query (primitives only, for testing). */
        internal data class GqlVideoInfo(
            val id: String?,
            val title: String?,
            val thumbnailURL: String?,
            val createdAt: String?,
            val viewCount: Int?,
            val durationSeconds: Int?,
            val type: String?,
            val animatedPreviewURL: String?,
            val gameId: String?,
            val gameSlug: String?,
            val gameName: String?,
        )

        internal fun guestVideo(
            info: GqlVideoInfo,
            channelId: String?,
            channelLogin: String?,
            channelName: String?,
            channelImageURL: String?,
        ): Video = Video(
            id = info.id,
            channelId = channelId,
            channelLogin = channelLogin,
            channelName = channelName,
            channelImageURL = channelImageURL,
            gameId = info.gameId,
            gameSlug = info.gameSlug,
            gameName = info.gameName,
            title = info.title,
            thumbnailURL = info.thumbnailURL,
            createdAt = info.createdAt,
            viewCount = info.viewCount,
            durationSeconds = info.durationSeconds,
            type = info.type,
            animatedPreviewURL = info.animatedPreviewURL,
        )

        internal fun parseHelixDuration(duration: String?): Int? {
            if (duration.isNullOrBlank()) return null
            val hours = Regex("""(\d+)h""").find(duration)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val minutes = Regex("""(\d+)m""").find(duration)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val seconds = Regex("""(\d+)s""").find(duration)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            return (hours * 3600 + minutes * 60 + seconds).takeIf { it > 0 }
        }

        /** Account follows win when present; local follows feed the list signed out. */
        internal fun helixChannels(
            accountFollows: List<Triple<String?, String?, String?>>,
            localFollows: List<Triple<String?, String?, String?>>,
        ): List<Triple<String?, String?, String?>> =
            if (accountFollows.isNotEmpty()) accountFollows else localFollows

        internal fun sortHelixVideos(videos: List<Video>, sort: VideoSort?): List<Video> =
            if (sort == VideoSort.VIEWS) {
                videos.sortedByDescending { it.viewCount ?: 0 }
            } else {
                videos.sortedByDescending { it.createdAt.orEmpty() }
            }
    }

    override fun getRefreshKey(state: PagingState<Int, Video>): Int? {
        return state.anchorPosition?.let { anchorPosition ->
            val anchorPage = state.closestPageToPosition(anchorPosition)
            anchorPage?.prevKey?.plus(1) ?: anchorPage?.nextKey?.minus(1)
        }
    }
}
