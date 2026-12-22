package com.github.andreyasadchy.xtra.ui.following.videos

import android.content.res.Configuration
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.paging.PagingData
import androidx.paging.PagingDataAdapter
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.RecyclerView
import com.github.andreyasadchy.xtra.R
import com.github.andreyasadchy.xtra.XtraApp
import com.github.andreyasadchy.xtra.databinding.CommonRecyclerViewLayoutBinding
import com.github.andreyasadchy.xtra.databinding.SortBarBinding
import com.github.andreyasadchy.xtra.model.ui.Bookmark
import com.github.andreyasadchy.xtra.model.ui.ChannelSort
import com.github.andreyasadchy.xtra.model.ui.Video
import com.github.andreyasadchy.xtra.ui.common.FragmentHost
import com.github.andreyasadchy.xtra.ui.common.PagedListFragment
import com.github.andreyasadchy.xtra.ui.common.Scrollable
import com.github.andreyasadchy.xtra.ui.common.Sortable
import com.github.andreyasadchy.xtra.ui.common.VideosAdapter
import com.github.andreyasadchy.xtra.ui.common.VideosSortDialog
import com.github.andreyasadchy.xtra.ui.download.DownloadDialog
import com.github.andreyasadchy.xtra.ui.following.videos.FollowedVideosViewModel.Companion.FollowedVideosViewModelFactory
import com.github.andreyasadchy.xtra.ui.main.MainActivity
import com.github.andreyasadchy.xtra.ui.mobile.MobileUi
import com.github.andreyasadchy.xtra.ui.tv.TvResumeHistory
import com.github.andreyasadchy.xtra.ui.tv.TvSubOnlyVodCache
import com.github.andreyasadchy.xtra.ui.tv.TvVodHistorySync
import com.github.andreyasadchy.xtra.ui.view.TvUi
import com.github.andreyasadchy.xtra.util.C
import com.github.andreyasadchy.xtra.util.TwitchApiHelper
import com.github.andreyasadchy.xtra.util.prefs
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class FollowedVideosFragment : PagedListFragment(), Scrollable, Sortable, VideosSortDialog.OnFilter {

    private var _binding: CommonRecyclerViewLayoutBinding? = null
    private val binding get() = _binding!!
    private val viewModel: FollowedVideosViewModel by viewModels { FollowedVideosViewModelFactory }
    private lateinit var pagingAdapter: PagingDataAdapter<Video, out RecyclerView.ViewHolder>
    private var resumeHeaderAdapter: MobileResumeRowHeaderAdapter? = null
    private var latestBookmarks: List<Bookmark> = emptyList()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = CommonRecyclerViewLayoutBinding.inflate(inflater, container, false)
        return binding.root
    }

    private fun openDownloadDialog(video: Video) {
        DownloadDialog.newVideoInstance(
            id = video.id,
            channelId = video.channelId,
            channelLogin = video.channelLogin,
            channelName = video.channelName,
            channelImage = video.channelImage,
            gameId = video.gameId,
            gameSlug = video.gameSlug,
            gameName = video.gameName,
            title = video.title,
            thumbnail = video.thumbnail,
            createdAt = video.createdAt,
            durationSeconds = video.durationSeconds,
            type = video.type,
            animatedPreviewUrl = video.animatedPreviewURL,
        ).show(childFragmentManager, null)
    }

    private fun toggleBookmark(video: Video) {
        viewModel.saveBookmark(
            requireContext().filesDir.path,
            video,
            requireContext().prefs().getString(C.NETWORK_LIBRARY, C.OKHTTP),
            TwitchApiHelper.getGQLHeaders(requireContext()),
            TwitchApiHelper.getHelixHeaders(requireContext()),
        )
    }

    private fun refreshMobileResumeRow() {
        val header = resumeHeaderAdapter ?: return
        val ctx = context ?: return
        val wasAtTop = _binding?.recyclerView?.canScrollVertically(-1) == false
        val enabled = ctx.prefs().getBoolean(C.UI_VIDEOS_CONTINUE_WATCHING, false)
        val items = if (enabled) TvResumeHistory.list(ctx) else emptyList()
        if (header.update(enabled, items)) {
            _binding?.recyclerView?.invalidateItemDecorations()
            if (header.isShown && wasAtTop) {
                _binding?.recyclerView?.scrollToPosition(0)
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        pagingAdapter = VideosAdapter(this, ::openDownloadDialog, ::toggleBookmark)
        setAdapter(binding.recyclerView, pagingAdapter)
        if (!TvUi.isTv(requireContext())) {
            val header = MobileResumeRowHeaderAdapter(
                fragment = this,
                onOpenVideo = { item, video ->
                    (activity as? MainActivity)?.startVideo(video, item.positionMs, false)
                },
                onShowActions = { item, video ->
                    val mainActivity = activity as? MainActivity ?: return@MobileResumeRowHeaderAdapter
                    val isBookmarked = latestBookmarks.any { it.videoId == video.id }
                    MobileUi.showVideoActions(
                        activity = mainActivity,
                        video = video,
                        positionMs = item.positionMs,
                        finished = false,
                        isBookmarked = isBookmarked,
                        showChannel = true,
                        showGame = true,
                        onBookmark = { toggleBookmark(video) },
                        onDownload = { openDownloadDialog(video) },
                        onHistoryRemoved = { refreshMobileResumeRow() },
                    )
                },
            )
            resumeHeaderAdapter = header
            binding.recyclerView.adapter = ConcatAdapter(header, pagingAdapter)
            binding.recyclerView.setFullSpanPredicate { pos -> header.isShown && pos == 0 }
            refreshMobileResumeRow()
        }
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, windowInsets ->
            if (activity?.findViewById<LinearLayout>(R.id.navBarContainer)?.isVisible == false) {
                val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
                binding.recyclerView.updatePadding(bottom = insets.bottom)
            }
            WindowInsetsCompat.CONSUMED
        }
    }

    override fun initialize() {
        viewLifecycleOwner.lifecycleScope.launch {
            if (viewModel.filter.value == null) {
                val sortValues = viewModel.getChannelSort("followed_videos")
                viewModel.setFilter(
                    sort = sortValues?.videoSort,
                    type = sortValues?.videoType,
                )
                viewModel.sortText.value = getString(
                    R.string.sort_and_type,
                    getString(
                        when (viewModel.sort) {
                            VideosSortDialog.SORT_TIME -> R.string.upload_date
                            VideosSortDialog.SORT_VIEWS -> R.string.view_count
                            else -> R.string.upload_date
                        }
                    ),
                    getString(R.string.all)
                )
            }
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.flow.collectLatest { pagingData ->
                    pagingAdapter.submitData(pagingData)
                }
            }
        }
        initializeAdapter(binding, pagingAdapter, enableScrollTopButton = false)
        if (!TvUi.isTv(requireContext())) {
            binding.swipeRefresh.setOnRefreshListener {
                pagingAdapter.refresh()
                val ctx = context
                if (ctx != null && ctx.prefs().getBoolean(C.UI_VIDEOS_CONTINUE_WATCHING, false)) {
                    TvVodHistorySync.pullFromTwitchAsync(
                        context = ctx,
                        xtraModule = (ctx.applicationContext as XtraApp).xtraModule,
                        force = true,
                    )
                    refreshMobileResumeRow()
                }
            }
            viewLifecycleOwner.lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    TvResumeHistory.changes.collectLatest {
                        refreshMobileResumeRow()
                    }
                }
            }
            viewLifecycleOwner.lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    TvSubOnlyVodCache.revision.drop(1).collect {
                        resumeHeaderAdapter?.notifySubOnlyChanged()
                    }
                }
            }
        }
        if (requireContext().prefs().getBoolean(C.PLAYER_USE_VIDEO_POSITIONS, true)) {
            viewLifecycleOwner.lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    viewModel.positions.collectLatest {
                        (pagingAdapter as VideosAdapter).setVideoPositions(it)
                    }
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.bookmarks.collectLatest {
                    latestBookmarks = it
                    (pagingAdapter as VideosAdapter).setBookmarksList(it)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshMobileResumeRow()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        resumeHeaderAdapter?.onConfigurationChanged()
    }

    override fun setupSortBar(sortBar: SortBarBinding) {
        sortBar.root.visibility = View.VISIBLE
        sortBar.root.setOnClickListener {
            VideosSortDialog.newInstance(
                sort = viewModel.sort,
                period = viewModel.period,
                type = viewModel.type,
            ).show(childFragmentManager, null)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.sortText.collectLatest {
                    sortBar.sortText.text = it
                }
            }
        }
    }

    override fun onChange(sort: String, sortText: CharSequence, period: String, periodText: CharSequence, type: String, typeText: CharSequence, languages: Array<String>, changed: Boolean, saveSort: Boolean, saveDefault: Boolean) {
        if ((parentFragment as? FragmentHost)?.currentFragment == this) {
            viewLifecycleOwner.lifecycleScope.launch {
                if (changed) {
                    binding.scrollTop.visibility = View.GONE
                    pagingAdapter.submitData(PagingData.empty())
                    viewModel.setFilter(sort, type)
                    viewModel.sortText.value = getString(R.string.sort_and_type, sortText, typeText)
                }
                if (saveDefault) {
                    val item = viewModel.getChannelSort("followed_videos")?.apply {
                        videoSort = sort
                        videoType = type
                    } ?: ChannelSort(
                        id = "followed_videos",
                        videoSort = sort,
                        videoType = type
                    )
                    viewModel.saveChannelSort(item)
                }
            }
        }
    }

    override fun deleteSavedSort() {}

    override fun scrollToTop() {
        binding.recyclerView.scrollToPosition(0)
    }

    override fun onNetworkRestored() {
        pagingAdapter.retry()
    }

    override fun onIntegrityTokenLoaded(callback: String?) {
        when (callback) {
            "refresh" -> {
                pagingAdapter.refresh()
            }
        }
    }

    override fun onDestroyView() {
        resumeHeaderAdapter = null
        super.onDestroyView()
        _binding = null
    }
}
