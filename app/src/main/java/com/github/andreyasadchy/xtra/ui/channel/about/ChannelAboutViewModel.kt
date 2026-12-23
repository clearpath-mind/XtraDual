package com.github.andreyasadchy.xtra.ui.channel.about

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.andreyasadchy.xtra.XtraApp
import com.github.andreyasadchy.xtra.model.ui.ChannelPanel
import com.github.andreyasadchy.xtra.kick.PlatformMode
import com.github.andreyasadchy.xtra.kick.api.KickWebsiteApi
import com.github.andreyasadchy.xtra.repository.GraphQLRepository
import com.github.andreyasadchy.xtra.util.C
import com.github.andreyasadchy.xtra.util.prefs
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class ChannelAboutViewModel(
    private val applicationContext: android.content.Context,
    private val graphQLRepository: GraphQLRepository,
) : ViewModel() {

    private val kickMode: Boolean
        get() = PlatformMode.fromPref(applicationContext.prefs().getString(C.UI_PLATFORM_MODE, null)) == PlatformMode.KICK

    val integrity = MutableSharedFlow<String?>()

    val description = MutableStateFlow<String?>(null)
    val socialMedias = MutableStateFlow<List<Pair<String?, String?>>?>(null)
    val team = MutableStateFlow<Pair<String?, String?>?>(null)
    val originalName = MutableStateFlow<String?>(null)
    val panels = MutableStateFlow<List<ChannelPanel>?>(null)

    private var isLoading = false

    fun loadAbout(channelId: String?, channelLogin: String?, networkLibrary: String?, gqlHeaders: Map<String, String>, enableIntegrity: Boolean) {
        if ((description.value == null || team.value == null || socialMedias.value == null || panels.value == null) && !isLoading) {
            isLoading = true
            viewModelScope.launch {
                if (kickMode) {
                    val slug = channelLogin?.takeIf { it.isNotBlank() } ?: channelId
                    if (!slug.isNullOrBlank()) {
                        val api = KickWebsiteApi(OkHttpClient(), Json { ignoreUnknownKeys = true })
                        runCatching { api.getChannel(slug) }.getOrNull()?.let { channel ->
                            description.value = channel.user?.bio
                            socialMedias.value = runCatching { api.getChannelLinks(slug) }.getOrNull()
                                ?.map { it.title to it.link }
                            team.value = null to null
                            originalName.value = null
                            panels.value = null
                        }
                    }
                    isLoading = false
                    return@launch
                }
                try {
                    val response = graphQLRepository.loadQueryUserAbout(networkLibrary, gqlHeaders, channelId, channelLogin.takeIf { channelId.isNullOrBlank() })
                    if (enableIntegrity) {
                        response.errors?.find { it.message == C.FAILED_INTEGRITY_CHECK }?.let {
                            integrity.emit("refresh")
                            isLoading = false
                            return@launch
                        }
                    }
                    response.data!!.user?.let { user ->
                        description.value = user.description
                        socialMedias.value = user.channel?.socialMedias?.map {
                            it.title to it.url
                        }
                        team.value = user.primaryTeam?.name to user.primaryTeam?.displayName
                        originalName.value = user.subscriptionProducts?.find { it?.tier == "1000" }?.name?.takeIf { it != channelLogin }
                        panels.value = user.panels?.mapNotNull { item ->
                            item?.onDefaultPanel?.let {
                                ChannelPanel(
                                    title = it.title,
                                    imageUrl = it.imageURL,
                                    linkUrl = it.linkURL,
                                    description = it.description,
                                )
                            }
                        }
                    }
                } catch (e: Exception) {

                }
                isLoading = false
            }
        }
    }

    companion object {
        val ChannelAboutViewModelFactory = viewModelFactory {
            initializer {
                val application = (this[APPLICATION_KEY] as XtraApp)
                val xtraModule = application.xtraModule
                ChannelAboutViewModel(application.applicationContext, xtraModule.graphQLRepository)
            }
        }
    }
}