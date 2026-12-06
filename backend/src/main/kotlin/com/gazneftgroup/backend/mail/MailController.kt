package com.gazneftgroup.backend.mail

import com.gazneftgroup.backend.config.AuthAttributes
import com.gazneftgroup.backend.config.UserEndpoint
import org.slf4j.LoggerFactory
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestAttribute
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * Mail proxy for signed-in users.
 *
 * Every route needs a Firebase ID token ([UserEndpoint]) and names the
 * mailbox by `accountId`. The server loads that account's settings and
 * secrets from the vault after checking it belongs to the caller — clients
 * never send hosts, passwords or tokens, and any they do send are ignored.
 */
@UserEndpoint
@RestController
@RequestMapping("/api")
class MailController(
    private val vault: CredentialVault,
    private val sendKeys: SendKeys,
    private val limiter: com.gazneftgroup.backend.config.UserRateLimiter,
    private val mail: MailService,
    private val ai: AiService
) {

    private val log = LoggerFactory.getLogger(javaClass)

    companion object {
        private val SEND_KEY = Regex("^[A-Za-z0-9_-]{8,100}$")
    }

    @ExceptionHandler(AccountNotFoundException::class)
    fun accountNotFound(e: AccountNotFoundException): ResponseEntity<Any> =
        ResponseEntity.status(404).body(mapOf("error" to (e.message ?: "Mail account not found")))

    // ------------------------------------------------------------------- send

    @PostMapping("/send-email")
    fun sendEmail(
        @RequestBody req: SendEmailRequest,
        @RequestAttribute(AuthAttributes.USER_UID) uid: String
    ): ResponseEntity<Any> {
        val options = req.mailOptions
            ?: return ResponseEntity.badRequest().body(mapOf("error" to "Missing mail options"))
        val account = vault.resolve(uid, req.accountId)
        val key = req.idempotencyKey
        if (key != null && !SEND_KEY.matches(key)) {
            return ResponseEntity.badRequest().body(mapOf("error" to "Invalid idempotency key"))
        }
        val keyRef = key?.let { sendKeys.ref(uid, it) }
        if (keyRef != null) {
            when (sendKeys.reserve(keyRef)) {
                SendKeys.Reservation.ALREADY_SENT ->
                    return ResponseEntity.ok(mapOf("success" to true, "duplicate" to true))
                SendKeys.Reservation.IN_FLIGHT ->
                    return ResponseEntity.status(409).body(
                        mapOf("error" to "This message may already have been sent. Check your Sent folder before retrying.")
                    )
                SendKeys.Reservation.RESERVED -> Unit
            }
        }
        return try {
            val messageId = mail.sendEmail(mail.sendRequestFor(account, options))
            keyRef?.let { sendKeys.markSent(it) }
            ResponseEntity.ok(mapOf("success" to true, "messageId" to messageId))
        } catch (e: IllegalArgumentException) {
            keyRef?.let { sendKeys.release(it) }
            ResponseEntity.badRequest().body(mapOf("error" to (e.message ?: "Bad request")))
        } catch (e: Exception) {
            // The provider refused or we couldn't connect: nothing was sent,
            // so free the key for a genuine retry.
            keyRef?.let { sendKeys.release(it) }
            log.error("SMTP Error: {}", e.message)
            ResponseEntity.internalServerError().body(mapOf("error" to (e.message ?: "Send failed")))
        }
    }

    // ------------------------------------------------------------------- read

    @PostMapping("/fetch-emails")
    fun fetchEmails(
        @RequestBody req: FetchEmailsRequest,
        @RequestAttribute(AuthAttributes.USER_UID) uid: String
    ): ResponseEntity<Any> {
        val account = vault.resolve(uid, req.accountId)
        return try {
            val messages = mail.fetchEmails(
                req.copy(
                    imapConfig = account.imap,
                    authType = account.authType,
                    accessToken = account.accessToken,
                    refreshToken = account.refreshToken,
                    limit = req.limit.coerceIn(1, 200)
                )
            ).map {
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
        } catch (e: IllegalArgumentException) {
            ResponseEntity.badRequest().body(mapOf("error" to (e.message ?: "Bad request")))
        } catch (e: Exception) {
            log.error("IMAP Error: {}", e.message)
            ResponseEntity.internalServerError().body(mapOf("error" to (e.message ?: "IMAP error")))
        }
    }

    @PostMapping("/list-folders")
    fun listFolders(
        @RequestBody req: ListFoldersRequest,
        @RequestAttribute(AuthAttributes.USER_UID) uid: String
    ): ResponseEntity<Any> {
        val account = vault.resolve(uid, req.accountId)
        return try {
            val folders = mail.listFolders(
                req.copy(
                    imapConfig = account.imap,
                    authType = account.authType,
                    accessToken = account.accessToken,
                    refreshToken = account.refreshToken
                )
            ).map {
                mapOf(
                    "path" to it.path,
                    "name" to it.name,
                    "delimiter" to it.delimiter,
                    "specialUse" to it.specialUse,
                    "flags" to it.flags
                )
            }
            ResponseEntity.ok(mapOf("success" to true, "folders" to folders))
        } catch (e: IllegalArgumentException) {
            ResponseEntity.badRequest().body(mapOf("error" to (e.message ?: "Bad request")))
        } catch (e: Exception) {
            log.error("IMAP Error: {}", e.message)
            ResponseEntity.internalServerError().body(mapOf("error" to (e.message ?: "IMAP error")))
        }
    }

    @PostMapping("/fetch-message-body")
    fun fetchMessageBody(
        @RequestBody req: FetchMessageBodyRequest,
        @RequestAttribute(AuthAttributes.USER_UID) uid: String
    ): ResponseEntity<Any> {
        if (req.uid <= 0) return ResponseEntity.badRequest().body(mapOf("error" to "Missing message UID"))
        val account = vault.resolve(uid, req.accountId)
        return try {
            val body = mail.fetchMessageBody(
                req.copy(
                    imapConfig = account.imap,
                    authType = account.authType,
                    accessToken = account.accessToken,
                    refreshToken = account.refreshToken
                )
            ) ?: return ResponseEntity.status(404).body(mapOf("error" to "Message not found"))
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
        } catch (e: IllegalArgumentException) {
            ResponseEntity.badRequest().body(mapOf("error" to (e.message ?: "Bad request")))
        } catch (e: Exception) {
            log.error("IMAP Body Fetch Error: {}", e.message)
            ResponseEntity.internalServerError().body(mapOf("error" to (e.message ?: "IMAP error")))
        }
    }

    @PostMapping("/update-flags")
    fun updateFlags(
        @RequestBody req: UpdateFlagsRequest,
        @RequestAttribute(AuthAttributes.USER_UID) uid: String
    ): ResponseEntity<Any> {
        if (req.uid <= 0 || req.flags == null || req.action == null) {
            return ResponseEntity.badRequest().body(mapOf("error" to "Missing required parameters"))
        }
        val account = vault.resolve(uid, req.accountId)
        return try {
            mail.updateFlags(
                req.copy(
                    imapConfig = account.imap,
                    authType = account.authType,
                    accessToken = account.accessToken,
                    refreshToken = account.refreshToken
                )
            )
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
    fun aiAssist(
        @RequestBody req: AiAssistRequest,
        @RequestAttribute(AuthAttributes.USER_UID) uid: String
    ): ResponseEntity<Any> {
        // 30 AI calls per user per minute: generous for a person, useless for a script.
        if (!limiter.allow("ai", uid, 30)) {
            return ResponseEntity.status(429).body(mapOf("error" to "Too many AI requests. Try again in a minute."))
        }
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
}
