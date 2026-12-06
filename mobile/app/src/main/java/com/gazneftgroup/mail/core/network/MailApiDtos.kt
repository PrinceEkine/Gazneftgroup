package com.gazneftgroup.mail.core.network

import kotlinx.serialization.Serializable

/**
 * Wire types for the GNmail backend mail API (backend/…/mail/MailDtos.kt).
 * Requests name a mailbox by `accountId`; the server loads its settings and
 * credentials itself after checking it belongs to the signed-in user. The app
 * never holds mailbox passwords or OAuth tokens.
 */

@Serializable
data class FetchEmailsRequest(
    val accountId: String,
    val folder: String = "INBOX",
    val limit: Int = 20,
)

@Serializable
data class MessageEnvelopeDto(
    val uid: Long,
    val seq: Long? = null,
    val subject: String = "(No Subject)",
    val from: String = "(Unknown Sender)",
    val to: String? = null,
    val date: String,
    val snippet: String = "",
    val body: String = "",
    val isRead: Boolean = false,
)

@Serializable
data class FetchEmailsResponse(
    val success: Boolean = false,
    val messages: List<MessageEnvelopeDto> = emptyList(),
    val error: String? = null,
)

@Serializable
data class FetchMessageBodyRequest(
    val accountId: String,
    val uid: Long,
    val folder: String = "INBOX",
)

@Serializable
data class AttachmentDto(
    val filename: String,
    val contentType: String,
    val size: Long,
    val contentId: String? = null,
    val url: String? = null,             // data: URI from the proxy
)

@Serializable
data class FetchMessageBodyResponse(
    val success: Boolean = false,
    val snippet: String = "",
    val body: String = "",
    val attachments: List<AttachmentDto> = emptyList(),
    val error: String? = null,
)

@Serializable
data class UpdateFlagsRequest(
    val accountId: String,
    val uid: Long,
    val flags: List<String>,             // e.g. ["\\Seen"]
    val action: String,                  // "add" | "remove" | "set"
    val folder: String = "INBOX",
)

@Serializable
data class MailOptionsDto(
    // No `from`: the server always sends as the account's own address.
    val to: String,
    val subject: String,
    val html: String,
    val replyTo: String? = null,
)

@Serializable
data class SendEmailRequest(
    val accountId: String,
    /** Same key ⇒ the server never sends twice (safe retries). */
    val idempotencyKey: String? = null,
    val mailOptions: MailOptionsDto,
)

@Serializable
data class SendEmailResponse(
    val success: Boolean = false,
    val messageId: String? = null,
    val error: String? = null,
)

@Serializable
data class SimpleSuccessResponse(
    val success: Boolean = false,
    val error: String? = null,
)

@Serializable
data class ListFoldersRequest(
    val accountId: String,
)

@Serializable
data class ListedFolderDto(
    val path: String,
    val name: String = "",
    val delimiter: String = "",
    val specialUse: String? = null,      // RFC 6154, e.g. "\\Sent"
    val flags: List<String> = emptyList(),
)

@Serializable
data class ListFoldersResponse(
    val success: Boolean = false,
    val folders: List<ListedFolderDto> = emptyList(),
    val error: String? = null,
)

@Serializable
data class AuthUrlResponse(
    val url: String? = null,
    val error: String? = null,
)

@Serializable
data class TestConnectionConfig(
    val host: String,
    val port: Int,
    val user: String,
    val pass: String,
)

@Serializable
data class TestConnectionRequest(
    val config: TestConnectionConfig,
    val type: String,              // "imap" | "smtp"
)

@Serializable
data class AddAccountRequest(
    val email: String,
    val label: String,
    val provider: String,
    val imapHost: String,
    val imapPort: Int,
    val smtpHost: String,
    val smtpPort: Int,
    val password: String,
    val color: String,
)

@Serializable
data class AddAccountResponse(
    val success: Boolean = false,
    val accountId: String? = null,
    val error: String? = null,
)

@Serializable
data class CompleteOAuthRequest(val code: String)
