package com.github.andreyasadchy.xtra.kick.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.github.andreyasadchy.xtra.R
import com.github.andreyasadchy.xtra.kick.api.KickOfficialApiClient
import com.github.andreyasadchy.xtra.kick.api.KickWebsiteApi
import com.github.andreyasadchy.xtra.kick.auth.KickTokenStore
import com.github.andreyasadchy.xtra.kick.follows.KickFollow
import com.github.andreyasadchy.xtra.kick.follows.KickFollowStore
import com.github.andreyasadchy.xtra.kick.follows.KickLiveCheckWorker
import com.github.andreyasadchy.xtra.kick.chat.KickCentrifugoChatWebSocket
import com.github.andreyasadchy.xtra.kick.chat.KickChatParser
import com.github.andreyasadchy.xtra.kick.model.KickMessage
import com.github.andreyasadchy.xtra.kick.model.KickOfficialPostChatMessageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import java.util.UUID

/**
 * Kick live player (mobile v1): Media3 HLS playback of the signed playback_url
 * plus Centrifugo live chat under the video. Sending uses the official API
 * (chat:write scope) when logged in. Twitch adblock/points/DVR do not apply.
 */
class KickPlayerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val slug = intent.getStringExtra(EXTRA_SLUG).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val playbackUrl = intent.getStringExtra(EXTRA_PLAYBACK_URL).orEmpty()
        val channelId = intent.getStringExtra(EXTRA_CHANNEL_ID).orEmpty()
        val chatroomId = intent.getStringExtra(EXTRA_CHATROOM_ID).orEmpty()
        val broadcasterUserId = intent.getStringExtra(EXTRA_BROADCASTER_USER_ID).orEmpty()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    KickPlayerScreen(
                        slug = slug,
                        title = title,
                        playbackUrl = playbackUrl,
                        initialChannelId = channelId,
                        initialChatroomId = chatroomId,
                        initialBroadcasterUserId = broadcasterUserId,
                    )
                }
            }
        }
    }

    companion object {
        const val EXTRA_SLUG = "kick_slug"
        const val EXTRA_TITLE = "kick_title"
        const val EXTRA_PLAYBACK_URL = "kick_playback_url"
        const val EXTRA_CHANNEL_ID = "kick_channel_id"
        const val EXTRA_CHATROOM_ID = "kick_chatroom_id"
        const val EXTRA_BROADCASTER_USER_ID = "kick_broadcaster_user_id"
    }
}

@Composable
private fun KickPlayerScreen(
    slug: String,
    title: String,
    playbackUrl: String,
    initialChannelId: String,
    initialChatroomId: String,
    initialBroadcasterUserId: String,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val json = remember { Json { ignoreUnknownKeys = true } }
    val okHttp = remember { OkHttpClient() }
    val websiteApi = remember { KickWebsiteApi(okHttp, json) }
    val officialApi = remember { KickOfficialApiClient(okHttp, json) }
    val tokenStore = remember { KickTokenStore(context) }

    var channelId by remember { mutableStateOf(initialChannelId) }
    var chatroomId by remember { mutableStateOf(initialChatroomId) }
    var broadcasterUserId by remember { mutableStateOf(initialBroadcasterUserId) }
    val messages = remember { mutableStateListOf<KickChatParser.KickChatMessage>() }
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    var sendError by remember { mutableStateOf<String?>(null) }
    var loggedIn by remember { mutableStateOf(tokenStore.isLoggedIn) }
    val clientUuid = remember { UUID.randomUUID().toString() }

    val followStore = remember { KickFollowStore(context) }
    var following by remember(slug) { mutableStateOf(followStore.isFollowing(slug)) }
    var currentPlaybackUrl by remember { mutableStateOf(playbackUrl) }

    val player = remember(currentPlaybackUrl) {
        ExoPlayer.Builder(context).build().apply {
            if (currentPlaybackUrl.isNotBlank()) {
                setMediaItem(MediaItem.fromUri(currentPlaybackUrl))
                prepare()
                playWhenReady = true
            }
        }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }

    LaunchedEffect(slug) {
        runCatching {
            val channel = withContext(Dispatchers.IO) { websiteApi.getChannel(slug) }
            channelId = (channel.id ?: channel.userId)?.toString().orEmpty()
            chatroomId = channel.chatroom?.id?.toString().orEmpty()
            broadcasterUserId = (channel.userId ?: channel.id)?.toString().orEmpty()
            val freshUrl = channel.livestream?.playbackUrl ?: channel.playbackUrl
            if (!freshUrl.isNullOrBlank()) currentPlaybackUrl = freshUrl
            val recentId = channel.id?.toString()
            if (!recentId.isNullOrBlank()) {
                val recent = withContext(Dispatchers.IO) { websiteApi.getRecentMessages(recentId) }
                val converted = recent.messages.reversed().mapNotNull { it.toUiMessage() }
                messages.clear()
                messages.addAll(converted)
            }
        }
    }

    LaunchedEffect(chatroomId, channelId) {
        val room = chatroomId
        val chan = channelId
        if (room.isBlank() || chan.isBlank()) return@LaunchedEffect
        val socket = KickCentrifugoChatWebSocket(
            okHttpClient = okHttp,
            chatroomId = room,
            channelId = chan,
            fetchConnectionUrl = {
                val chanId = chan.toLongOrNull()
                if (chanId == null) null else websiteApi.fetchRealtimeConnectionUrl(chanId, clientUuid)
            },
            fetchAuthToken = { websiteApi.fetchRealtimeGuestToken(clientUuid) },
            listener = object : KickCentrifugoChatWebSocket.Listener {
                override suspend fun onChatEvent(eventName: String, channelName: String?, messageJson: String) {
                    if (!eventName.contains("ChatMessageEvent")) return
                    val parsed = runCatching {
                        KickChatParser.parseChatMessage(json.parseToJsonElement(messageJson).jsonObject)
                    }.getOrNull() ?: return
                    withContext(Dispatchers.Main) {
                        messages.add(parsed)
                        while (messages.size > 300) messages.removeAt(0)
                    }
                }
            },
        )
        val job = socket.connect(scope)
        try {
            kotlinx.coroutines.awaitCancellation()
        } finally {
            socket.disconnect(job)
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    fun send() {
        val text = input.trim()
        if (text.isEmpty()) return
        val token = tokenStore.accessToken
        val broadcaster = broadcasterUserId.toLongOrNull()
        if (token.isNullOrBlank() || broadcaster == null) {
            loggedIn = tokenStore.isLoggedIn
            sendError = "Kick login (chat:write) is required to send chat."
            return
        }
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    officialApi.postChatMessage(
                        accessToken = token,
                        request = KickOfficialPostChatMessageRequest(
                            broadcasterUserId = broadcaster,
                            content = text,
                            type = "user",
                        ),
                    )
                }
                input = ""
                sendError = null
            } catch (e: Exception) {
                sendError = e.message ?: "Failed to send chat message"
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx -> PlayerView(ctx).apply { this.player = player } },
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
        )
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                text = listOf(title.takeIf { it.isNotBlank() }, slug).filterNotNull().joinToString(" • "),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 2,
            )
            TextButton(onClick = {
                following = followStore.toggle(
                    KickFollow(slug = slug, username = slug, addedAtMs = System.currentTimeMillis())
                )
                if (following) KickLiveCheckWorker.enqueue(context)
            }) {
                Text(if (following) "● ${context.getString(R.string.kick_following)}" else context.getString(R.string.kick_follow))
            }
        }
        HorizontalDivider()
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
            items(messages, key = { it.id }) { message ->
                Text(
                    text = buildAnnotatedString {
                        val color = runCatching { Color(android.graphics.Color.parseColor(message.color ?: "")) }
                            .getOrDefault(Color(0xFF53FC18))
                        withStyle(SpanStyle(color = color, fontWeight = FontWeight.SemiBold)) {
                            append(message.senderUsername)
                        }
                        append(": ")
                        message.segments.forEach { segment ->
                            when (segment) {
                                is KickChatParser.Segment.Text -> append(segment.text)
                                is KickChatParser.Segment.Emote -> withStyle(SpanStyle(color = Color(0xFF53FC18))) {
                                    append("[${segment.name}]")
                                }
                            }
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                )
            }
        }
        HorizontalDivider()
        sendError?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
        }
        Row(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(if (loggedIn) context.getString(R.string.kick_chat_hint) else context.getString(R.string.kick_login_to_chat))
                },
                singleLine = true,
            )
            Button(onClick = { send() }, modifier = Modifier.padding(start = 8.dp)) { Text("Send") }
        }
    }
}

private fun KickMessage.toUiMessage(): KickChatParser.KickChatMessage? {
    val text = content ?: message ?: this.text ?: body ?: return null
    val msgId = id ?: return null
    return KickChatParser.KickChatMessage(
        id = msgId,
        chatroomId = chatroomId?.toString(),
        content = text,
        segments = KickChatParser.segmentize(text),
        senderId = sender?.id?.toString(),
        senderUsername = sender?.username ?: sender?.slug ?: "",
        senderSlug = sender?.slug,
        color = null,
        badgeLabels = emptyList(),
        createdAt = createdAt,
        isReply = type == "reply",
        replyToMessageId = null,
        originalSenderUsername = null,
    )
}
