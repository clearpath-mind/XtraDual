package com.github.andreyasadchy.xtra.kick.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.github.andreyasadchy.xtra.R
import com.github.andreyasadchy.xtra.kick.api.KickWebsiteApi
import com.github.andreyasadchy.xtra.kick.auth.KickOAuthConfig
import com.github.andreyasadchy.xtra.kick.auth.KickTokenStore
import com.github.andreyasadchy.xtra.kick.follows.KickFollowStore
import com.github.andreyasadchy.xtra.kick.follows.KickLiveCheckWorker
import com.github.andreyasadchy.xtra.kick.model.KickLivestream
import com.github.andreyasadchy.xtra.kick.model.KickSearchChannel
import com.github.andreyasadchy.xtra.kick.model.KickSubcategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

private val KickGreen = Color(0xFF53FC18)

/**
 * Kick browse section (mobile v1): live streams, categories, website search,
 * and tap-through to the Kick player. Twitch UI is untouched; this activity
 * is opened from the bottom navigation "Kick" item in MainActivity.
 */
class KickActivity : ComponentActivity() {
    private var authRefresh by mutableStateOf(0)

    override fun onResume() {
        super.onResume()
        authRefresh++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val loginLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            authRefresh++
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    KickHomeScreen(
                        authRefresh = authRefresh,
                        onLoginClick = { loginLauncher.launch(Intent(this, KickLoginActivity::class.java)) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KickHomeScreen(authRefresh: Int, onLoginClick: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val api = remember { KickWebsiteApi(OkHttpClient(), Json { ignoreUnknownKeys = true }) }
    val tokenStore = remember { KickTokenStore(context) }

    var streams by remember { mutableStateOf<List<KickLivestream>>(emptyList()) }
    var categories by remember { mutableStateOf<List<KickSubcategory>>(emptyList()) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var searchChannels by remember { mutableStateOf<List<KickSearchChannel>?>(null) }
    var openingSlug by remember { mutableStateOf<String?>(null) }

    val loggedIn = remember(authRefresh) { tokenStore.isLoggedIn }
    val followStore = remember { KickFollowStore(context) }
    val follows by remember(authRefresh) { mutableStateOf(followStore.getAll()) }

    LaunchedEffect(Unit) {
        KickLiveCheckWorker.enqueue(context)
        runCatching { withContext(Dispatchers.IO) { api.getSubcategories(1, 20).data } }
            .onSuccess { categories = it }
    }
    LaunchedEffect(selectedCategory) {
        loading = true
        error = null
        try {
            val result = withContext(Dispatchers.IO) {
                api.getLivestreams(page = 1, limit = 24, subcategory = selectedCategory).data
            }
            streams = result
        } catch (e: Exception) {
            error = e.message ?: "Failed to load Kick streams"
        }
        loading = false
    }

    fun submitSearch() {
        val q = query.trim()
        if (q.length < 3) {
            error = "Kick search needs at least 3 characters"
            return
        }
        scope.launch {
            loading = true
            error = null
            try {
                searchChannels = withContext(Dispatchers.IO) { api.searchWebsite(q).channels }
            } catch (e: Exception) {
                error = e.message ?: "Kick search failed"
            }
            loading = false
        }
    }

    fun openChannel(slug: String) {
        if (openingSlug != null) return
        openingSlug = slug
        scope.launch {
            try {
                val channel = withContext(Dispatchers.IO) { api.getChannel(slug) }
                val url = channel.livestream?.playbackUrl ?: channel.playbackUrl
                if (url.isNullOrBlank() || channel.livestream == null) {
                    Toast.makeText(context, "This Kick channel is not live", Toast.LENGTH_SHORT).show()
                } else {
                    val intent = Intent(context, KickPlayerActivity::class.java).apply {
                        putExtra(KickPlayerActivity.EXTRA_SLUG, channel.slug ?: slug)
                        putExtra(KickPlayerActivity.EXTRA_TITLE, channel.livestream?.title.orEmpty())
                        putExtra(KickPlayerActivity.EXTRA_PLAYBACK_URL, url)
                        putExtra(KickPlayerActivity.EXTRA_CHANNEL_ID, (channel.id ?: channel.userId)?.toString().orEmpty())
                        putExtra(KickPlayerActivity.EXTRA_CHATROOM_ID, channel.chatroom?.id?.toString().orEmpty())
                        putExtra(KickPlayerActivity.EXTRA_BROADCASTER_USER_ID, (channel.userId ?: channel.id)?.toString().orEmpty())
                    }
                    context.startActivity(intent)
                }
            } catch (e: Exception) {
                Toast.makeText(context, e.message ?: "Failed to open Kick channel", Toast.LENGTH_LONG).show()
            }
            openingSlug = null
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Kick", style = MaterialTheme.typography.headlineSmall, color = KickGreen, fontWeight = FontWeight.Bold)
            // Escape hatch in Kick mode: same Accounts sheet used on Twitch
            // (platform selector lives there). No-op inside the standalone activity.
            IconButton(onClick = {
                (context as? com.github.andreyasadchy.xtra.ui.main.MainActivity)?.onAccountClicked()
            }) {
                Icon(
                    painter = painterResource(R.drawable.baseline_person_black_24),
                    contentDescription = context.getString(R.string.tv_accounts_title),
                )
            }
            Spacer(Modifier.weight(1f))
            if (loggedIn) {
                TextButton(onClick = {
                    tokenStore.clear()
                    Toast.makeText(context, "Logged out of Kick", Toast.LENGTH_SHORT).show()
                }) { Text(context.getString(R.string.kick_logout)) }
            } else {
                TextButton(onClick = {
                    if (KickOAuthConfig.isLoginConfigured) onLoginClick()
                    else Toast.makeText(context, R.string.kick_login_not_configured, Toast.LENGTH_LONG).show()
                }) { Text(context.getString(R.string.kick_login)) }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text(context.getString(R.string.kick_search_hint)) },
            singleLine = true,
        )
        Spacer(Modifier.padding(4.dp))
        Button(onClick = { submitSearch() }, modifier = Modifier.padding(horizontal = 16.dp)) {
            Text("Search")
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                TextButton(onClick = { selectedCategory = null; searchChannels = null }) {
                    Text(if (selectedCategory == null) "All ●" else "All")
                }
            }
            items(categories, key = { it.id?.toString() ?: it.slug.orEmpty() }) { category ->
                val label = category.name ?: category.slug.orEmpty()
                TextButton(onClick = {
                    selectedCategory = category.slug ?: category.name
                    searchChannels = null
                }) {
                    Text(if (selectedCategory == label || selectedCategory == category.slug) "$label ●" else label)
                }
            }
        }

        if (follows.isNotEmpty()) {
            Text(
                context.getString(R.string.kick_following),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(start = 16.dp, top = 4.dp),
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(follows, key = { it.slug }) { follow ->
                    TextButton(onClick = { openChannel(follow.slug) }) {
                        Text("● ${follow.username ?: follow.slug}", color = KickGreen)
                    }
                }
            }
        }

        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp)) }

        Box(modifier = Modifier.fillMaxSize()) {
            when {
                loading && streams.isEmpty() && searchChannels == null -> CircularProgressIndicator(Modifier.padding(24.dp))
                searchChannels != null -> {
                    val channels = searchChannels.orEmpty()
                    if (channels.isEmpty()) {
                        Text("No Kick channels found.", modifier = Modifier.padding(16.dp))
                    } else {
                        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(channels, key = { it.slug.orEmpty() + (it.id?.toString() ?: "") }) { channel ->
                                val slug = channel.slug
                                Card(modifier = Modifier.fillMaxWidth().clickable(enabled = !slug.isNullOrBlank()) { slug?.let { openChannel(it) } }) {
                                    Column(Modifier.padding(12.dp)) {
                                        Text(channel.user?.username ?: slug.orEmpty(), fontWeight = FontWeight.Bold)
                                        Text(
                                            "${channel.followersCount ?: 0} followers" + if (channel.isLive == true) " • LIVE" else "",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                streams.isEmpty() -> Text(context.getString(R.string.kick_no_streams), modifier = Modifier.padding(16.dp))
                else -> {
                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(streams, key = { (it.channel?.slug ?: it.channelId?.toString() ?: it.id?.toString()).orEmpty() }) { stream ->
                            KickStreamCard(stream) {
                                (stream.channel?.slug ?: stream.channelId?.toString())?.let { openChannel(it) }
                            }
                        }
                    }
                }
            }
            if (openingSlug != null) {
                CircularProgressIndicator(modifier = Modifier.padding(24.dp))
            }
        }
    }
}

@Composable
private fun KickStreamCard(stream: KickLivestream, onClick: () -> Unit) {
    val channelName = stream.channel?.user?.username ?: stream.channel?.slug ?: stream.channelId?.toString().orEmpty()
    Card(modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Column {
            stream.thumbnail?.imageUrl?.takeIf { it.isNotBlank() }?.let { thumb ->
                AsyncImage(
                    model = thumb,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)),
                )
            }
            Column(Modifier.padding(12.dp)) {
                Text(stream.title.orEmpty(), fontWeight = FontWeight.SemiBold, maxLines = 2)
                Text(channelName, style = MaterialTheme.typography.bodyMedium)
                Text(
                    listOfNotNull(
                        stream.viewerCount?.let { "$it viewers" },
                        stream.categories?.firstOrNull()?.name,
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
