package com.gazneftgroup.backend.mail

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

/**
 * Mail-proxy DTOs. Field names mirror the JSON the web, Android and scheduler
 * clients already send — renaming anything here breaks a client.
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
    val imapConfig: ImapConfig? = null,
    val folder: String = "INBOX",
    val limit: Int = 20,
    val authType: String? = null,
    val accessToken: String? = null,
    val refreshToken: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class ListFoldersRequest(
    val imapConfig: ImapConfig? = null,
    val authType: String? = null,
    val accessToken: String? = null,
    val refreshToken: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class FetchMessageBodyRequest(
    val imapConfig: ImapConfig? = null,
    val uid: Long = 0,
    val folder: String = "INBOX",
    val authType: String? = null,
    val accessToken: String? = null,
    val refreshToken: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class UpdateFlagsRequest(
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
