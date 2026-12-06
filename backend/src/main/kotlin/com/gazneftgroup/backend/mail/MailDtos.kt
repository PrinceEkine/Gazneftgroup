package com.gazneftgroup.backend.mail

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

/**
 * Mail-proxy DTOs. Clients send `accountId`; the config/token fields are
 * filled in server-side from the credential vault (client values are ignored).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class SmtpConfig(
    val host: String = "",
    val port: Int = 25,
    val user: String = "",
    val pass: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class OutgoingAttachment(
    /** Base64 payload, exactly as nodemailer accepted it (`content` + `encoding`). */
    val content: String? = null,
    val filename: String? = null,
    val encoding: String? = null,
    val contentType: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class MailOptions(
    val from: String? = null,
    val to: String? = null,
    val replyTo: String? = null,
    val subject: String? = null,
    val html: String? = null,
    val text: String? = null,
    val attachments: List<OutgoingAttachment>? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class SendEmailRequest(
    /** The caller's mailbox. The server loads its settings and secrets itself. */
    val accountId: String? = null,
    /**
     * Optional client-chosen key (8–100 chars, [A-Za-z0-9_-]). The same key is
     * never sent twice, so a client may retry after a lost response safely.
     */
    val idempotencyKey: String? = null,
    val smtpConfig: SmtpConfig? = null,
    val mailOptions: MailOptions? = null,
    val authType: String? = null,
    val accessToken: String? = null,
    val refreshToken: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class ImapConfig(
    val host: String = "",
    val port: Int = 993,
    val user: String = "",
    val pass: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class FetchEmailsRequest(
    /** The caller's mailbox. The server loads its settings and secrets itself. */
    val accountId: String? = null,
    val imapConfig: ImapConfig? = null,
    val folder: String = "INBOX",
    val limit: Int = 20,
    val authType: String? = null,
    val accessToken: String? = null,
    val refreshToken: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class ListFoldersRequest(
    /** The caller's mailbox. The server loads its settings and secrets itself. */
    val accountId: String? = null,
    val imapConfig: ImapConfig? = null,
    val authType: String? = null,
    val accessToken: String? = null,
    val refreshToken: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class FetchMessageBodyRequest(
    /** The caller's mailbox. The server loads its settings and secrets itself. */
    val accountId: String? = null,
    val imapConfig: ImapConfig? = null,
    val uid: Long = 0,
    val folder: String = "INBOX",
    val authType: String? = null,
    val accessToken: String? = null,
    val refreshToken: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class UpdateFlagsRequest(
    /** The caller's mailbox. The server loads its settings and secrets itself. */
    val accountId: String? = null,
    val imapConfig: ImapConfig? = null,
    val uid: Long = 0,
    val folder: String = "INBOX",
    /** e.g. ["\\Seen"] */
    val flags: List<String>? = null,
    /** "add" | "remove" | "set" */
    val action: String? = null,
    val authType: String? = null,
    val accessToken: String? = null,
    val refreshToken: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class AiAssistRequest(
    val task: String? = null,
    val subject: String? = null,
    val body: String? = null,
    val instruction: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class TestConnectionRequest(
    val config: ImapConfig? = null,
    /** "smtp" | "imap" */
    val type: String? = null
)
