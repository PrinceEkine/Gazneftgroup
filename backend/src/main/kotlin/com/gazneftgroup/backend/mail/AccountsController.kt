package com.gazneftgroup.backend.mail

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.databind.ObjectMapper
import com.gazneftgroup.backend.config.AppConfig
import com.gazneftgroup.backend.config.AuthAttributes
import com.gazneftgroup.backend.config.FirebaseProvider
import com.gazneftgroup.backend.config.PublicEndpoint
import com.gazneftgroup.backend.config.UserEndpoint
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestAttribute
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.net.URLEncoder

@JsonIgnoreProperties(ignoreUnknown = true)
data class NewAccountRequest(
    val email: String? = null,
    val label: String? = null,
    val provider: String? = null,
    val imapHost: String? = null,
    val imapPort: Int? = null,
    val smtpHost: String? = null,
    val smtpPort: Int? = null,
    val password: String? = null,
    val color: String? = null
)

/**
 * Linking and unlinking mailboxes. The only place mailbox secrets enter the
 * system: manual accounts arrive here once over TLS and are encrypted into
 * the vault; OAuth tokens never leave the server at all.
 *
 * OAuth is three steps: (1) the signed-in user gets a URL with a single-use
 * state bound to their uid; (2) the provider's callback exchanges the code
 * and parks the tokens, encrypted, under a claim code; (3) the same user
 * redeems the claim code with their ID token. Step 3 is what defeats
 * "complete my flow for me" attacks.
 */
@UserEndpoint
@RestController
@RequestMapping("/api")
class AccountsController(
    private val config: AppConfig,
    private val oauth: OAuthService,
    private val states: OAuthStateService,
    private val vault: CredentialVault,
    private val mail: MailService,
    private val firebase: FirebaseProvider,
    private val json: ObjectMapper,
    private val limiter: com.gazneftgroup.backend.config.UserRateLimiter
) {
    private val log = LoggerFactory.getLogger(javaClass)

    companion object {
        private val PROVIDERS = setOf("gmail", "outlook", "yahoo", "icloud", "custom")
        private val COLOR = Regex("^#[0-9A-Fa-f]{6}$")
        private const val MAX_ACCOUNTS = 20
    }

    // ----------------------------------------------------------------- status

    /** Which one-tap providers the server is configured for. Booleans only. */
    @PublicEndpoint
    @GetMapping("/auth/status")
    fun authStatus(): Map<String, Boolean> = mapOf(
        "google" to config.googleConfigured,
        "microsoft" to config.microsoftConfigured
    )

    // ------------------------------------------------------------- OAuth URL

    /**
     * Authorization URL for a signed-in user. `platform=android` returns to
     * the app's deep link; anything else returns to the web popup, which
     * reports only to the exact web origin that asked.
     */
    @GetMapping("/auth/{provider}/url")
    fun authUrl(
        @PathVariable provider: String,
        @RequestParam(required = false) platform: String?,
        @RequestAttribute(AuthAttributes.USER_UID) uid: String,
        request: HttpServletRequest
    ): ResponseEntity<Any> {
        if (provider != "google" && provider != "microsoft") {
            return ResponseEntity.status(404).body(mapOf("error" to "Unknown provider"))
        }
        return try {
            val isAndroid = platform == "android"
            val origin = request.getHeader("Origin")?.takeIf { it in config.webOrigins }
            val state = states.issue(
                OAuthAttempt(
                    uid = uid,
                    provider = provider,
                    platform = if (isAndroid) "android" else "web",
                    webOrigin = if (isAndroid) null else (origin ?: config.webOrigins.first())
                )
            )
            val url = if (provider == "google") oauth.googleAuthUrl(state) else oauth.microsoftAuthUrl(state)
            ResponseEntity.ok(url)
        } catch (e: IllegalStateException) {
            ResponseEntity.internalServerError().body(mapOf("error" to (e.message ?: "OAuth is not configured")))
        }
    }

    // -------------------------------------------------------- OAuth callback

    /**
     * The provider redirects the user's browser here. Public by necessity (no
     * Firebase token on a redirect) — the single-use `state` is what proves
     * which user started the flow. Tokens are stored server-side; the page
     * only reports the new account id back.
     */
    @PublicEndpoint
    @GetMapping("/auth/{provider}/callback", produces = [MediaType.TEXT_HTML_VALUE])
    fun authCallback(
        @PathVariable provider: String,
        @RequestParam(required = false) code: String?,
        @RequestParam(required = false) state: String?,
        @RequestParam(required = false) error: String?
    ): ResponseEntity<String> {
        if (provider != "google" && provider != "microsoft") return html(errorPage(null, "Unknown provider"))
        val attempt = try {
            states.consume(state, provider)
        } catch (e: Exception) {
            log.error("[oauth] state lookup failed: {}", e.message)
            null
        } ?: return html(errorPage(null, "This sign-in link has expired. Start again from GNmail."))

        if (!error.isNullOrBlank() || code.isNullOrBlank()) {
            return html(errorPage(attempt, "Sign-in was cancelled."))
        }
        return try {
            val (tokens, userInfo) =
                if (provider == "google") oauth.exchangeGoogleCode(code) else oauth.exchangeMicrosoftCode(code)
            val email = (userInfo["email"] as? String)?.trim().orEmpty()
            require(email.isNotEmpty()) { "The provider did not return an email address" }
            val name = (userInfo["name"] as? String).orEmpty()
            val expiresIn = (tokens["expires_in"] as? Number)?.toLong()
            val creds = StoredCredentials(
                accessToken = tokens["access_token"] as? String,
                refreshToken = tokens["refresh_token"] as? String,
                expiryDate = expiresIn?.let { System.currentTimeMillis() + it * 1000 }
            )
            // Not linked yet: park the result until the SAME signed-in user
            // claims it (POST /api/auth/complete). A victim tricked into
            // finishing an attacker's flow therefore links nothing — the
            // claim code reaches only the victim's own app/session, whose uid
            // doesn't match the attacker's.
            val code = states.park(PendingOAuth(attempt.uid, provider, email, name), creds, vault)
            html(successPage(attempt, code, email))
        } catch (e: Exception) {
            log.error("[oauth] {} callback failed: {}", provider, e.message)
            html(errorPage(attempt, "We couldn't connect that mailbox. Please try again."))
        }
    }

    private fun upsertOAuthAccount(
        uid: String,
        provider: String,
        email: String,
        name: String,
        creds: StoredCredentials
    ): String {
        val preset = if (provider == "google") "gmail" else "outlook"
        val existing = firebase.db().collection("users").document(uid).collection("accounts")
            .whereEqualTo("email", email).whereEqualTo("provider", preset).limit(1).get().get()
            .documents.firstOrNull()
        if (existing != null) {
            // Reconnect: keep the user's label/colour, refresh the secrets.
            val previous = runCatching { vault.resolve(uid, existing.id) }.getOrNull()
            vault.save(uid, existing.id, creds.copy(refreshToken = creds.refreshToken ?: previous?.refreshToken))
            existing.reference.update("authType", "oauth2").get()
            return existing.id
        }
        enforceAccountLimit(uid)
        val google = provider == "google"
        return vault.createAccount(
            uid,
            mapOf(
                "email" to email,
                "label" to if (google) "Gmail${if (name.isNotBlank()) " ($name)" else ""}"
                           else "Outlook${if (name.isNotBlank()) " ($name)" else ""}",
                "provider" to preset,
                "authType" to "oauth2",
                "imapHost" to if (google) "imap.gmail.com" else "outlook.office365.com",
                "imapPort" to 993,
                "smtpHost" to if (google) "smtp.gmail.com" else "smtp.office365.com",
                "smtpPort" to if (google) 465 else 587,
                "color" to if (google) "#ea4335" else "#0078d4"
            ),
            creds
        )
    }

    /** Claims a parked OAuth result for the caller and links the mailbox. */
    @PostMapping("/auth/complete")
    fun completeOAuth(
        @RequestBody body: Map<String, String?>,
        @RequestAttribute(AuthAttributes.USER_UID) uid: String
    ): ResponseEntity<Any> {
        val pending = states.claim(body["code"], uid, vault)
            ?: return ResponseEntity.status(404).body(mapOf("error" to "This sign-in has expired or belongs to another account. Connect again."))
        return try {
            val accountId = upsertOAuthAccount(uid, pending.info.provider, pending.info.email, pending.info.name, pending.creds)
            ResponseEntity.ok(mapOf("success" to true, "accountId" to accountId, "email" to pending.info.email))
        } catch (e: IllegalArgumentException) {
            bad(e.message ?: "Could not link the mailbox")
        }
    }

    // ------------------------------------------------------- manual accounts

    /**
     * Adds an IMAP/SMTP account with a password or app password. Both servers
     * are tested first, so a saved account is known to work.
     */
    @PostMapping("/accounts")
    fun addAccount(
        @RequestBody req: NewAccountRequest,
        @RequestAttribute(AuthAttributes.USER_UID) uid: String
    ): ResponseEntity<Any> {
        val email = req.email?.trim().orEmpty()
        val password = req.password.orEmpty()
        val imapHost = req.imapHost?.trim().orEmpty()
        val smtpHost = req.smtpHost?.trim().orEmpty()
        val provider = req.provider?.takeIf { it in PROVIDERS } ?: "custom"
        if (!limiter.allow("connect", uid, 10)) {
            return ResponseEntity.status(429).body(mapOf("error" to "Too many attempts. Wait a minute and try again."))
        }
        if (email.isEmpty() || !email.contains('@') || email.length > 254) return bad("Enter a valid email address")
        if (password.isEmpty()) return bad("Enter the account password or app password")
        if (imapHost.isEmpty() || smtpHost.isEmpty()) return bad("Enter the IMAP and SMTP servers")
        val imapPort = req.imapPort ?: 993
        val smtpPort = req.smtpPort ?: 465

        return try {
            enforceAccountLimit(uid)
            mail.testImapConnection(ImapConfig(imapHost, imapPort, email, password))
            mail.testSmtpConnection(ImapConfig(smtpHost, smtpPort, email, password))
            val id = vault.createAccount(
                uid,
                mapOf(
                    "email" to email,
                    "label" to (req.label?.trim()?.takeIf { it.isNotEmpty() }?.take(80) ?: email),
                    "provider" to provider,
                    "authType" to "password",
                    "imapHost" to imapHost,
                    "imapPort" to imapPort,
                    "smtpHost" to smtpHost,
                    "smtpPort" to smtpPort,
                    "color" to (req.color?.takeIf { COLOR.matches(it) } ?: "#3b82f6")
                ),
                StoredCredentials(password = password)
            )
            ResponseEntity.ok(mapOf("success" to true, "accountId" to id))
        } catch (e: IllegalArgumentException) {
            bad(e.message ?: "Invalid account settings")
        } catch (e: CredentialsNotConfiguredException) {
            ResponseEntity.status(503).body(mapOf("error" to "The server can't store mail credentials yet. Contact support."))
        } catch (e: Exception) {
            bad("Connection failed — check the servers, ports and app password. (${e.message})")
        }
    }

    /** Unlinks a mailbox and destroys its stored credentials. */
    @DeleteMapping("/accounts/{accountId}")
    fun deleteAccount(
        @PathVariable accountId: String,
        @RequestAttribute(AuthAttributes.USER_UID) uid: String
    ): ResponseEntity<Any> = try {
        vault.deleteAccount(uid, accountId)
        ResponseEntity.ok(mapOf("success" to true))
    } catch (e: AccountNotFoundException) {
        ResponseEntity.status(404).body(mapOf("error" to (e.message ?: "Mail account not found")))
    }

    /** Pre-flight check for the add-account form. Same host/port rules as real connections. */
    @PostMapping("/test-connection")
    fun testConnection(
        @RequestBody req: TestConnectionRequest,
        @RequestAttribute(AuthAttributes.USER_UID) uid: String
    ): ResponseEntity<Any> {
        val cfg = req.config ?: return bad("Missing configuration")
        if (!limiter.allow("connect", uid, 10)) {
            return ResponseEntity.status(429).body(mapOf("error" to "Too many attempts. Wait a minute and try again."))
        }
        return try {
            if (req.type == "smtp") mail.testSmtpConnection(cfg) else mail.testImapConnection(cfg)
            ResponseEntity.ok(mapOf("success" to true))
        } catch (e: IllegalArgumentException) {
            bad(e.message ?: "Invalid server settings")
        } catch (e: Exception) {
            ResponseEntity.internalServerError().body(mapOf("error" to (e.message ?: "Connection failed")))
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun enforceAccountLimit(uid: String) {
        val count = firebase.db().collection("users").document(uid).collection("accounts")
            .count().get().get().count
        require(count < MAX_ACCOUNTS) { "You can link up to $MAX_ACCOUNTS mailboxes." }
    }

    private fun bad(message: String): ResponseEntity<Any> =
        ResponseEntity.badRequest().body(mapOf("error" to message))

    private fun html(body: String): ResponseEntity<String> =
        ResponseEntity.ok().contentType(MediaType.TEXT_HTML)
            .header("Cache-Control", "no-store")
            .header("Referrer-Policy", "no-referrer")
            .header("Content-Security-Policy", "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'")
            .body(body)

    /** JSON for an inline <script>, with `<`, `>`, `&` and line separators escaped. */
    private fun js(value: Any?): String = json.writeValueAsString(value)
        .replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026")
        .replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")

    private fun attr(value: String): String = value
        .replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")

    private fun enc(value: String): String = URLEncoder.encode(value, Charsets.UTF_8)

    private fun successPage(attempt: OAuthAttempt, code: String, email: String): String =
        if (attempt.platform == "android") {
            androidPage("${OAuthService.ANDROID_DEEP_LINK}?status=ok&code=${enc(code)}&email=${enc(email)}", "Finishing in the GNmail app…")
        } else {
            webPage(attempt.webOrigin, mapOf("type" to "GNMAIL_OAUTH_RESULT", "ok" to true, "code" to code, "email" to email))
        }

    private fun errorPage(attempt: OAuthAttempt?, message: String): String =
        if (attempt?.platform == "android") {
            androidPage("${OAuthService.ANDROID_DEEP_LINK}?status=error&message=${enc(message)}", message)
        } else {
            webPage(attempt?.webOrigin, mapOf("type" to "GNMAIL_OAUTH_RESULT", "ok" to false, "error" to message), message)
        }

    /**
     * Popup result page. Posts ONLY to the exact origin recorded with the
     * state (never `'*'`), carries no tokens — just a single-use claim code
     * that only the same signed-in user can redeem — and closes itself.
     */
    private fun webPage(origin: String?, payload: Map<String, Any?>, fallbackText: String = "Mailbox connected. You can close this window."): String {
        val target = origin ?: config.webOrigins.first()
        return """
            <!doctype html>
            <html><body style="font-family:sans-serif;background:#0f172a;color:#fff;display:flex;align-items:center;justify-content:center;height:100vh;">
            <p>${attr(fallbackText)}</p>
            <script>
              (function () {
                var target = ${js(target)};
                if (window.opener) { window.opener.postMessage(${js(payload)}, target); window.close(); }
              })();
            </script>
            </body></html>
        """.trimIndent()
    }

    private fun androidPage(deepLink: String, text: String): String = """
        <!doctype html>
        <html><head><meta http-equiv="refresh" content="0;url=${attr(deepLink)}"></head>
        <body style="font-family:sans-serif;background:#0f172a;color:#fff;display:flex;align-items:center;justify-content:center;height:100vh;text-align:center;">
          <div><p>${attr(text)}</p><p><a style="color:#60a5fa" href="${attr(deepLink)}">Return to the GNmail app</a></p></div>
          <script>window.location.href = ${js(deepLink)};</script>
        </body></html>
    """.trimIndent()
}
