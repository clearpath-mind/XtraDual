package com.github.andreyasadchy.xtra.repository.datasource

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.github.andreyasadchy.xtra.model.ui.User
import com.github.andreyasadchy.xtra.repository.BookmarksRepository
import com.github.andreyasadchy.xtra.repository.GraphQLRepository
import com.github.andreyasadchy.xtra.repository.HelixRepository
import com.github.andreyasadchy.xtra.repository.LocalChannelFollowsRepository
import com.github.andreyasadchy.xtra.repository.OfflineVideosRepository
import com.github.andreyasadchy.xtra.util.C

class FollowedChannelsDataSource(
    private val sort: String,
    private val order: String,
    private val userId: String?,
    private val localChannelFollowsRepository: LocalChannelFollowsRepository,
    private val offlineVideosRepository: OfflineVideosRepository,
    private val bookmarksRepository: BookmarksRepository,
    private val gqlHeaders: Map<String, String>,
    private val graphQLRepository: GraphQLRepository,
    private val helixHeaders: Map<String, String>,
    private val helixRepository: HelixRepository,
    private val enableIntegrity: Boolean,
    private val networkLibrary: String?,
    /** TV: the channels live first (the favorites first, then by viewers), then the favorites, then the others. */
    private val liveFirst: Boolean = false,
    private val favorites: List<String> = emptyList(),
    private val watchTimesByLogin: Map<String, Long> = emptyMap(),
) : PagingSource<Int, User>() {
    private var api: String? = null
    private var offset: String? = null
    /** TV: the channels already shown first as live, left out of the next pages. */
    private var liveIds: Set<String> = emptySet()

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, User> {
        return if (!offset.isNullOrBlank()) {
            val list = mutableListOf<User>()
            val result = try {
                loadFromApi(params)
            } catch (e: Exception) {
                null
            }?.let {
                if (it is LoadResult.Error && it.throwable.message == C.FAILED_INTEGRITY_CHECK) {
                    return it
                }
                it as? LoadResult.Page
            }
            result?.data?.forEach { user ->
                user.accountFollow = true
                list.add(user)
            }
            // XtraDual: guest/local-follow only lists have no Twitch token; a failing
            // last-broadcast query must not kill the whole page (list + live ring).
            runCatching {
                list.filter { it.lastBroadcast == null || it.profileImageURL == null }.mapNotNull { it.id }.chunked(100).forEach { ids ->
                    val response = graphQLRepository.loadQueryUsersLastBroadcast(networkLibrary, gqlHeaders, ids)
                    if (enableIntegrity) {
                        response.errors?.find { it.message == C.FAILED_INTEGRITY_CHECK }?.let { return LoadResult.Error(Exception(it.message)) }
                    }
                    response.data?.users?.forEach { user ->
                        list.find { it.id == user?.id }?.let { item ->
                            if (item.profileImageURL == null) {
                                item.profileImageURL = user?.profileImageURL
                            }
                            item.lastBroadcast = user?.lastBroadcast?.startedAt?.toString()
                        }
                    }
                }
            }
            // XtraDual: enrich append pages too (previously only the first page got
            // live status, so later pages never showed the ring/badge).
            val enriched = mergeLiveAndSort(list, fetchLiveUsers(list), false, order, favorites)
            LoadResult.Page(
                data = if (liveIds.isEmpty()) enriched else enriched.filter { it.id !in liveIds },
                prevKey = null,
                nextKey = result?.nextKey
            )
        } else {
            val list = mutableListOf<User>()
            localChannelFollowsRepository.getAll().let { if (order == "asc") it.asReversed() else it }.forEach {
                list.add(User(
                    id = it.userId,
                    login = it.userLogin,
                    name = it.userName,
                    localFollow = true,
                ))
            }
            val result = if (!gqlHeaders[C.HEADER_TOKEN].isNullOrBlank() || !helixHeaders[C.HEADER_TOKEN].isNullOrBlank()) {
                try {
                    api = C.GQL
                    loadFromApi(params)
                } catch (e: Exception) {
                    try {
                        api = C.GQL_PERSISTED_QUERY
                        loadFromApi(params)
                    } catch (e: Exception) {
                        try {
                            api = C.HELIX
                            loadFromApi(params)
                        } catch (e: Exception) {
                            null
                        }
                    }
                }?.let {
                    if (it is LoadResult.Error && it.throwable.message == C.FAILED_INTEGRITY_CHECK) {
                        return it
                    }
                    it as? LoadResult.Page
                }
            } else null
            result?.data?.forEach { user ->
                val item = list.find { it.id == user.id }
                if (item == null) {
                    user.accountFollow = true
                    list.add(user)
                } else {
                    list.remove(item)
                    list.add(
                        User(
                            id = item.id,
                            login = user.login ?: item.login,
                            name = user.name ?: item.name,
                            profileImageURL = user.profileImageURL ?: item.profileImageURL,
                            lastBroadcast = user.lastBroadcast,
                            followedAt = user.followedAt,
                            accountFollow = true,
                            localFollow = item.localFollow,
                            // Keep the live state the base query carried; rebuilding
                            // without it silently drops the ring/badge.
                            liveGame = user.liveGame ?: item.liveGame,
                            liveViewers = user.liveViewers ?: item.liveViewers,
                            isLive = user.isLive == true || item.isLive == true,
                        )
                    )
                    if (item.localFollow && item.id != null && user.login != null && user.name != null
                        && (item.login != user.login || item.name != user.name)) {
                        localChannelFollowsRepository.getById(item.id)?.let {
                            localChannelFollowsRepository.update(it.apply {
                                userLogin = user.login
                                userName = user.name
                            })
                        }
                        offlineVideosRepository.getByUserId(item.id).forEach {
                            offlineVideosRepository.update(it.apply {
                                channelLogin = user.login
                                channelName = user.name
                            })
                        }
                        bookmarksRepository.getByUserId(item.id).forEach {
                            bookmarksRepository.update(it.apply {
                                userLogin = user.login
                                userName = user.name
                            })
                        }
                    }
                }
            }
            // XtraDual: same guard as the append branch - no Twitch token on guest lists.
            runCatching {
            list.filter {
                it.lastBroadcast == null || it.profileImageURL == null
            }.mapNotNull { it.id }.chunked(100).forEach { ids ->
                val response = graphQLRepository.loadQueryUsersLastBroadcast(networkLibrary, gqlHeaders, ids)
                if (enableIntegrity) {
                    response.errors?.find { it.message == C.FAILED_INTEGRITY_CHECK }?.let { return LoadResult.Error(Exception(it.message)) }
                }
                response.data?.users?.forEach { user ->
                    list.find { it.id == user?.id }?.let { item ->
                        list.remove(item)
                        list.add(
                            User(
                                id = item.id,
                                login = user?.login ?: item.login,
                                name = user?.displayName ?: item.name,
                                profileImageURL = user?.profileImageURL ?: item.profileImageURL,
                                lastBroadcast = user?.lastBroadcast?.startedAt?.toString(),
                                followedAt = item.followedAt,
                                accountFollow = item.accountFollow,
                                localFollow = item.localFollow,
                                // This enrichment query has no stream fields; carry
                                // over any live state already on the row.
                                liveGame = item.liveGame,
                                liveViewers = item.liveViewers,
                                isLive = item.isLive,
                            )
                        )
                        if (item.localFollow && item.id != null && user?.login != null && user.displayName != null
                            && (item.login != user.login || item.name != user.displayName)) {
                            localChannelFollowsRepository.getById(item.id)?.let {
                                localChannelFollowsRepository.update(it.apply {
                                    userLogin = user.login
                                    userName = user.displayName
                                })
                            }
                            offlineVideosRepository.getByUserId(item.id).forEach {
                                offlineVideosRepository.update(it.apply {
                                    channelLogin = user.login
                                    channelName = user.displayName
                                })
                            }
                            bookmarksRepository.getByUserId(item.id).forEach {
                                bookmarksRepository.update(it.apply {
                                    userLogin = user.login
                                    userName = user.displayName
                                })
                            }
                        }
                    }
                }
            }
            }
            var finalNextKey = result?.nextKey
            if (sort == "most_watched") {
                var pages = 0
                while (finalNextKey != null && !offset.isNullOrBlank() && pages < 4) {
                    pages++
                    val extra = runCatching {
                        loadFromApi(LoadParams.Append(finalNextKey, 100, false)) as? LoadResult.Page
                    }.getOrNull() ?: break
                    extra.data.forEach { user ->
                        if (list.none { it.id == user.id }) {
                            user.accountFollow = true
                            list.add(user)
                        }
                    }
                    finalNextKey = extra.nextKey
                }
                finalNextKey = null
            }
            val sorted = if (sort == "most_watched") {
                com.github.andreyasadchy.xtra.ui.tv.TvStats.sortUsersByMostWatched(
                    users = list,
                    watchTimesByLogin = watchTimesByLogin,
                    ascending = order == "asc",
                )
            } else {
                sortBase(list, sort, order)
            }
            LoadResult.Page(
                data = applyLiveStatusAndSort(sorted),
                prevKey = null,
                nextKey = finalNextKey
            )
        }
    }

    /**
     * Enriches followed channels with live status (game + viewer count) across ALL sorts so the red ring
     * and LIVE badge always appear. When [liveFirst] is true:
     * - desc: live channels first (favorites, then viewers desc), then offline channels (favorites first).
     * - asc: exact inverse — offline channels first, then live channels at the bottom (viewers asc).
     * When [liveFirst] is false: preserves the requested sort order (last broadcast / A-Z / followed date).
     */
    private suspend fun applyLiveStatusAndSort(sorted: List<User>): List<User> {
        val live = fetchLiveUsers(sorted)
        // Ids of the sorted rows shown live (matched by id or login), so append
        // pages can drop them instead of re-showing the same channel offline.
        liveIds = if (liveFirst) matchedLiveIds(sorted, live) else emptySet()
        return mergeLiveAndSort(
            sorted = sorted,
            live = live,
            liveFirst = liveFirst,
            order = order,
            favorites = favorites,
        )
    }

    private suspend fun fetchLiveUsers(sorted: List<User>): List<User> {
        // Base GQL query now carries stream info itself; use it directly when present.
        val alreadyLive = sorted.filter { it.liveViewers != null }
        if (alreadyLive.isNotEmpty()) return alreadyLive
        var live = if (!gqlHeaders[C.HEADER_TOKEN].isNullOrBlank()) {
            try {
                graphQLRepository.loadQueryUserFollowedStreams(networkLibrary, gqlHeaders, 100, null)
                    .data?.user?.followedLiveUsers?.edges?.mapNotNull { edge ->
                        edge?.node?.let { node ->
                            val known = sorted.find { it.id == node.id }
                            User(
                                id = node.id,
                                login = node.login,
                                name = node.displayName,
                                profileImageURL = node.profileImageURL ?: known?.profileImageURL,
                                lastBroadcast = known?.lastBroadcast,
                                followedAt = known?.followedAt,
                                accountFollow = true,
                                localFollow = known?.localFollow == true,
                                liveGame = node.stream?.game?.displayName,
                                liveViewers = node.stream?.viewersCount ?: 0,
                                isLive = node.stream != null,
                            )
                        }
                    }.orEmpty()
            } catch (e: Exception) {
                emptyList()
            }
        } else emptyList()
        // XtraDual: without an account GQL token (guest/local follows) the enrichment
        // above never runs, so live channels got no ring/badge. The public GQL
        // users-by-login query carries stream info with web headers (the same
        // mechanism Following Streams uses signed out), so try that first.
        // Helix streams need a bearer token and stay a signed-in-only fallback.
        fun hasLiveMatch(): Boolean {
            val ids = live.mapNotNull { it.id }.toSet()
            val logins = live.mapNotNull { it.login?.lowercase() }.toSet()
            return sorted.any {
                (it.id != null && it.id in ids) ||
                    it.login?.lowercase()?.let { login -> login in logins } == true
            }
        }
        if (!hasLiveMatch()) {
            val gqlLive = try {
                val streamInfos = sorted.mapNotNull { it.login }.chunked(100).flatMap { chunk ->
                    val response = graphQLRepository.loadQueryUsersStream(networkLibrary, gqlHeaders, logins = chunk)
                    if (enableIntegrity) {
                        response.errors?.find { it.message == C.FAILED_INTEGRITY_CHECK }?.let { throw Exception(it.message) }
                    }
                    response.data?.users.orEmpty().mapNotNull { user ->
                        val stream = user?.stream ?: return@mapNotNull null
                        StreamInfo(
                            id = user.id,
                            login = user.login,
                            game = stream.game?.displayName,
                            viewers = stream.viewersCount,
                        )
                    }
                }
                liveUsersFromStreams(sorted, streamInfos)
            } catch (e: Exception) {
                emptyList()
            }
            val knownIds = live.mapNotNull { it.id }.toSet()
            live = live + gqlLive.filter { it.id !in knownIds }
        }
        val liveIdsSoFar = live.mapNotNull { it.id }.toSet()
        if (!helixHeaders[C.HEADER_TOKEN].isNullOrBlank() && sorted.none { it.id != null && it.id in liveIdsSoFar }) {
            val helixLive = try {
                sorted.mapNotNull { it.login }.chunked(100).flatMap { chunk ->
                    helixRepository.getStreams(
                        networkLibrary = networkLibrary,
                        headers = helixHeaders,
                        logins = chunk,
                        limit = 100,
                    ).data
                }.mapNotNull { stream ->
                    val known = sorted.find { it.id == stream.channelId || it.login.equals(stream.channelLogin, true) }
                    known?.let {
                        User(
                            id = known.id,
                            login = known.login,
                            name = known.name,
                            profileImageURL = known.profileImageURL,
                            lastBroadcast = known.lastBroadcast,
                            followedAt = known.followedAt,
                            accountFollow = known.accountFollow,
                            localFollow = known.localFollow,
                            liveGame = stream.gameName,
                            liveViewers = stream.viewerCount ?: 0,
                            isLive = true,
                        )
                    }
                }
            } catch (e: Exception) {
                emptyList()
            }
            live = live + helixLive.filter { it.id !in liveIdsSoFar }
        }
        return live
    }

    companion object {
        internal fun sortBase(list: List<User>, sort: String, order: String): List<User> {
            return if (order == "asc") {
                when (sort) {
                    "created_at" -> list.sortedWith(compareBy(nullsLast()) { it.followedAt })
                    "login" -> list.sortedWith(compareBy(nullsLast()) { it.login })
                    else -> list.sortedWith(compareBy(nullsLast()) { it.lastBroadcast })
                }
            } else {
                when (sort) {
                    "created_at" -> list.sortedWith(compareByDescending(nullsFirst()) { it.followedAt })
                    "login" -> list.sortedWith(compareByDescending(nullsFirst()) { it.login })
                    else -> list.sortedWith(compareByDescending(nullsFirst()) { it.lastBroadcast })
                }
            }
        }

        /** Live info for one channel from the public users-by-login GQL query. */
        internal data class StreamInfo(
            val id: String?,
            val login: String?,
            val game: String?,
            val viewers: Int?,
        )

        /** Live [User] rows for the [sorted] entries present in [streams] (matched by id or login). */
        internal fun liveUsersFromStreams(sorted: List<User>, streams: List<StreamInfo>): List<User> =
            streams.mapNotNull { info ->
                val known = sorted.find {
                    (info.id != null && it.id == info.id) || it.login.equals(info.login, true)
                } ?: return@mapNotNull null
                User(
                    id = known.id,
                    login = known.login,
                    name = known.name,
                    profileImageURL = known.profileImageURL,
                    lastBroadcast = known.lastBroadcast,
                    followedAt = known.followedAt,
                    accountFollow = known.accountFollow,
                    localFollow = known.localFollow,
                    liveGame = info.game,
                    liveViewers = info.viewers ?: 0,
                    isLive = true,
                )
            }

        /** Ids of [sorted] rows that have a live entry (matched by id or login). */
        internal fun matchedLiveIds(sorted: List<User>, live: List<User>): Set<String> {
            val liveIds = live.mapNotNull { it.id }.toSet()
            val liveLogins = live.mapNotNull { it.login?.lowercase() }.toSet()
            return sorted.filter { user ->
                user.id in liveIds || user.login?.lowercase()?.let { it in liveLogins } == true
            }.mapNotNull { it.id }.toSet()
        }

        internal fun mergeLiveAndSort(
            sorted: List<User>,
            live: List<User>,
            liveFirst: Boolean,
            order: String,
            favorites: List<String>,
        ): List<User> {
            val favoriteIndex = { login: String? -> favorites.indexOf(login).takeIf { it >= 0 } ?: Int.MAX_VALUE }
            if (!liveFirst) {
                if (live.isEmpty()) return sorted
                val liveById = live.associateBy { it.id }
                val liveByLogin = live.filter { !it.login.isNullOrBlank() }.associateBy { it.login!!.lowercase() }
                return sorted.map { user ->
                    val liveInfo = liveById[user.id]
                        ?: user.login?.lowercase()?.let { liveByLogin[it] }
                    if (liveInfo != null) {
                        User(
                            id = user.id,
                            login = user.login,
                            name = user.name,
                            profileImageURL = user.profileImageURL ?: liveInfo.profileImageURL,
                            lastBroadcast = user.lastBroadcast,
                            followedAt = user.followedAt,
                            accountFollow = user.accountFollow,
                            localFollow = user.localFollow,
                            liveGame = liveInfo.liveGame,
                            liveViewers = liveInfo.liveViewers,
                            isLive = true,
                        )
                    } else {
                        user
                    }
                }
            }
            // Exclude matched rows by login too: a live entry whose id differs
            // from the followed row (matched by login only) must not reappear
            // in the offline section.
            val liveIds = live.mapNotNull { it.id }.toSet()
            val liveLogins = live.mapNotNull { it.login?.lowercase() }.toSet()
            val notLive = { user: User ->
                user.id !in liveIds && user.login?.lowercase()?.let { it in liveLogins } != true
            }
            if (order == "asc") {
                val liveAsc = live.sortedWith(compareBy<User> { it.liveViewers ?: 0 }.thenByDescending { favoriteIndex(it.login) })
                val restAsc = sorted.filter(notLive)
                return restAsc + liveAsc
            }
            val liveSorted = live.sortedWith(compareBy<User> { favoriteIndex(it.login) }.thenByDescending { it.liveViewers ?: 0 })
            // a stable sort: the favorites first in their order, the others keep the order of the sort
            val rest = sorted.filter(notLive).sortedBy { favoriteIndex(it.login) }
            return liveSorted + rest
        }
    }

    private suspend fun loadFromApi(params: LoadParams<Int>): LoadResult<Int, User> {
        return when (api) {
            C.GQL -> if (!gqlHeaders[C.HEADER_TOKEN].isNullOrBlank()) gqlQueryLoad(params) else throw Exception()
            C.GQL_PERSISTED_QUERY -> if (!gqlHeaders[C.HEADER_TOKEN].isNullOrBlank()) gqlLoad(params) else throw Exception()
            C.HELIX -> if (!helixHeaders[C.HEADER_TOKEN].isNullOrBlank()) helixLoad(params) else throw Exception()
            else -> throw Exception()
        }
    }

    private suspend fun gqlQueryLoad(params: LoadParams<Int>): LoadResult<Int, User> {
        val response = graphQLRepository.loadQueryUserFollowedUsers(networkLibrary, gqlHeaders, 100, offset)
        if (enableIntegrity) {
            response.errors?.find { it.message == C.FAILED_INTEGRITY_CHECK }?.let { return LoadResult.Error(Exception(it.message)) }
        }
        val data = response.data!!.user!!.follows!!
        val items = data.edges!!
        val list = items.mapNotNull { item ->
            item?.node?.let {
                User(
                    id = it.id,
                    login = it.login,
                    name = it.displayName,
                    profileImageURL = it.profileImageURL,
                    lastBroadcast = it.lastBroadcast?.startedAt?.toString(),
                    followedAt = item.followedAt?.toString(),
                    liveGame = it.stream?.game?.displayName,
                    liveViewers = it.stream?.viewersCount,
                    isLive = it.stream != null,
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

    private suspend fun gqlLoad(params: LoadParams<Int>): LoadResult<Int, User> {
        val response = graphQLRepository.loadFollowedChannels(networkLibrary, gqlHeaders, 100, offset)
        if (enableIntegrity) {
            response.errors?.find { it.message == C.FAILED_INTEGRITY_CHECK }?.let { return LoadResult.Error(Exception(it.message)) }
        }
        val data = response.data!!.user.follows
        val items = data.edges
        val list = items.map { item ->
            item.node.let {
                User(
                    id = it.id,
                    login = it.login,
                    name = it.displayName,
                    profileImageURL = it.profileImageURL,
                    followedAt = it.self?.follower?.followedAt,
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

    private suspend fun helixLoad(params: LoadParams<Int>): LoadResult<Int, User> {
        val response = helixRepository.getUserFollows(
            networkLibrary = networkLibrary,
            headers = helixHeaders,
            userId = userId,
            limit = 100,
            offset = offset,
        )
        val list = response.data.map {
            User(
                id = it.id,
                login = it.login,
                name = it.displayName,
                followedAt = it.followedAt,
            )
        }
        offset = response.pagination?.cursor
        return LoadResult.Page(
            data = list,
            prevKey = null,
            nextKey = if (!offset.isNullOrBlank()) {
                (params.key ?: 1) + 1
            } else null
        )
    }

    override fun getRefreshKey(state: PagingState<Int, User>): Int? {
        return state.anchorPosition?.let { anchorPosition ->
            val anchorPage = state.closestPageToPosition(anchorPosition)
            anchorPage?.prevKey?.plus(1) ?: anchorPage?.nextKey?.minus(1)
        }
    }
}
