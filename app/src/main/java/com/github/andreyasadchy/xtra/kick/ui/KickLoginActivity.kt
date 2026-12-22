package com.github.andreyasadchy.xtra.kick.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.github.andreyasadchy.xtra.R
import com.github.andreyasadchy.xtra.kick.auth.KickAuthRepository
import com.github.andreyasadchy.xtra.kick.auth.KickOAuthConfig
import com.github.andreyasadchy.xtra.kick.auth.KickPkceHelper
import com.github.andreyasadchy.xtra.kick.auth.KickTokenStore
import com.github.andreyasadchy.xtra.kick.model.auth.KickBackendExchangeRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/**
 * Kick OAuth 2.1 + PKCE login (slim port of Xtra-Kick's LoginActivity).
 * Loads id.kick.com authorize URL in a WebView restricted to kick.com hosts
 * and intercepts the https://localhost/callback redirect. The authorization
 * code is exchanged through the OAuth backend (client_secret stays there);
 * resulting tokens are stored encrypted via KickTokenStore.
 */
class KickLoginActivity : ComponentActivity() {
    private val json = Json { ignoreUnknownKeys = true }
    private val authRepository by lazy { KickAuthRepository(OkHttpClient(), json) }
    private val oauthPrefs by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!KickOAuthConfig.isLoginConfigured) {
            showMessage(getString(R.string.kick_login_not_configured))
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        val callback = intent.data
        if (intent.action == android.content.Intent.ACTION_VIEW && callback != null && isKickCallback(callback)) {
            showMessage("Logging in…")
            handleCallback(callback)
            return
        }

        val clientId = KickOAuthConfig.clientId.orEmpty()
        val redirectUri = KickOAuthConfig.redirectUri
        val scopes = KickOAuthConfig.normalizeScopes(KickOAuthConfig.DEFAULT_SCOPES)
        val verifier = KickPkceHelper.generateCodeVerifier()
        val state = KickPkceHelper.generateState()
        oauthPrefs.edit()
            .putString(KEY_VERIFIER, verifier)
            .putString(KEY_STATE, state)
            .putString(KEY_SCOPES, scopes)
            .apply()

        val authorizeUrl = KickPkceHelper.buildAuthorizeUrl(
            clientId = clientId,
            redirectUri = redirectUri,
            scopes = scopes,
            state = state,
            codeChallenge = KickPkceHelper.codeChallenge(verifier),
        )

        val webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val url = request?.url ?: return false
                    if (isKickCallback(url) || url.toString().startsWith(redirectUri)) {
                        handleCallback(url)
                        return true
                    }
                    return !isAllowedHost(url.host)
                }

                @Deprecated("Deprecated in API level 24")
                override fun shouldOverrideUrlLoading(view: WebView?, urlString: String?): Boolean {
                    if (urlString.isNullOrBlank()) return false
                    val url = Uri.parse(urlString)
                    if (isKickCallback(url) || urlString.startsWith(redirectUri)) {
                        handleCallback(url)
                        return true
                    }
                    return !isAllowedHost(url.host)
                }
            }
            loadUrl(authorizeUrl)
        }
        setContentView(webView)
    }

    private fun isAllowedHost(host: String?): Boolean =
        host == "kick.com" || host == "www.kick.com" || host == "id.kick.com" ||
            host == "web.kick.com" || host == "static.kick.com" || host == "files.kick.com"

    private fun isKickCallback(uri: Uri): Boolean =
        uri.scheme.equals("https", ignoreCase = true) &&
            (uri.host == "localhost" || uri.host == "127.0.0.1") &&
            uri.path?.startsWith("/callback") == true

    private fun handleCallback(callback: Uri) {
        val error = callback.getQueryParameter("error")
        val code = callback.getQueryParameter("code")
        val state = callback.getQueryParameter("state")
        val expectedState = oauthPrefs.getString(KEY_STATE, null)
        val verifier = oauthPrefs.getString(KEY_VERIFIER, null)
        val redirectUri = KickOAuthConfig.redirectUri
        val backend = KickOAuthConfig.backendBaseUrl

        if (!error.isNullOrBlank() || code.isNullOrBlank() || state.isNullOrBlank() ||
            verifier.isNullOrBlank() || backend.isNullOrBlank() || state != expectedState
        ) {
            Toast.makeText(this, error?.takeIf { it.isNotBlank() } ?: "Kick login failed", Toast.LENGTH_SHORT).show()
            setResult(RESULT_CANCELED)
            finish()
            return
        }

        lifecycleScope.launch {
            try {
                val tokens = withContext(Dispatchers.IO) {
                    authRepository.exchangeCode(
                        backendBaseUrl = backend,
                        request = KickBackendExchangeRequest(
                            code = code,
                            codeVerifier = verifier,
                            redirectUri = redirectUri,
                        ),
                    )
                }
                val access = tokens.accessToken
                if (access.isNullOrBlank()) throw IllegalStateException("Empty access token from Kick backend")
                KickTokenStore(this@KickLoginActivity).apply {
                    accessToken = access
                    refreshToken = tokens.refreshToken
                    tokenType = tokens.tokenType
                    scopes = tokens.scope ?: oauthPrefs.getString(KEY_SCOPES, null)
                    expiresAtMs = System.currentTimeMillis() + (tokens.expiresIn ?: 7200L) * 1000L
                }
                // Best-effort identity for the Accounts sheet Kick card; a
                // failure here must not fail an otherwise successful login.
                runCatching {
                    val me = withContext(Dispatchers.IO) { authRepository.getCurrentUser(access) }
                    val user = me.data.firstOrNull()
                    if (user != null) {
                        KickTokenStore(this@KickLoginActivity).apply {
                            username = user.name
                            channelSlug = user.channelSlug
                            profilePicture = user.profilePicture
                        }
                    }
                }
                oauthPrefs.edit().remove(KEY_VERIFIER).remove(KEY_STATE).apply()
                setResult(RESULT_OK)
            } catch (e: Exception) {
                Toast.makeText(this@KickLoginActivity, e.message ?: "Kick login failed", Toast.LENGTH_LONG).show()
                setResult(RESULT_CANCELED)
            }
            finish()
        }
    }

    private fun showMessage(text: String) {
        val view = TextView(this).apply {
            this.text = text
            setPadding(48, 48, 48, 48)
            textSize = 16f
        }
        setContentView(view)
    }

    private companion object {
        const val PREFS = "kick_oauth"
        const val KEY_VERIFIER = "pkce_verifier"
        const val KEY_STATE = "oauth_state"
        const val KEY_SCOPES = "scopes"
    }
}
