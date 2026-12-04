package com.gazneftgroup.backend.admin

import com.gazneftgroup.backend.config.AppConfig
import org.springframework.http.MediaType
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient
import java.security.SecureRandom
import java.util.Base64

/**
 * Client for OUR mail server's management API (Stalwart-compatible REST).
 * This is what makes "@gnmail.app" accounts real: creating a principal here
 * creates a private IMAP/SMTP mailbox on infrastructure we control — mail
 * never touches Google or Microsoft.
 */
@Service
class MailServerClient(private val config: AppConfig) {

    // M-1: a stalled mail server must never hold a request thread forever.
    private val http: RestClient = RestClient.builder()
        .requestFactory(
            org.springframework.http.client.SimpleClientHttpRequestFactory().apply {
                setConnectTimeout(java.time.Duration.ofSeconds(10))
                setReadTimeout(java.time.Duration.ofSeconds(30))
            }
        )
        .build()
    private val random = SecureRandom()

    val domain: String get() = config.gnmailDomain

    fun isConfigured(): Boolean =
        config.mailserverAdminUrl != null && config.mailserverAdminToken != null

    /** 24 random bytes, URL-safe — the mailbox app-password handed to the client apps. */
    fun generateMailboxPassword(): String {
        val bytes = ByteArray(24)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    /** Creates (or errors if taken) an individual mailbox principal. */
    fun createMailbox(handle: String, password: String, displayName: String?) {
        call(
            "/api/principal", "POST",
            mapOf(
                "type" to "individual",
                "name" to handle,
                "description" to (displayName ?: handle),
                "secrets" to listOf(password),
                "emails" to listOf("$handle@${config.gnmailDomain}"),
                "quota" to 1024 * 1024 * 1024 // 1 GiB starter quota
            )
        )
    }

    fun deleteMailbox(handle: String) {
        call("/api/principal/${java.net.URLEncoder.encode(handle, Charsets.UTF_8)}", "DELETE", null)
    }

    private fun call(path: String, method: String, body: Any?) {
        val base = config.mailserverAdminUrl
            ?: throw IllegalStateException("Mail server not configured (MAILSERVER_ADMIN_URL / MAILSERVER_ADMIN_TOKEN)")
        val token = config.mailserverAdminToken
            ?: throw IllegalStateException("Mail server not configured (MAILSERVER_ADMIN_URL / MAILSERVER_ADMIN_TOKEN)")
        val request = http.method(org.springframework.http.HttpMethod.valueOf(method))
            .uri("$base$path")
            .header("Authorization", "Bearer $token")
            .contentType(MediaType.APPLICATION_JSON)
        if (body != null) request.body(body)
        val status = request.retrieve().toBodilessEntity().statusCode.value()
        if (status !in 200..299) {
            throw IllegalStateException("Mail server $method $path failed: $status")
        }
    }
}
