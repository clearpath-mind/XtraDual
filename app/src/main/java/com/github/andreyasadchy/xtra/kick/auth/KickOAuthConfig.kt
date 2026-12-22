package com.github.andreyasadchy.xtra.kick.auth

import android.net.Uri
import com.github.andreyasadchy.xtra.BuildConfig

/**
 * Build-time Kick OAuth configuration (slim port of Xtra-Kick's KickOAuthConfig).
 * Values come from BuildConfig (see app/build.gradle.kts / .env.example);
 * empty client id means Kick login is not configured in this build.
 */
object KickOAuthConfig {
    private val WHITESPACE_REGEX = Regex("\\s+")

    const val DEFAULT_REDIRECT_URI = "https://localhost/callback"
    const val DEFAULT_SCOPES = "user:read chat:write events:subscribe"
    private val REQUIRED_SCOPES = setOf("user:read", "chat:write")

    val clientId: String?
        get() = BuildConfig.KICK_CLIENT_ID.takeIf { it.isNotBlank() }

    val backendBaseUrl: String?
        get() = BuildConfig.KICK_OAUTH_BACKEND_BASE_URL.takeIf { it.isNotBlank() }

    val isLoginConfigured: Boolean
        get() = !clientId.isNullOrBlank() && !backendBaseUrl.isNullOrBlank()

    val redirectUri: String
        get() = DEFAULT_REDIRECT_URI.takeIf(::isHttpsRedirect) ?: DEFAULT_REDIRECT_URI

    fun hasRequiredScopes(scopes: String?): Boolean {
        val parsed = parseScopes(scopes)
        return REQUIRED_SCOPES.all { parsed.contains(it) }
    }

    fun normalizeScopes(scopes: String?): String {
        val ordered = linkedSetOf<String>()
        REQUIRED_SCOPES.forEach { ordered.add(it) }
        parseScopes(scopes).forEach { ordered.add(it) }
        return ordered.joinToString(" ")
    }

    private fun parseScopes(scopes: String?): Set<String> {
        return scopes
            ?.trim()
            ?.split(WHITESPACE_REGEX)
            ?.mapNotNull { it.trim().takeIf(String::isNotBlank) }
            ?.toSet()
            ?: emptySet()
    }

    private fun isHttpsRedirect(uri: String): Boolean {
        return runCatching { Uri.parse(uri) }
            .getOrNull()
            ?.let { parsed -> parsed.scheme.equals("https", true) && !parsed.host.isNullOrBlank() }
            ?: false
    }
}
