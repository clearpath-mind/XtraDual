package com.github.andreyasadchy.xtra.kick.follows

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.github.andreyasadchy.xtra.R
import com.github.andreyasadchy.xtra.kick.api.KickWebsiteApi
import com.github.andreyasadchy.xtra.kick.ui.KickPlayerActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Polls local Kick follows every 15 minutes and notifies when a followed
 * channel is live with a new stream (identified by livestream created_at/id,
 * so restarts of the same stream don't re-notify). Mirrors the existing
 * Twitch LiveNotificationWorker pattern.
 */
class KickLiveCheckWorker(
    private val context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val store = KickFollowStore(context)
        val follows = store.getAll()
        if (follows.isEmpty()) return Result.success()

        val api = KickWebsiteApi(OkHttpClient(), Json { ignoreUnknownKeys = true })
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        for (follow in follows) {
            val channel = try {
                withContext(Dispatchers.IO) { api.getChannel(follow.slug) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                continue
            }
            val livestream = channel.livestream ?: continue
            val streamKey = livestream.createdAt ?: livestream.id?.toString() ?: continue
            if (store.lastNotifiedStreamKey(follow.slug) == streamKey) continue
            store.markNotified(follow.slug, streamKey)

            val channelId = CHANNEL_ID
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                notificationManager.getNotificationChannel(channelId) == null
            ) {
                notificationManager.createNotificationChannel(
                    NotificationChannel(
                        channelId,
                        ContextCompat.getString(context, R.string.kick_notification_channel_title),
                        NotificationManager.IMPORTANCE_DEFAULT,
                    )
                )
            }
            val playerIntent = Intent(context, KickPlayerActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(KickPlayerActivity.EXTRA_SLUG, channel.slug ?: follow.slug)
                putExtra(KickPlayerActivity.EXTRA_TITLE, livestream.title.orEmpty())
                putExtra(
                    KickPlayerActivity.EXTRA_PLAYBACK_URL,
                    livestream.playbackUrl ?: channel.playbackUrl.orEmpty()
                )
                putExtra(
                    KickPlayerActivity.EXTRA_CHANNEL_ID,
                    (channel.id ?: channel.userId)?.toString().orEmpty()
                )
                putExtra(KickPlayerActivity.EXTRA_CHATROOM_ID, channel.chatroom?.id?.toString().orEmpty())
                putExtra(
                    KickPlayerActivity.EXTRA_BROADCASTER_USER_ID,
                    (channel.userId ?: channel.id)?.toString().orEmpty()
                )
            }
            val notification = NotificationCompat.Builder(context, channelId).apply {
                setContentTitle(
                    ContextCompat.getString(context, R.string.kick_is_live).format(
                        follow.username ?: channel.slug ?: follow.slug
                    )
                )
                setContentText(livestream.title.orEmpty())
                setSmallIcon(R.drawable.notification_icon)
                setAutoCancel(true)
                setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        follow.slug.hashCode(),
                        playerIntent,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                )
            }.build()
            notificationManager.notify(follow.slug.hashCode(), notification)
        }
        return Result.success()
    }

    companion object {
        private const val CHANNEL_ID = "xtradual_kick_live"
        private const val WORK_NAME = "kick_live_check"

        fun enqueue(context: Context) {
            val request = PeriodicWorkRequestBuilder<KickLiveCheckWorker>(15, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
