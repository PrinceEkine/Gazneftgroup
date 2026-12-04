package com.gazneftgroup.backend.mail

import com.fasterxml.jackson.databind.ObjectMapper
import com.gazneftgroup.backend.config.AppConfig
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * Stateless mail proxy: OAuth, IMAP/SMTP bridging and AI assist.
 * Paths and payloads are identical to the old Express proxy so the web,
 * Android and scheduler clients work unchanged.
 */
@RestController
@RequestMapping("/api")
class MailController(
    private val config: AppConfig,
    private val oauth: OAuthService,
    private val mail: MailService,
    private val ai: AiService,
    private val json: ObjectMapper
) {

    private val log = LoggerFactory.getLogger(javaClass)

    // ----------------------------------------------------------------- status

    /**
     * Availability probe for the connect buttons. Booleans only — never
     * secrets. Lets clients hide OAuth options the server isn't configured
     * for instead of failing on click.
     */
    @GetMapping("/auth/status")
    fun authStatus(): Map<String, Boolean> = mapOf(
        "google" to config.googleConfigured,
        "microsoft" to config.microsoftConfigured
    )

    // ----------------------------------------------------------------- Google

    @GetMapping("/auth/google/url")
    fun googleUrl(
        @RequestParam(required = false) platform: String?,
        @RequestParam(required = false) state: String?
    ): ResponseEntity<Any> = try {
        ResponseEntity.ok(oauth.googleAuthUrl(platform, state))
    } catch (e: Exception) {
        ResponseEntity.internalServerError().body(mapOf("error" to (e.message ?: "Failed")))
    }

    @GetMapping("/auth/google/callback", produces = [MediaType.TEXT_HTML_VALUE])
    fun googleCallback(
        @RequestParam(required = false) code: String?,
        @RequestParam(required = false) state: String?
    ): ResponseEntity<String> {
        if (code.isNullOrBlank()) return ResponseEntity.internalServerError().body("Authentication failed")
        return try {
            val (tokens, userInfo) = oauth.exchangeGoogleCode(code)
            if (oauth.isAndroidState(state)) {
                ok(androidCallbackPage("google", tokens, userInfo, state!!))
            } else {
                ok(webCallbackPage("GOOGLE_AUTH_SUCCESS", tokens, userInfo))
            }
        } catch (e: Exception) {
            log.error("OAuth Error: {}", e.message)
            ResponseEntity.internalServerError().body("Authentication failed")
        }
    }

    // -------------------------------------------------------------- Microsoft

    @GetMapping("/auth/microsoft/url")
    fun microsoftUrl(
        @RequestParam(required = false) platform: String?,
        @RequestParam(required = false) state: String?
    ): ResponseEntity<Any> = try {
        ResponseEntity.ok(oauth.microsoftAuthUrl(platform, state))
    } catch (e: Exception) {
        ResponseEntity.internalServerError().body(mapOf("error" to (e.message ?: "Failed")))
    }

    @GetMapping("/auth/microsoft/callback", produces = [MediaType.TEXT_HTML_VALUE])
    fun microsoftCallback(
        @RequestParam(required = false) code: String?,
        @RequestParam(required = false) state: String?
    ): ResponseEntity<String> {
        if (code.isNullOrBlank()) return ResponseEntity.internalServerError().body("Authentication failed")
        return try {
            val (tokens, userInfo) = oauth.exchangeMicrosoftCode(code)
            if (oauth.isAndroidState(state)) {
                ok(androidCallbackPage("microsoft", tokens, userInfo, state!!))
            } else {
                ok(webCallbackPage("MICROSOFT_AUTH_SUCCESS", tokens, userInfo))
            }
        } catch (e: Exception) {
            log.error("Microsoft OAuth Error: {}", e.message)
            ResponseEntity.internalServerError().body("Authentication failed")
        }
    }

    // ------------------------------------------------------------------- send

    @PostMapping("/send-email")
    fun sendEmail(@RequestBody req: SendEmailRequest, request: HttpServletRequest): ResponseEntity<Any> {
        logPostSize(request)
        if (req.smtpConfig == null || req.mailOptions == null) {
            return ResponseEntity.badRequest().body(mapOf("error" to "Missing configuration or mail options"))
        }
        return try {
            val messageId = mail.sendEmail(req)
            ResponseEntity.ok(mapOf("success" to true, "messageId" to messageId))
        } catch (e: Exception) {
            log.error("SMTP Error: {}", e.message)
            ResponseEntity.internalServerError().body(mapOf("error" to (e.message ?: "Send failed")))
        }
    }

    // ------------------------------------------------------------------- read

    @PostMapping("/fetch-emails")
    fun fetchEmails(@RequestBody req: FetchEmailsRequest, request: HttpServletRequest): ResponseEntity<Any> {
        logPostSize(request)
        if (req.imapConfig == null) {
            return ResponseEntity.badRequest().body(mapOf("error" to "Missing IMAP configuration"))
        }
        return try {
            val messages = mail.fetchEmails(req).map {
                mapOf(
                    "uid" to it.uid,
                    "seq" to it.seq,
                    "subject" to it.subject,
                    "from" to it.from,
                    "to" to it.to,
                    "date" to it.date,
                    "snippet" to "",
                    "body" to "",
                    "isRead" to it.isRead,
                    "attachments" to emptyList<Any>()
                )
            }
            ResponseEntity.ok(mapOf("success" to true, "messages" to messages))
        } catch (e: Exception) {
            log.error("IMAP Error: {}", e.message)
            ResponseEntity.internalServerError().body(mapOf("error" to (e.message ?: "IMAP error")))
        }
    }

    @PostMapping("/list-folders")
    fun listFolders(@RequestBody req: ListFoldersRequest, request: HttpServletRequest): ResponseEntity<Any> {
        logPostSize(request)
        if (req.imapConfig == null) {
            return ResponseEntity.badRequest().body(mapOf("error" to "Missing IMAP configuration"))
        }
        return try {
            val folders = mail.listFolders(req).map {
                mapOf(
                    "path" to it.path,
                    "name" to it.name,
                    "delimiter" to it.delimiter,
                    "specialUse" to it.specialUse,
                    "flags" to it.flags
                )
            }
            ResponseEntity.ok(mapOf("success" to true, "folders" to folders))
        } catch (e: Exception) {
            log.error("IMAP Error: {}", e.message)
            ResponseEntity.internalServerError().body(mapOf("error" to (e.message ?: "IMAP error")))
        }
    }

    @PostMapping("/fetch-message-body")
    fun fetchMessageBody(@RequestBody req: FetchMessageBodyRequest, request: HttpServletRequest): ResponseEntity<Any> {
        logPostSize(request)
        if (req.imapConfig == null || req.uid <= 0) {
            return ResponseEntity.badRequest().body(mapOf("error" to "Missing configuration or UID"))
        }
        return try {
            val body = mail.fetchMessageBody(req)
                ?: return ResponseEntity.status(404).body(mapOf("error" to "Message not found"))
            val unsubscribe = if (body.unsubscribeUrl != null || body.unsubscribeMailto != null) {
                mapOf("url" to body.unsubscribeUrl, "mailto" to body.unsubscribeMailto)
            } else null
            ResponseEntity.ok(
                mapOf(
                    "success" to true,
                    "snippet" to body.snippet,
                    "body" to body.body,
                    "unsubscribe" to unsubscribe,
                    "attachments" to body.attachments.map {
                        mapOf(
                            "filename" to it.filename,
                            "contentType" to it.contentType,
                            "size" to it.size,
                            "contentId" to it.contentId,
                            "url" to it.url
                        )
                    }
                )
            )
        } catch (e: Exception) {
            log.error("IMAP Body Fetch Error: {}", e.message)
            ResponseEntity.internalServerError().body(mapOf("error" to (e.message ?: "IMAP error")))
        }
    }

    @PostMapping("/update-flags")
    fun updateFlags(@RequestBody req: UpdateFlagsRequest, request: HttpServletRequest): ResponseEntity<Any> {
        logPostSize(request)
        if (req.imapConfig == null || req.uid <= 0 || req.flags == null || req.action == null) {
            return ResponseEntity.badRequest().body(mapOf("error" to "Missing required parameters"))
        }
        return try {
            mail.updateFlags(req)
            ResponseEntity.ok(mapOf("success" to true))
        } catch (e: IllegalArgumentException) {
            ResponseEntity.badRequest().body(mapOf("error" to (e.message ?: "Bad request")))
        } catch (e: Exception) {
            log.error("IMAP Flag Error: {}", e.message)
            ResponseEntity.internalServerError().body(mapOf("error" to (e.message ?: "IMAP error")))
        }
    }

    // --------------------------------------------------------------------- AI

    @PostMapping("/ai/assist")
    fun aiAssist(@RequestBody req: AiAssistRequest, request: HttpServletRequest): ResponseEntity<Any> {
        logPostSize(request)
        return try {
            val text = ai.assist(req.task, req.subject, req.body, req.instruction)
            ResponseEntity.ok(mapOf("success" to true, "text" to text))
        } catch (e: IllegalArgumentException) {
            ResponseEntity.badRequest().body(mapOf("error" to (e.message ?: "Bad request")))
        } catch (e: AiNotConfiguredException) {
            ResponseEntity.status(501).body(mapOf("error" to (e.message ?: "AI is not configured on this server.")))
        } catch (e: Exception) {
            ResponseEntity.status(502).body(
                mapOf("error" to "The AI service is unavailable right now. Try again in a moment.")
            )
        }
    }

    // ------------------------------------------------------------------- test

    @PostMapping("/test-connection")
    fun testConnection(@RequestBody req: TestConnectionRequest): ResponseEntity<Any> {
        val cfg = req.config
            ?: return ResponseEntity.badRequest().body(mapOf("error" to "Missing configuration"))
        return try {
            if (req.type == "smtp") mail.testSmtpConnection(cfg) else mail.testImapConnection(cfg)
            ResponseEntity.ok(mapOf("success" to true))
        } catch (e: Exception) {
            ResponseEntity.internalServerError().body(mapOf("error" to (e.message ?: "Connection failed")))
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun logPostSize(request: HttpServletRequest) {
        val size = request.getHeader("content-length")?.toLongOrNull() ?: 0
        if (size > 0) {
            log.info("[Server] Incoming POST request to ${request.requestURI} - Size: %.2f MB", size / 1024.0 / 1024.0)
        }
    }

    private fun ok(html: String): ResponseEntity<String> =
        ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(html)

    /** Returns the tokens to the popup window that started the flow. */
    private fun webCallbackPage(type: String, tokens: Map<String, Any>, userInfo: Map<String, Any>): String = """
        <html>
          <body>
            <script>
              if (window.opener) {
                window.opener.postMessage({
                  type: '$type',
                  tokens: ${json.writeValueAsString(tokens)},
                  userInfo: ${json.writeValueAsString(userInfo)}
                }, '*');
                window.close();
              } else {
                window.location.href = '/';
              }
            </script>
            <p>Authentication successful. You can close this window.</p>
          </body>
        </html>
    """.trimIndent()

    /** Returns the tokens to the Android app through its deep link. */
    private fun androidCallbackPage(
        provider: String,
        tokens: Map<String, Any>,
        userInfo: Map<String, Any>,
        state: String
    ): String {
        val payload = java.net.URLEncoder.encode(
            json.writeValueAsString(mapOf("tokens" to tokens, "userInfo" to userInfo)),
            Charsets.UTF_8
        )
        // State round-trips so the app can verify the reply belongs to its
        // request (M-2). The charset is validated upstream — URL-safe.
        val deepLink = "${OAuthService.ANDROID_DEEP_LINK}?provider=$provider&state=$state&payload=$payload"
        // JSON-encode the link for the inline script, exactly like the old page.
        val deepLinkJs = json.writeValueAsString(deepLink)
        return """
        <html>
          <head><meta http-equiv="refresh" content="0;url=$deepLink"></head>
          <body style="display:flex;align-items:center;justify-content:center;height:100vh;font-family:sans-serif;background:#0f172a;color:white;text-align:center;">
            <div>
              <h2>Authentication successful!</h2>
              <p>Opening the GNmail app…</p>
              <p><a href="$deepLink" style="color:#60a5fa;">Tap here if the app doesn't open</a></p>
            </div>
            <script>window.location.href = $deepLinkJs;</script>
          </body>
        </html>
        """.trimIndent()
    }
}
