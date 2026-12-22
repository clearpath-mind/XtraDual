package com.github.andreyasadchy.xtra.kick.auth

import com.github.andreyasadchy.xtra.BuildConfig
import com.github.andreyasadchy.xtra.kick.model.auth.KickBackendExchangeRequest
import com.github.andreyasadchy.xtra.kick.model.auth.KickBackendIntrospectRequest
import com.github.andreyasadchy.xtra.kick.model.auth.KickBackendRefreshRequest
import com.github.andreyasadchy.xtra.kick.model.auth.KickBackendRevokeRequest
import com.github.andreyasadchy.xtra.kick.model.auth.KickOAuthTokenResponse
import com.github.andreyasadchy.xtra.kick.model.auth.KickTokenIntrospectResponse
import com.github.andreyasadchy.xtra.kick.model.auth.KickUsersResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Slim OkHttp port of Xtra-Kick's AuthRepository Kick paths.
 * Token exchange/refresh/revoke/introspect go through the OAuth backend
 * (client_secret lives there, never in this app); requests are HMAC-signed
 * with the build-time backend secret when configured.
 */
class KickAuthRepository(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) {
    private val authClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .writeTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .callTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
    }

    suspend fun exchangeCode(
        backendBaseUrl: String,
        request: KickBackendExchangeRequest,
    ): KickOAuthTokenResponse = backendPost(backendBaseUrl, "exchange", json.encodeToString(request))

    suspend fun refreshToken(
        backendBaseUrl: String,
        request: KickBackendRefreshRequest,
    ): KickOAuthTokenResponse = backendPost(backendBaseUrl, "refresh", json.encodeToString(request))

    suspend fun revokeToken(
        backendBaseUrl: String,
        request: KickBackendRevokeRequest,
    ) {
        backendPostRaw(backendBaseUrl, "revoke", json.encodeToString(request))
    }

    suspend fun introspectToken(
        backendBaseUrl: String,
        token: String,
    ): KickTokenIntrospectResponse =
        backendPost(backendBaseUrl, "introspect", json.encodeToString(KickBackendIntrospectRequest(token)))

    suspend fun getCurrentUser(accessToken: String): KickUsersResponse = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.kick.com/public/v1/users")
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")
            .build()
        authClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("Kick getCurrentUser failed (${response.code})")
            json.decodeFromString(body)
        }
    }

    private suspend inline fun <reified T> backendPost(
        backendBaseUrl: String,
        path: String,
        body: String,
    ): T = withContext(Dispatchers.IO) {
        val raw = backendPostRaw(backendBaseUrl, path, body)
        json.decodeFromString<T>(raw)
    }

    private suspend fun backendPostRaw(
        backendBaseUrl: String,
        path: String,
        body: String,
    ): String = withContext(Dispatchers.IO) {
        val url = buildBackendUrl(backendBaseUrl, path)
        val headers = BackendRequestSigner.sign(
            secret = BuildConfig.KICK_OAUTH_BACKEND_HMAC_SECRET,
            method = "POST",
            url = url,
            body = body.toByteArray(),
        )
        val request = Request.Builder()
            .url(url)
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .header("Content-Type", "application/json")
            .post(body.toRequestBody("application/json".toMediaTypeOrNull()))
            .build()
        authClient.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                // Body kept in the exception so callers can tell a real OAuth
                // rejection (invalid_grant) from backend/signature failures.
                // It must never contain request tokens (backend errors don't echo them).
                throw IOException("Kick OAuth backend $path failed (${response.code}): ${text.take(300)}")
            }
            text
        }
    }

    private fun buildBackendUrl(baseUrl: String, path: String): String {
        val sanitized = baseUrl.trim().trimEnd('/')
        val parsed = sanitized.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Kick OAuth backend URL is invalid")
        if (!parsed.isHttps && !BuildConfig.DEBUG) {
            throw IllegalArgumentException("Kick OAuth backend URL must use HTTPS")
        }
        return parsed.newBuilder()
            .addPathSegment("v1")
            .addPathSegment("kick")
            .addPathSegment("oauth")
            .addPathSegment(path)
            .build()
            .toString()
    }

    private companion object {
        const val TIMEOUT_MS = 15_000L
    }
}
