package com.gazneftgroup.backend.config

import org.springframework.stereotype.Component

/**
 * Central, environment-driven configuration. Mirrors the `process.env` reads
 * of the old Node backend one-to-one, so the same `.env` keys keep working.
 *
 * Nothing here is secret-safe to log: callers must only ever expose the
 * boolean "is configured" probes, never these values.
 */
@Component
class AppConfig {
    /** Public base URL of this service, used for OAuth redirect URIs. */
    val appUrl: String = getenv("APP_URL", "http://localhost:8080").trimEnd('/')

    val googleClientId: String? = getenvOrNull("GOOGLE_CLIENT_ID")
    val googleClientSecret: String? = getenvOrNull("GOOGLE_CLIENT_SECRET")
    val microsoftClientId: String? = getenvOrNull("MICROSOFT_CLIENT_ID")
    val microsoftClientSecret: String? = getenvOrNull("MICROSOFT_CLIENT_SECRET")

    /** Meta Model API key — primary AI provider for /api/ai/assist. */
    val modelApiKey: String? = getenvOrNull("MODEL_API_KEY")
    /** Standard-mode Muse model only; never a -contributor model (trains on data). */
    val museModel: String = getenv("MUSE_MODEL", "muse-spark-1.3")
    /** Gemini key — fallback AI provider when MODEL_API_KEY is unset. */
    val geminiApiKey: String? = getenvOrNull("GEMINI_API_KEY")

    /** Comma-separated origins allowed to call the admin API (CORS). */
    val adminWebOrigins: List<String> =
        getenv("ADMIN_WEB_ORIGINS", "http://localhost:5173").split(",").map { it.trim() }

    /** Comma-separated web origins allowed to call the mail API (CORS). */
    val webOrigins: List<String> =
        getenv("WEB_ORIGINS", "http://localhost:5173").split(",").map { it.trim() }

    val firestoreDatabaseId: String =
        getenv("FIRESTORE_DATABASE_ID", "ai-studio-8d1e68ad-6f15-40e6-9245-d509752bfc2d")
    val firebaseServiceAccountJson: String? = getenvOrNull("FIREBASE_SERVICE_ACCOUNT_JSON")

    // Our own mail server (Stalwart-compatible) for @gnmail provisionning.
    val mailserverAdminUrl: String? = getenvOrNull("MAILSERVER_ADMIN_URL")?.trimEnd('/')
    val mailserverAdminToken: String? = getenvOrNull("MAILSERVER_ADMIN_TOKEN")
    val gnmailDomain: String = getenv("GNMAIL_DOMAIN", "gnmail.app")
    val gnmailImapHost: String = getenv("GNMAIL_IMAP_HOST", "imap.$gnmailDomain")
    val gnmailImapPort: Int = getenv("GNMAIL_IMAP_PORT", "993").toIntOrNull() ?: 993
    val gnmailSmtpHost: String = getenv("GNMAIL_SMTP_HOST", "smtp.$gnmailDomain")
    val gnmailSmtpPort: Int = getenv("GNMAIL_SMTP_PORT", "465").toIntOrNull() ?: 465

    val googleConfigured: Boolean get() = googleClientId != null && googleClientSecret != null
    val microsoftConfigured: Boolean get() = microsoftClientId != null && microsoftClientSecret != null

    private fun getenv(name: String, default: String): String =
        System.getenv(name)?.takeIf { it.isNotBlank() } ?: default

    private fun getenvOrNull(name: String): String? =
        System.getenv(name)?.takeIf { it.isNotBlank() }
}
