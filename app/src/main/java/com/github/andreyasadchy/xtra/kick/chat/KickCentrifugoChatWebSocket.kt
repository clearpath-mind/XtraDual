package com.github.andreyasadchy.xtra.kick.chat

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger

/**
 * Kick realtime chat over Centrifugo (replaced Pusher in Oct 2026).
 * OkHttp adaptation of Xtra-Kick's KickCentrifugoChatWebSocket: same protocol
 * (connect with guest token -> subscribe channels -> push publications,
 * "{}" ping/pong), but on OkHttp's WebSocket instead of their custom socket.
 * The handshake must carry `Origin: https://kick.com` or Kick refuses it (403).
 */
class KickCentrifugoChatWebSocket(
    private val okHttpClient: OkHttpClient,
    private val chatroomId: String,
    private val channelId: String?,
    private val publicChannelNames: List<String> = emptyList(),
    private val privateChannelNames: List<String> = emptyList(),
    private val fetchConnectionUrl: suspend () -> String?,
    private val fetchAuthToken: suspend () -> String?,
    private val listener: Listener,
) {
    companion object {
        const val DEFAULT_WS_URL = "wss://realtime.us-east-1.platform.kick.com/connection/websocket"

        fun buildChannelNames(
            chatroomId: String,
            channelId: String?,
            publicChannelNames: List<String> = emptyList(),
            privateChannelNames: List<String> = emptyList(),
        ): List<String> = buildList {
            add("chatrooms.$chatroomId.v2")
            add("chatroom_$chatroomId")
            channelId?.takeIf { it.isNotBlank() }?.let {
                add("channel.$it")
                add("channel_$it")
                add("predictions-channel-$it")
            }
            addAll(publicChannelNames)
            addAll(privateChannelNames)
        }

        fun buildPrivateChannelNames(
            accountId: String?,
            livestreamId: String?,
        ): List<String> = buildList {
            accountId?.takeIf { it.isNotBlank() }?.let {
                add("private-channelpoints-$it")
                add("private-userfeed.$it")
                add("private-$it")
            }
            livestreamId?.takeIf { it.isNotBlank() }?.let {
                add("private-livestream.$it")
            }
        }
    }

    interface Listener {
        suspend fun onConnect() {}
        suspend fun onChatEvent(eventName: String, channelName: String?, messageJson: String) {}
        suspend fun onDisconnect(message: String, fullMsg: String?) {}
    }

    private var webSocket: WebSocket? = null
    private var hasEmittedConnect = false
    private val commandId = AtomicInteger(1)
    private val channelNames = buildChannelNames(chatroomId, channelId, publicChannelNames, privateChannelNames)

    fun connect(scope: CoroutineScope): Job {
        return scope.launch(Dispatchers.IO) {
            val resolvedUrl = runCatching { fetchConnectionUrl() }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()?.takeIf { it.isNotBlank() } ?: DEFAULT_WS_URL
            val request = Request.Builder()
                .url(resolvedUrl)
                .header("Origin", "https://kick.com")
                .build()
            webSocket = okHttpClient.newWebSocket(request, SocketListener(scope))
        }
    }

    suspend fun disconnect(job: Job?) = withContext(Dispatchers.IO) {
        job?.cancel()
        webSocket?.close(1000, "")
    }

    private fun subscribeAll(socket: WebSocket) {
        channelNames.forEach { channelName ->
            val payload = JSONObject().apply {
                put("id", commandId.getAndIncrement())
                put("subscribe", JSONObject().apply { put("channel", channelName) })
            }
            socket.send(payload.toString())
        }
    }

    private suspend fun authenticate(socket: WebSocket) {
        var token = runCatching { fetchAuthToken() }
            .onFailure { if (it is CancellationException) throw it }
            .getOrNull()
        if (token.isNullOrBlank()) {
            delay(500L)
            token = runCatching { fetchAuthToken() }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
        }
        if (token.isNullOrBlank()) {
            socket.close(1008, "missing centrifugo token")
            return
        }
        val connectCmd = JSONObject().apply {
            put("id", commandId.getAndIncrement())
            put("connect", JSONObject().apply { put("token", token) })
        }
        socket.send(connectCmd.toString())
    }

    private suspend fun handleRecord(socket: WebSocket, message: String) {
        if (message == "{}") {
            socket.send("{}")
            return
        }
        runCatching {
            val root = JSONObject(message)
            if (root.has("connect")) {
                subscribeAll(socket)
                return
            }
            if (root.has("subscribe")) {
                if (!hasEmittedConnect) {
                    hasEmittedConnect = true
                    listener.onConnect()
                }
                return
            }
            val push = root.optJSONObject("push") ?: return
            val channel = push.optString("channel")
            val pubData = push.optJSONObject("pub")?.optJSONObject("data") ?: return
            val event = pubData.optString("event")
            val payload = when (val rawData = pubData.opt("data")) {
                is JSONObject -> rawData.toString()
                is String -> rawData
                null -> null
                else -> rawData.toString()
            }
            if (event.isNotBlank() && !payload.isNullOrBlank()) {
                listener.onChatEvent(event, channel.takeIf { it.isNotBlank() }, payload)
            }
        }.onFailure {
            if (it is CancellationException) throw it
        }
    }

    private inner class SocketListener(private val scope: CoroutineScope) : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            scope.launch { authenticate(webSocket) }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            scope.launch {
                for (record in text.lineSequence()) {
                    if (record.isBlank()) continue
                    handleRecord(webSocket, record.trim())
                }
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, "")
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            hasEmittedConnect = false
            scope.launch { listener.onDisconnect(reason, null) }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            hasEmittedConnect = false
            scope.launch { listener.onDisconnect(t.message.orEmpty(), null) }
        }
    }
}
