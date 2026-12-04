package com.gazneftgroup.mail.data.account

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * In-app OAuth result, from `gnmail://oauth/callback?provider=…&payload=…`.
 * Google tokens carry `expiry_date` (epoch millis); Microsoft carries
 * `expires_in` (seconds) — both normalised to epoch millis.
 */
data class OAuthResult(
    val provider: String,          // "google" | "microsoft"
    val email: String,
    val displayName: String,
    val accessToken: String,
    val refreshToken: String?,
    /** Epoch millis when the access token expires, or null when unknown. */
    val expiryDate: Long?,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(provider: String?, payload: String?): OAuthResult? {
            if (provider != "google" && provider != "microsoft") return null
            if (payload.isNullOrBlank()) return null
            return runCatching {
                val decoded = json.decodeFromString<OAuthPayloadDto>(payload)
                val email = decoded.userInfo.email.trim()
                if (email.isEmpty()) return null
                val accessToken = decoded.tokens.accessToken.orEmpty()
                if (accessToken.isEmpty()) return null
                val expiry = decoded.tokens.expiryDate
                    ?: decoded.tokens.expiresIn?.let { System.currentTimeMillis() + it * 1000 }
                OAuthResult(
                    provider = provider,
                    email = email,
                    displayName = decoded.userInfo.resolvedName.orEmpty(),
                    accessToken = accessToken,
                    refreshToken = decoded.tokens.refreshToken,
                    expiryDate = expiry,
                )
            }.getOrNull()
        }
    }
}

@Serializable
private data class OAuthPayloadDto(
    val tokens: OAuthTokensDto,
    val userInfo: OAuthUserInfoDto,
)

@Serializable
private data class OAuthTokensDto(
    val access_token: String? = null,
    val refresh_token: String? = null,
    val expiry_date: Long? = null,
    val expires_in: Long? = null,
) {
    val accessToken: String? get() = access_token
    val refreshToken: String? get() = refresh_token
    val expiryDate: Long? get() = expiry_date
    val expiresIn: Long? get() = expires_in
}

@Serializable
private data class OAuthUserInfoDto(
    val email: String = "",
    val name: String? = null,
    val displayName: String? = null,
) {
    val resolvedName: String? get() = name ?: displayName
}
