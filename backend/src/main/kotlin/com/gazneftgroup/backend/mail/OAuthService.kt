package com.gazneftgroup.backend.mail

import com.gazneftgroup.backend.config.AppConfig
import org.slf4j.LoggerFactory
import org.springframework.http.MediaType
import org.springframework.stereotype.Service
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.client.RestClient
import java.net.URLEncoder

/**
 * Google + Microsoft OAuth flows for mailbox access (IMAP/SMTP via XOAUTH2).
 * Behavior mirrors the old Express handlers exactly, including the Android
 * `?platform=android` deep-link return path (`gnmail://oauth/callback`).
 */
@Service
class OAuthService(private val config: AppConfig) {

    private val log = LoggerFactory.getLogger(javaClass)
    // M-1: a stalled upstream must never hold a request thread forever.
    private val http: RestClient = RestClient.builder()
        .requestFactory(
            org.springframework.http.client.SimpleClientHttpRequestFactory().apply {
                setConnectTimeout(java.time.Duration.ofSeconds(10))
                setReadTimeout(java.time.Duration.ofSeconds(30))
            }
        )
        .build()

    private val stateRegex = Regex("^[A-Za-z0-9_-]{8,128}$")

    /**
     * True for the legacy fixed Android marker and for per-request nonces
     * the app generates (M-2 fix). Anything else falls back to the web flow.
     * The value is only ever a branch decision plus a deeplink parameter —
     * never executed — and the charset keeps it URL/HTML safe.
     */
    fun isAndroidState(state: String?): Boolean = state != null && stateRegex.matches(state)

    fun validStateOrDefault(state: String?): String =
        if (isAndroidState(state)) state!! else ANDROID_OAUTH_STATE

    companion object {
        const val ANDROID_OAUTH_STATE = "gnmail-android"
        const val ANDROID_DEEP_LINK = "gnmail://oauth/callback"
        private const val GOOGLE_AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth"
        private const val GOOGLE_TOKEN_URL = "https://oauth2.googleapis.com/token"
        private const val GOOGLE_USERINFO_URL = "https://www.googleapis.com/oauth2/v2/userinfo"
        private const val MICROSOFT_AUTH_URL = "https://login.microsoftonline.com/common/oauth2/v2.0/authorize"
        private const val MICROSOFT_TOKEN_URL = "https://login.microsoftonline.com/common/oauth2/v2.0/token"
        private const val MICROSOFT_GRAPH_ME = "https://graph.microsoft.com/v1.0/me"
    }

    // ---------------------------------------------------------------- Google

    fun googleAuthUrl(platform: String?, state: String?): Map<String, String> {
        val clientId = config.googleClientId
            ?: throw IllegalStateException("Missing Google OAuth credentials in environment variables")
        val redirectUri = "${config.appUrl}/api/auth/google/callback"
        val scope = listOf(
            "https://www.googleapis.com/auth/userinfo.email",
            "https://www.googleapis.com/auth/userinfo.profile",
            "https://mail.google.com/" // Full access for IMAP/SMTP
        ).joinToString(" ")
        val params = linkedMapOf(
            "client_id" to clientId,
            "redirect_uri" to redirectUri,
            "response_type" to "code",
            "access_type" to "offline",
            "prompt" to "consent",
            "scope" to scope
        )
        if (platform == "android") params["state"] = validStateOrDefault(state)
        return mapOf("url" to "$GOOGLE_AUTH_URL?${formEncode(params)}")
    }

    /** Exchanges the callback `code` for tokens + profile. Returns (tokens, userInfo). */
    fun exchangeGoogleCode(code: String): Pair<Map<String, Any>, Map<String, Any>> {
        val clientId = config.googleClientId
            ?: throw IllegalStateException("Missing Google OAuth credentials in environment variables")
        val form = LinkedMultiValueMap<String, String>()
        form.add("code", code)
        form.add("client_id", clientId)
        form.add("client_secret", config.googleClientSecret ?: "")
        form.add("redirect_uri", "${config.appUrl}/api/auth/google/callback")
        form.add("grant_type", "authorization_code")
        val tokens: Map<String, Any> = http.post().uri(GOOGLE_TOKEN_URL)
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(form)
            .retrieve()
            .body(Map::class.java) as Map<String, Any>

        val accessToken = tokens["access_token"] as String
        val userInfo: Map<String, Any> = http.get().uri(GOOGLE_USERINFO_URL)
            .header("Authorization", "Bearer $accessToken")
            .retrieve()
            .body(Map::class.java) as Map<String, Any>
        return tokens to userInfo
    }

    /** Best-effort refresh; returns the fresh access token or null. */
    fun refreshGoogleToken(refreshToken: String?): String? {
        if (refreshToken.isNullOrBlank()) return null
        if (config.googleClientId == null || config.googleClientSecret == null) return null
        return try {
            val form = LinkedMultiValueMap<String, String>()
            form.add("client_id", config.googleClientId)
            form.add("client_secret", config.googleClientSecret)
            form.add("refresh_token", refreshToken)
            form.add("grant_type", "refresh_token")
            val body: Map<*, *> = http.post().uri(GOOGLE_TOKEN_URL)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(Map::class.java) as Map<*, *>
            body["access_token"] as? String
        } catch (e: Exception) {
            log.warn("Failed to refresh Google token: {}", e.message)
            null
        }
    }

    // ------------------------------------------------------------- Microsoft

    fun microsoftAuthUrl(platform: String?, state: String?): Map<String, String> {
        val clientId = config.microsoftClientId
            ?: throw IllegalStateException("Missing MICROSOFT_CLIENT_ID")
        val redirectUri = "${config.appUrl}/api/auth/microsoft/callback"
        val scope = listOf(
            "openid",
            "profile",
            "email",
            "offline_access",
            "https://outlook.office.com/IMAP.AccessAsUser.All",
            "https://outlook.office.com/SMTP.Send"
        ).joinToString(" ")
        val params = linkedMapOf(
            "client_id" to clientId,
            "response_type" to "code",
            "redirect_uri" to redirectUri,
            "response_mode" to "query",
            "scope" to scope,
            "prompt" to "consent"
        )
        if (platform == "android") params["state"] = validStateOrDefault(state)
        return mapOf("url" to "$MICROSOFT_AUTH_URL?${formEncode(params)}")
    }

    fun exchangeMicrosoftCode(code: String): Pair<Map<String, Any>, Map<String, Any>> {
        val form = LinkedMultiValueMap<String, String>()
        form.add("client_id", config.microsoftClientId ?: "")
        form.add("client_secret", config.microsoftClientSecret ?: "")
        form.add("code", code)
        form.add("redirect_uri", "${config.appUrl}/api/auth/microsoft/callback")
        form.add("grant_type", "authorization_code")
        val tokens: Map<String, Any> = http.post().uri(MICROSOFT_TOKEN_URL)
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(form)
            .retrieve()
            .body(Map::class.java) as Map<String, Any>

        val accessToken = tokens["access_token"] as String
        val graph: Map<String, Any> = http.get().uri(MICROSOFT_GRAPH_ME)
            .header("Authorization", "Bearer $accessToken")
            .retrieve()
            .body(Map::class.java) as Map<String, Any>
        val userInfo = mapOf(
            "email" to ((graph["mail"] as? String) ?: (graph["userPrincipalName"] as? String ?: "")),
            "name" to (graph["displayName"] as? String ?: "")
        )
        return tokens to userInfo
    }

    fun refreshMicrosoftToken(refreshToken: String?): String? {
        if (refreshToken.isNullOrBlank()) return null
        if (config.microsoftClientId == null || config.microsoftClientSecret == null) return null
        return try {
            val form = LinkedMultiValueMap<String, String>()
            form.add("client_id", config.microsoftClientId)
            form.add("client_secret", config.microsoftClientSecret)
            form.add("refresh_token", refreshToken)
            form.add("grant_type", "refresh_token")
            val body: Map<*, *> = http.post().uri(MICROSOFT_TOKEN_URL)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(Map::class.java) as Map<*, *>
            body["access_token"] as? String
        } catch (e: Exception) {
            log.warn("Failed to refresh Microsoft token: {}", e.message)
            null
        }
    }

    // ---------------------------------------------------------------- helpers

    fun isMicrosoftHost(host: String): Boolean =
        host.contains("office365") || host.contains("outlook")

    private fun formEncode(params: Map<String, String>): String =
        params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, Charsets.UTF_8)}=${URLEncoder.encode(v, Charsets.UTF_8)}"
        }
}
