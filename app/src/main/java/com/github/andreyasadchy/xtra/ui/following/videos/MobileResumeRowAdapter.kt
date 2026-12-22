package com.github.andreyasadchy.xtra.ui.following.videos

import android.content.res.Configuration
import android.os.Parcelable
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.target
import coil3.request.transformations
import coil3.transform.CircleCropTransformation
import com.github.andreyasadchy.xtra.R
import com.github.andreyasadchy.xtra.databinding.FollowedVideosResumeHeaderBinding
import com.github.andreyasadchy.xtra.databinding.FollowedVideosResumeItemBinding
import com.github.andreyasadchy.xtra.model.ui.Video
import com.github.andreyasadchy.xtra.ui.tv.TvResumeHistory
import com.github.andreyasadchy.xtra.ui.tv.TvSubOnlyVodCache
import com.github.andreyasadchy.xtra.ui.tv.TvVideoThumbnail
import com.github.andreyasadchy.xtra.ui.view.TvCards
import com.github.andreyasadchy.xtra.util.C
import com.github.andreyasadchy.xtra.util.prefs
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Mobile-only single-item header adapter for ConcatAdapter at the top of Following > Videos.
 * Renders a horizontally scrollable "Continue watching" row that scrolls away naturally with the VOD list.
 */
class MobileResumeRowHeaderAdapter(
    private val fragment: Fragment,
    private val onOpenVideo: (TvResumeHistory.Item, Video) -> Unit,
    private val onShowActions: (TvResumeHistory.Item, Video) -> Unit,
) : RecyclerView.Adapter<MobileResumeRowHeaderAdapter.HeaderViewHolder>() {

    private var enabled: Boolean = false
    private var items: List<TvResumeHistory.Item> = emptyList()
    private var savedLayoutState: Parcelable? = null
    private var boundRecyclerView: RecyclerView? = null

    private val cardsAdapter = MobileResumeCardsAdapter(fragment, onOpenVideo, onShowActions)

    val isShown: Boolean
        get() = enabled && items.isNotEmpty()

    fun update(enabled: Boolean, newItems: List<TvResumeHistory.Item>): Boolean {
        val wasShown = isShown
        this.enabled = enabled
        this.items = newItems
        cardsAdapter.submitList(if (enabled) newItems else emptyList())
        val nowShown = isShown
        when {
            !wasShown && nowShown -> notifyItemInserted(0)
            wasShown && !nowShown -> {
                savedLayoutState = null
                notifyItemRemoved(0)
            }
            wasShown && nowShown -> notifyItemChanged(0, PAYLOAD_HEADER_META)
        }
        return wasShown != nowShown
    }

    fun notifySubOnlyChanged() {
        cardsAdapter.notifySubOnlyChanged()
    }

    fun onConfigurationChanged() {
        cardsAdapter.onConfigurationChanged()
    }

    override fun getItemCount(): Int = if (isShown) 1 else 0

    override fun getItemViewType(position: Int): Int = VIEW_TYPE_RESUME_HEADER

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HeaderViewHolder {
        val binding = FollowedVideosResumeHeaderBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return HeaderViewHolder(binding)
    }

    override fun onBindViewHolder(holder: HeaderViewHolder, position: Int) {
        holder.bind(items.size)
    }

    override fun onBindViewHolder(holder: HeaderViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it == PAYLOAD_HEADER_META }) {
            holder.updateCount(items.size)
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    override fun onViewRecycled(holder: HeaderViewHolder) {
        savedLayoutState = holder.saveScrollState()
        if (boundRecyclerView === holder.recyclerView) {
            boundRecyclerView = null
        }
        super.onViewRecycled(holder)
    }

    inner class HeaderViewHolder(
        private val binding: FollowedVideosResumeHeaderBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        val recyclerView: RecyclerView get() = binding.resumeRecyclerView
        private val layoutManager = LinearLayoutManager(binding.root.context, RecyclerView.HORIZONTAL, false)

        init {
            binding.resumeRecyclerView.apply {
                this.layoutManager = this@HeaderViewHolder.layoutManager
                this.adapter = cardsAdapter
                (itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
                setHasFixedSize(false)
                // Prevent horizontal swipes in this row from flipping the parent ViewPager2 tabs,
                // while still letting vertical swipes scroll the outer VOD grid & SwipeRefreshLayout.
                val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
                var downX = 0f
                var downY = 0f
                var lockedAxis = 0 // 0 = undecided, 1 = horizontal, 2 = vertical
                addOnItemTouchListener(object : RecyclerView.OnItemTouchListener {
                    override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                        val canScrollHoriz = rv.canScrollHorizontally(-1) || rv.canScrollHorizontally(1)
                        when (e.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                downX = e.x
                                downY = e.y
                                lockedAxis = 0
                                if (canScrollHoriz) {
                                    rv.parent?.requestDisallowInterceptTouchEvent(true)
                                }
                            }
                            MotionEvent.ACTION_MOVE -> {
                                val dx = abs(e.x - downX)
                                val dy = abs(e.y - downY)
                                if (lockedAxis == 0 && (dx > touchSlop || dy > touchSlop)) {
                                    lockedAxis = if (dy > dx * 1.15f) 2 else 1
                                }
                                if (lockedAxis == 2) {
                                    rv.parent?.requestDisallowInterceptTouchEvent(false)
                                } else if (lockedAxis == 1 && canScrollHoriz) {
                                    rv.parent?.requestDisallowInterceptTouchEvent(true)
                                }
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                lockedAxis = 0
                                rv.parent?.requestDisallowInterceptTouchEvent(false)
                            }
                        }
                        return false
                    }

                    override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {}
                    override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {}
                })
            }
        }

        fun bind(count: Int) {
            boundRecyclerView = binding.resumeRecyclerView
            updateCount(count)
            savedLayoutState?.let { state ->
                layoutManager.onRestoreInstanceState(state)
                savedLayoutState = null
            }
        }

        fun updateCount(count: Int) {
            binding.resumeSectionCount.text = count.toString()
            binding.resumeSectionCount.visibility = if (count > 0) View.VISIBLE else View.GONE
        }

        fun saveScrollState(): Parcelable? = layoutManager.onSaveInstanceState()
    }

    companion object {
        private const val VIEW_TYPE_RESUME_HEADER = 142801
        private const val PAYLOAD_HEADER_META = "resume_header_meta"

        /**
         * Computes a responsive horizontal card width (dp) so the row looks balanced on phones and tablets
         * in both portrait and landscape without taking excessive vertical space in phone landscape.
         */
        internal fun computeCardWidthDp(
            screenWidthDp: Int,
            smallestScreenWidthDp: Int,
            isLandscape: Boolean,
        ): Int {
            val isTablet = smallestScreenWidthDp >= 600
            if (isTablet) {
                return if (isLandscape) {
                    (screenWidthDp / 4.2f).toInt().coerceIn(232, 264)
                } else {
                    (screenWidthDp / 2.7f).toInt().coerceIn(228, 256)
                }
            }
            return if (isLandscape) {
                (screenWidthDp / 3.4f).toInt().coerceIn(192, 224)
            } else {
                (screenWidthDp * 0.56f).toInt().coerceIn(192, 228)
            }
        }

        /** Computes 0..1000 progress bar value, or null when duration is unknown/invalid. */
        internal fun computeProgressPermille(positionMs: Long, durationSeconds: Int?): Int? {
            val durSec = durationSeconds ?: return null
            if (durSec <= 0) return null
            val durationMs = durSec * 1000L
            return ((positionMs.coerceIn(0L, durationMs) * 1000L) / durationMs).toInt().coerceIn(0, 1000)
        }

        /** Formats a remaining duration in milliseconds as H:MM:SS or M:SS without platform DateUtils dependency. */
        internal fun formatRemainingTime(remainingMs: Long): String {
            val totalSeconds = (remainingMs.coerceAtLeast(0L) / 1000L)
            val hours = totalSeconds / 3600L
            val minutes = (totalSeconds % 3600L) / 60L
            val seconds = totalSeconds % 60L
            return if (hours > 0L) {
                "%d:%02d:%02d".format(hours, minutes, seconds)
            } else {
                "%d:%02d".format(minutes, seconds)
            }
        }

        internal fun toVideo(item: TvResumeHistory.Item): Video = Video(
            id = item.id,
            channelId = item.channelId,
            channelLogin = item.channelLogin,
            channelName = item.channelName,
            channelImageURL = item.channelImage,
            gameId = item.gameId,
            gameName = item.gameName,
            title = item.title,
            thumbnailURL = item.thumbnail,
            createdAt = item.createdAt,
            durationSeconds = item.durationSeconds,
            type = item.type,
            subOnly = item.subOnly,
        )
    }
}

private class MobileResumeCardsAdapter(
    private val fragment: Fragment,
    private val onOpenVideo: (TvResumeHistory.Item, Video) -> Unit,
    private val onShowActions: (TvResumeHistory.Item, Video) -> Unit,
) : ListAdapter<TvResumeHistory.Item, MobileResumeCardsAdapter.CardViewHolder>(DIFF_CALLBACK) {

    fun notifySubOnlyChanged() {
        if (itemCount > 0) {
            notifyItemRangeChanged(0, itemCount, PAYLOAD_SUB_BADGE)
        }
    }

    fun onConfigurationChanged() {
        if (itemCount > 0) {
            notifyItemRangeChanged(0, itemCount, PAYLOAD_CARD_WIDTH)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CardViewHolder {
        val binding = FollowedVideosResumeItemBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return CardViewHolder(binding)
    }

    override fun onBindViewHolder(holder: CardViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onBindViewHolder(holder: CardViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isEmpty()) {
            super.onBindViewHolder(holder, position, payloads)
            return
        }
        val item = getItem(position)
        var handled = true
        for (payload in payloads) {
            when (payload) {
                PAYLOAD_SUB_BADGE -> holder.bindSubOnlyBadge(item)
                PAYLOAD_CARD_WIDTH -> holder.applyResponsiveWidth()
                else -> handled = false
            }
        }
        if (!handled) {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    inner class CardViewHolder(
        private val binding: FollowedVideosResumeItemBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun applyResponsiveWidth() {
            val res = binding.root.resources
            val cfg = res.configuration
            val widthDp = MobileResumeRowHeaderAdapter.computeCardWidthDp(
                screenWidthDp = cfg.screenWidthDp,
                smallestScreenWidthDp = cfg.smallestScreenWidthDp,
                isLandscape = cfg.orientation == Configuration.ORIENTATION_LANDSCAPE,
            )
            val widthPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                widthDp.toFloat(),
                res.displayMetrics,
            ).roundToInt()
            val lp = binding.root.layoutParams
            if (lp != null && lp.width != widthPx) {
                lp.width = widthPx
                binding.root.layoutParams = lp
            }
        }

        fun bindSubOnlyBadge(item: TvResumeHistory.Item) {
            val isSub = item.subOnly || TvSubOnlyVodCache.isSubOnly(item.id)
            binding.subOnlyBadge.visibility = if (isSub) View.VISIBLE else View.GONE
        }

        fun bind(item: TvResumeHistory.Item) {
            applyResponsiveWidth()
            val context = binding.root.context
            val video = MobileResumeRowHeaderAdapter.toVideo(item)

            binding.root.setOnClickListener { onOpenVideo(item, video) }
            binding.root.setOnLongClickListener {
                onShowActions(item, video)
                true
            }
            binding.options.setOnClickListener { onShowActions(item, video) }

            val thumbUrl = video.thumbnail
            val avatarUrl = video.channelImage
            val missing = TvVideoThumbnail.isMissing(item.thumbnail)
            binding.thumbnail.alpha = if (missing) 0.55f else 1f
            binding.thumbnailAvatar.visibility = if (missing && avatarUrl != null) View.VISIBLE else View.GONE
            if (missing && avatarUrl != null) {
                context.imageLoader.enqueue(
                    ImageRequest.Builder(context).apply {
                        data(avatarUrl)
                        transformations(CircleCropTransformation())
                        target(binding.thumbnailAvatar)
                    }.build()
                )
            }
            context.imageLoader.enqueue(
                ImageRequest.Builder(context).apply {
                    data(if (missing) avatarUrl else thumbUrl)
                    if (missing && avatarUrl != null) {
                        transformations(TvCards.BlurTransformation)
                    }
                    diskCachePolicy(CachePolicy.DISABLED)
                    crossfade(true)
                    target(binding.thumbnail)
                }.build()
            )

            bindSubOnlyBadge(item)
            if (!item.subOnly && !TvSubOnlyVodCache.isKnown(item.id)) {
                TvSubOnlyVodCache.enqueue(context, item.id)
            }

            val progressPermille = MobileResumeRowHeaderAdapter.computeProgressPermille(item.positionMs, item.durationSeconds)
            val durationMs = (item.durationSeconds ?: 0) * 1000L
            if (progressPermille != null && durationMs > 0L) {
                val remainingMs = (durationMs - item.positionMs).coerceAtLeast(0L)
                binding.timeLeft.text = context.getString(
                    R.string.tv_time_left,
                    MobileResumeRowHeaderAdapter.formatRemainingTime(remainingMs),
                )
                binding.timeLeft.visibility = View.VISIBLE
                binding.progressBar.progress = progressPermille
                binding.progressBar.visibility = View.VISIBLE
            } else {
                binding.timeLeft.visibility = View.GONE
                binding.progressBar.visibility = View.GONE
            }

            val titleText = item.title?.trim().orEmpty()
            val channelText = item.channelName?.takeIf { it.isNotBlank() } ?: item.channelLogin.orEmpty()
            binding.title.text = titleText.ifEmpty { channelText }
            binding.username.text = channelText
            binding.username.visibility = if (channelText.isNotEmpty() && titleText.isNotEmpty()) View.VISIBLE else View.GONE

            if (!avatarUrl.isNullOrBlank()) {
                binding.userImage.visibility = View.VISIBLE
                context.imageLoader.enqueue(
                    ImageRequest.Builder(context).apply {
                        data(avatarUrl)
                        if (context.prefs().getBoolean(C.UI_ROUND_USER_IMAGE, true)) {
                            transformations(CircleCropTransformation())
                        }
                        crossfade(true)
                        target(binding.userImage)
                    }.build()
                )
            } else {
                binding.userImage.visibility = View.GONE
            }
        }
    }

    companion object {
        private const val PAYLOAD_SUB_BADGE = "sub_badge"
        private const val PAYLOAD_CARD_WIDTH = "card_width"

        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<TvResumeHistory.Item>() {
            override fun areItemsTheSame(oldItem: TvResumeHistory.Item, newItem: TvResumeHistory.Item): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: TvResumeHistory.Item, newItem: TvResumeHistory.Item): Boolean =
                oldItem.title == newItem.title &&
                    oldItem.channelName == newItem.channelName &&
                    oldItem.channelLogin == newItem.channelLogin &&
                    oldItem.channelImage == newItem.channelImage &&
                    oldItem.thumbnail == newItem.thumbnail &&
                    oldItem.durationSeconds == newItem.durationSeconds &&
                    oldItem.positionMs == newItem.positionMs &&
                    oldItem.subOnly == newItem.subOnly &&
                    oldItem.updatedAtMs == newItem.updatedAtMs
        }
    }
}
