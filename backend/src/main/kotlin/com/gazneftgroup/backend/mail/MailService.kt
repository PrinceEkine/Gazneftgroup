package com.gazneftgroup.backend.mail

import jakarta.mail.Address
import jakarta.mail.Flags
import jakarta.mail.Folder
import jakarta.mail.Message
import jakarta.mail.MessagingException
import jakarta.mail.Multipart
import jakarta.mail.Part
import jakarta.mail.Session
import jakarta.mail.Transport
import jakarta.mail.UIDFolder
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeBodyPart
import jakarta.mail.internet.MimeMessage
import jakarta.mail.internet.MimePart
import jakarta.mail.internet.MimeUtility
import org.eclipse.angus.mail.iap.ProtocolException
import org.eclipse.angus.mail.iap.Response
import org.eclipse.angus.mail.imap.IMAPFolder
import org.eclipse.angus.mail.imap.IMAPStore
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.util.Base64
import java.util.Properties

/**
 * Stateless IMAP/SMTP bridge. Replaces imapflow + nodemailer + mailparser from
 * the old Express proxy with Jakarta Mail (Angus provider).
 *
 * Every method opens its own connection and closes it before returning — no
 * state is held between requests, so this scales by replica count.
 */
@Service
class MailService(
    private val oauth: OAuthService,
    private val guard: MailHostGuard
) {

    private val log = LoggerFactory.getLogger(javaClass)

    // ------------------------------------------------------------------ SMTP

    /** Sends one message. Returns the provider message id. */
    fun sendEmail(req: SendEmailRequest): String {
        val smtp = req.smtpConfig ?: throw IllegalArgumentException("Missing configuration or mail options")
        val options = req.mailOptions ?: throw IllegalArgumentException("Missing configuration or mail options")
        guard.check(smtp.host, smtp.port, MailHostGuard.Kind.SMTP)

        val (user, secret) = smtpCredentials(smtp, req)
        val props = Properties()
        props["mail.smtp.host"] = smtp.host
        props["mail.smtp.port"] = smtp.port.toString()
        props["mail.smtp.auth"] = "true"
        props["mail.smtp.ssl.enable"] = (smtp.port == 465).toString()
        props["mail.smtp.starttls.enable"] = (smtp.port != 465).toString()
        // Refuse plaintext: STARTTLS must succeed, and the certificate must match the host.
        props["mail.smtp.starttls.required"] = (smtp.port != 465).toString()
        props["mail.smtp.ssl.checkserveridentity"] = "true"
        props["mail.smtp.connectiontimeout"] = "15000"
        props["mail.smtp.timeout"] = "60000"
        props["mail.smtp.writetimeout"] = "60000"
        if (req.authType == "oauth2") {
            props["mail.smtp.auth.mechanisms"] = "XOAUTH2"
            props["mail.smtp.auth.login.disable"] = "true"
            props["mail.smtp.auth.plain.disable"] = "true"
        }

        try {
            val message = MimeMessage(Session.getInstance(props))
            if (!options.from.isNullOrBlank()) {
                message.setFrom(InternetAddress.parse(options.from, false).firstOrNull())
            }
            if (!options.to.isNullOrBlank()) {
                message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(options.to, false))
            }
            if (!options.replyTo.isNullOrBlank()) {
                message.replyTo = InternetAddress.parse(options.replyTo, false)
            }
            message.setSubject(options.subject ?: "", Charsets.UTF_8.name())

            val bodyPart = MimeBodyPart()
            if (!options.html.isNullOrBlank()) {
                bodyPart.setContent(options.html, "text/html; charset=utf-8")
            } else {
                bodyPart.setText(options.text ?: "", Charsets.UTF_8.name())
            }
            val multipart = jakarta.mail.internet.MimeMultipart()
            multipart.addBodyPart(bodyPart)
            for (att in options.attachments.orEmpty()) {
                val raw = att.content ?: continue
                val bytes = try {
                    Base64.getMimeDecoder().decode(raw)
                } catch (e: IllegalArgumentException) {
                    raw.toByteArray(Charsets.UTF_8)
                }
                val part = MimeBodyPart()
                part.setContent(bytes, att.contentType ?: "application/octet-stream")
                part.fileName = att.filename ?: "unnamed-attachment"
                part.disposition = Part.ATTACHMENT
                multipart.addBodyPart(part)
            }
            message.setContent(multipart)

            val transport: Transport = message.session.getTransport("smtp")
            try {
                transport.connect(smtp.host, smtp.port, user, secret)
                transport.sendMessage(message, message.allRecipients)
            } finally {
                try { transport.close() } catch (_: Exception) { }
            }
            return message.messageID ?: ""
        } catch (e: Exception) {
            throw RuntimeException(mapSmtpError(e.message ?: "Send failed"))
        }
    }

    /**
     * Builds a send request for a vault-resolved account. The From address is
     * always the account's own address — a client cannot send as someone else
     * through a mailbox it happens to own.
     */
    fun sendRequestFor(account: ResolvedAccount, options: MailOptions): SendEmailRequest {
        val display = account.label.filterNot { it == '"' || it == '\\' || it == '\r' || it == '\n' }.take(80)
        return SendEmailRequest(
            accountId = account.id,
            smtpConfig = account.smtp,
            authType = account.authType,
            accessToken = account.accessToken,
            refreshToken = account.refreshToken,
            mailOptions = options.copy(from = "\"$display\" <${account.email}>")
        )
    }

    private fun smtpCredentials(
        smtp: SmtpConfig,
        req: SendEmailRequest
    ): Pair<String, String?> {
        if (req.authType != "oauth2") {
            return smtp.user to smtp.pass
        }
        val token = if (oauth.isMicrosoftHost(smtp.host)) {
            oauth.refreshMicrosoftToken(req.refreshToken) ?: req.accessToken
        } else {
            // Google refresh needs no per-call client dance here: the token
            // endpoint call below is equivalent to the old OAuth2 client.
            oauth.refreshGoogleToken(req.refreshToken) ?: req.accessToken
        }
        return smtp.user to token
    }

    private fun mapSmtpError(message: String): String = when {
        message.contains("552-5.7.0") || message.contains("security issue") ->
            "The email was blocked by the provider (e.g. Gmail) because the attachment contains a potential " +
                "security risk. This often happens with ZIP files containing scripts (.js), executables (.exe), or " +
                "other restricted file types. Try removing those files or sharing via a cloud link (Google Drive/Dropbox)."
        message.lowercase().contains("invalid_grant") ||
            message.lowercase().contains("expired") ||
            message.lowercase().contains("revoked") ->
            "Your email connection has expired or been revoked. Please go to Settings, remove this account, and connect it again to refresh the access."
        else -> message
    }

    // ------------------------------------------------------------------ IMAP

    data class ListedMessage(
        val uid: Long,
        val seq: Int,
        val subject: String,
        val from: String,
        val to: String?,
        val date: String,
        val isRead: Boolean
    )

    data class ListedFolder(
        val path: String,
        val name: String,
        val delimiter: String?,
        val specialUse: String?,
        val flags: List<String>
    )

    data class MessageBody(
        val snippet: String,
        val body: String,
        val unsubscribeUrl: String?,
        val unsubscribeMailto: String?,
        val attachments: List<BodyAttachment>
    )

    data class BodyAttachment(
        val filename: String,
        val contentType: String,
        val size: Int,
        val contentId: String?,
        /** data: URL, exactly as the old proxy returned. */
        val url: String
    )

    /**
     * Envelope-only list of the newest [req.limit] messages, newest first.
     * Bodies are fetched lazily per message — this keeps list syncs cheap.
     */
    fun fetchEmails(req: FetchEmailsRequest): List<ListedMessage> {
        val cfg = req.imapConfig ?: throw IllegalArgumentException("Missing IMAP configuration")
        val store = connectImap(cfg, req.authType, req.accessToken, req.refreshToken)
        try {
            val folder = openFolderWithFallback(store, req.folder.ifBlank { "INBOX" }, Folder.READ_ONLY)
            try {
                val total = folder.messageCount
                if (total == 0) return emptyList()
                val start = maxOf(1, total - req.limit.coerceAtLeast(1) + 1)
                val messages = folder.getMessages(start, total)
                val profile = jakarta.mail.FetchProfile()
                profile.add(jakarta.mail.FetchProfile.Item.ENVELOPE)
                profile.add(jakarta.mail.FetchProfile.Item.FLAGS)
                folder.fetch(messages, profile)
                val uids = folder as UIDFolder
                return messages.map { m ->
                    ListedMessage(
                        uid = uids.getUID(m),
                        seq = m.messageNumber,
                        subject = m.subject ?: "(No Subject)",
                        from = formatAddresses(m.from) ?: "(Unknown Sender)",
                        to = m.getRecipients(Message.RecipientType.TO)?.joinToString(", ") {
                            (it as? InternetAddress)?.address ?: it.toString()
                        },
                        date = (m.sentDate ?: java.util.Date()).toInstant().toString(),
                        isRead = m.flags.contains(Flags.Flag.SEEN)
                    )
                }.reversed()
            } finally {
                try { folder.close(false) } catch (_: Exception) { }
            }
        } catch (e: MessagingException) {
            throw RuntimeException("IMAP Error: ${e.message}")
        } finally {
            try { store.close() } catch (_: Exception) { }
        }
    }

    /** IMAP LIST for folder navigation. Skips \Noselect containers. */
    fun listFolders(req: ListFoldersRequest): List<ListedFolder> {
        val cfg = req.imapConfig ?: throw IllegalArgumentException("Missing IMAP configuration")
        val store = connectImap(cfg, req.authType, req.accessToken, req.refreshToken)
        try {
            return listWithSpecialUse(store)
                .filter { f -> f.flags.none { it.equals("\\Noselect", ignoreCase = true) } }
        } catch (e: MessagingException) {
            throw RuntimeException("IMAP Error: ${e.message}")
        } finally {
            try { store.close() } catch (_: Exception) { }
        }
    }

    /** Full body + attachments + unsubscribe link for one message. Null when missing (→ 404). */
    fun fetchMessageBody(req: FetchMessageBodyRequest): MessageBody? {
        val cfg = req.imapConfig ?: throw IllegalArgumentException("Missing configuration or UID")
        require(req.uid > 0) { "Missing configuration or UID" }
        val store = connectImap(cfg, req.authType, req.accessToken, req.refreshToken)
        try {
            val folder = openFolderWithFallback(store, req.folder.ifBlank { "INBOX" }, Folder.READ_ONLY)
            try {
                val message = (folder as UIDFolder).getMessageByUID(req.uid) ?: return null
                return parseBody(message)
            } finally {
                try { folder.close(false) } catch (_: Exception) { }
            }
        } catch (e: MessagingException) {
            throw RuntimeException(e.message ?: "IMAP error")
        } finally {
            try { store.close() } catch (_: Exception) { }
        }
    }

    /** Adds, removes or sets flags (e.g. `\Seen`) on one message. */
    fun updateFlags(req: UpdateFlagsRequest) {
        val cfg = req.imapConfig ?: throw IllegalArgumentException("Missing required parameters")
        val flags = req.flags ?: throw IllegalArgumentException("Missing required parameters")
        val action = req.action ?: throw IllegalArgumentException("Missing required parameters")
        require(req.uid > 0) { "Missing required parameters" }
        val store = connectImap(cfg, req.authType, req.accessToken, req.refreshToken)
        try {
            val folder = openFolderWithFallback(store, req.folder.ifBlank { "INBOX" }, Folder.READ_WRITE)
            try {
                val message = (folder as UIDFolder).getMessageByUID(req.uid)
                    ?: throw IllegalArgumentException("Message not found")
                val parsed = Flags()
                for (f in flags) {
                    when (f.uppercase()) {
                        "\\SEEN" -> parsed.add(Flags.Flag.SEEN)
                        "\\ANSWERED" -> parsed.add(Flags.Flag.ANSWERED)
                        "\\FLAGGED" -> parsed.add(Flags.Flag.FLAGGED)
                        "\\DELETED" -> parsed.add(Flags.Flag.DELETED)
                        "\\DRAFT" -> parsed.add(Flags.Flag.DRAFT)
                        "\\RECENT" -> parsed.add(Flags.Flag.RECENT)
                        else -> parsed.add(f)
                    }
                }
                when (action) {
                    "add" -> message.setFlags(parsed, true)
                    "remove" -> message.setFlags(parsed, false)
                    "set" -> {
                        message.setFlags(
                            Flags().apply {
                                add(Flags.Flag.SEEN); add(Flags.Flag.ANSWERED); add(Flags.Flag.FLAGGED)
                                add(Flags.Flag.DELETED); add(Flags.Flag.DRAFT)
                            },
                            false
                        )
                        message.setFlags(parsed, true)
                    }
                    else -> throw IllegalArgumentException("Unknown flag action")
                }
            } finally {
                try { folder.close(false) } catch (_: Exception) { }
            }
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: MessagingException) {
            throw RuntimeException(e.message ?: "IMAP error")
        } finally {
            try { store.close() } catch (_: Exception) { }
        }
    }

    fun testImapConnection(cfg: ImapConfig) {
        val store = connectImap(cfg, "password", null, null)
        try { store.close() } catch (_: Exception) { }
    }

    fun testSmtpConnection(cfg: ImapConfig) {
        guard.check(cfg.host, cfg.port, MailHostGuard.Kind.SMTP)
        val props = Properties()
        props["mail.smtp.host"] = cfg.host
        props["mail.smtp.port"] = cfg.port.toString()
        props["mail.smtp.auth"] = "true"
        props["mail.smtp.ssl.enable"] = (cfg.port == 465).toString()
        props["mail.smtp.starttls.enable"] = (cfg.port != 465).toString()
        props["mail.smtp.starttls.required"] = (cfg.port != 465).toString()
        props["mail.smtp.ssl.checkserveridentity"] = "true"
        props["mail.smtp.connectiontimeout"] = "15000"
        props["mail.smtp.timeout"] = "30000"
        val transport = Session.getInstance(props).getTransport("smtp")
        try {
            transport.connect(cfg.host, cfg.port, cfg.user, cfg.pass)
        } finally {
            try { transport.close() } catch (_: Exception) { }
        }
    }

    // ------------------------------------------------------------ connection

    private fun connectImap(
        cfg: ImapConfig,
        authType: String?,
        accessToken: String?,
        refreshToken: String?
    ): IMAPStore {
        guard.check(cfg.host, cfg.port, MailHostGuard.Kind.IMAP)
        val props = Properties()
        props["mail.imap.host"] = cfg.host
        props["mail.imap.port"] = cfg.port.toString()
        props["mail.imap.ssl.enable"] = (cfg.port == 993).toString()
        props["mail.imap.starttls.enable"] = (cfg.port != 993).toString()
        props["mail.imap.starttls.required"] = (cfg.port != 993).toString()
        props["mail.imap.ssl.checkserveridentity"] = "true"
        props["mail.imap.connectiontimeout"] = "15000"
        props["mail.imap.timeout"] = "60000"

        val user = cfg.user
        val secret: String?
        if (authType == "oauth2") {
            props["mail.imap.auth.mechanisms"] = "XOAUTH2"
            props["mail.imap.auth.login.disable"] = "true"
            props["mail.imap.auth.plain.disable"] = "true"
            secret = if (oauth.isMicrosoftHost(cfg.host)) {
                oauth.refreshMicrosoftToken(refreshToken) ?: accessToken
            } else {
                oauth.refreshGoogleToken(refreshToken) ?: accessToken
            }
            require(!secret.isNullOrBlank()) { "Missing OAuth access token" }
        } else {
            secret = cfg.pass
            require(!secret.isNullOrBlank()) { "Missing IMAP password" }
        }
        val store = Session.getInstance(props).getStore("imap") as IMAPStore
        store.connect(cfg.host, cfg.port, user, secret)
        return store
    }

    /**
     * Opens [folder], fuzzy-matching provider folder names on failure
     * (Outlook localizes them). Never substitutes INBOX for a missing folder.
     */
    private fun openFolderWithFallback(store: IMAPStore, folder: String, mode: Int): Folder {
        try {
            return store.getFolder(folder).apply { open(mode) }
        } catch (e: MessagingException) {
            log.warn("[IMAP] Failed to open folder \"$folder\", trying to find a match...")
        }
        val all = try {
            store.defaultFolder.list("*")
        } catch (e: MessagingException) {
            emptyArray()
        }
        fun find(name: String): Folder? {
            val lower = name.lowercase()
            return all.firstOrNull {
                it.fullName.lowercase() == lower ||
                    it.name.lowercase() == lower ||
                    it.fullName.lowercase().contains(lower)
            }
        }
        val match = when (folder.uppercase()) {
            "SENT" -> find("sent")
            "DRAFTS" -> find("drafts")
            "TRASH", "DELETED" -> find("trash") ?: find("deleted")
            "SPAM", "JUNK" -> find("spam") ?: find("junk")
            else -> null
        }
        if (match != null) {
            log.info("[IMAP] Found matching folder for \"$folder\": ${match.fullName}")
            return match.apply { open(mode) }
        }
        // No silent INBOX fallback: acting on INBOX when the caller named
        // another folder showed the wrong mail and could flag the wrong
        // message (UIDs are per-folder).
        log.warn("[IMAP] No match found for \"$folder\"")
        throw IllegalArgumentException("Folder \"$folder\" was not found on this mailbox")
    }

    // ------------------------------------------------------------ LIST parse

    /**
     * `LIST "" "*" RETURN (SPECIAL-USE)` (RFC 6154) so clients can classify
     * standard folders even when providers localize their names. Servers
     * without the extension fall back to a plain LIST with `specialUse=null`,
     * and clients then match by well-known path.
     */
    private fun listWithSpecialUse(store: IMAPStore): List<ListedFolder> {
        val extended = try {
            rawList(store, "LIST \"\" \"*\" RETURN (SPECIAL-USE)")
        } catch (e: Exception) {
            log.debug("[IMAP] LIST-EXTENDED unsupported, plain LIST: {}", e.message)
            null
        }
        if (!extended.isNullOrEmpty()) return extended
        val plain = try {
            rawList(store, "LIST \"\" \"*\"")
        } catch (e: Exception) {
            log.warn("[IMAP] raw LIST failed, using store.list(): {}", e.message)
            null
        }
        if (!plain.isNullOrEmpty()) return plain
        // Last resort: provider API without flags/delimiter detail.
        return store.defaultFolder.list("*").map {
            ListedFolder(
                path = it.fullName,
                name = it.name,
                delimiter = runCatching { it.separator.toString() }.getOrNull(),
                specialUse = null,
                flags = emptyList()
            )
        }
    }

    private fun rawList(store: IMAPStore, command: String): List<ListedFolder> {
        val probe = store.getFolder("INBOX") as IMAPFolder
        @Suppress("UNCHECKED_CAST")
        val responses = probe.doCommand { protocol ->
            protocol.command(command, null)
        } as Array<Response>
        return responses.mapNotNull { parseListLine(it.toString()) }
    }

    private val listLineRegex =
        Regex("""^\* LIST \((.*?)\) (NIL|"((?:[^"\\]|\\.)*)") ("((?:[^"\\]|\\.)*)"|(\S+))( \((.*)\))?\s*$""")

    private fun parseListLine(line: String): ListedFolder? {
        val match = listLineRegex.find(line.trim()) ?: return null
        val flags = match.groupValues[1].split(Regex("\\s+")).filter { it.isNotBlank() }
        val delimiter = match.groupValues[3].takeIf { it.isNotEmpty() }
        val path = if (match.groupValues[5].isNotEmpty()) {
            unescape(match.groupValues[5])
        } else {
            match.groupValues[6]
        }
        // Special-use attrs ride in the trailing group, e.g. `(\Sent)`.
        val specialUse = match.groupValues[8].split(Regex("\\s+"))
            .firstOrNull { it.startsWith("\\", ignoreCase = false) && it.length > 1 }
        val name = path.substringAfterLast(delimiter ?: "/")
        return ListedFolder(
            path = path,
            name = name.ifEmpty { path },
            delimiter = delimiter,
            specialUse = specialUse,
            flags = flags
        )
    }

    private fun unescape(value: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                out.append(value[i + 1])
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    // ------------------------------------------------------------ MIME parse

    private fun parseBody(message: Message): MessageBody {
        val htmlParts = mutableListOf<String>()
        val textParts = mutableListOf<String>()
        val attachments = mutableListOf<BodyAttachment>()

        fun walk(part: Part) {
            val disposition = try { part.disposition } catch (_: Exception) { null }
            when {
                part.isMimeType("multipart/*") -> {
                    val mp = part.content as Multipart
                    for (i in 0 until mp.count) walk(mp.getBodyPart(i))
                }
                part.isMimeType("message/rfc822") -> {
                    val nested = part.content
                    if (nested is Part) walk(nested)
                }
                part.isMimeType("text/html") && !Part.ATTACHMENT.equals(disposition, ignoreCase = true) -> {
                    (part.content as? String)?.let { htmlParts += it }
                }
                part.isMimeType("text/plain") && !Part.ATTACHMENT.equals(disposition, ignoreCase = true) -> {
                    (part.content as? String)?.let { textParts += it }
                }
                else -> {
                    val filename = try {
                        (part as? MimePart)?.fileName?.let { MimeUtility.decodeText(it) }
                    } catch (_: Exception) { null }
                    val isAttachment = Part.ATTACHMENT.equals(disposition, ignoreCase = true) || filename != null
                    if (!isAttachment) return
                    val bytes = part.inputStream.readBytes()
                    val contentType = try {
                        (part.contentType ?: "application/octet-stream").substringBefore(";").trim()
                    } catch (_: Exception) { "application/octet-stream" }
                    val contentId = (part as? MimePart)?.contentID
                    val base64 = Base64.getEncoder().encodeToString(bytes)
                    attachments += BodyAttachment(
                        filename = filename ?: "unnamed-attachment",
                        contentType = contentType.ifEmpty { "application/octet-stream" },
                        size = bytes.size,
                        contentId = contentId,
                        url = "data:$contentType;base64,$base64"
                    )
                }
            }
        }
        walk(message)

        // List-Unsubscribe header powers the one-click unsubscribe button.
        var unsubscribeUrl: String? = null
        var unsubscribeMailto: String? = null
        try {
            val raw = message.getHeader("List-Unsubscribe")?.firstOrNull()
            if (raw != null) {
                val parts = raw.split(",").map { it.trim().removePrefix("<").removeSuffix(">") }
                unsubscribeUrl = parts.firstOrNull { it.startsWith("http", ignoreCase = true) }
                unsubscribeMailto = parts.firstOrNull { it.startsWith("mailto:", ignoreCase = true) }
                if (unsubscribeUrl == null && unsubscribeMailto == null) {
                    unsubscribeUrl = null; unsubscribeMailto = null
                }
            }
        } catch (_: Exception) { /* malformed header — no unsubscribe button */ }

        val html = htmlParts.firstOrNull()
        val text = textParts.firstOrNull()
        val body = when {
            !html.isNullOrBlank() -> html
            !text.isNullOrBlank() -> textToHtml(text)
            else -> ""
        }
        val snippetSource = text?.takeIf { it.isNotBlank() } ?: stripTags(html ?: "")
        return MessageBody(
            snippet = snippetSource.take(100),
            body = body,
            unsubscribeUrl = unsubscribeUrl,
            unsubscribeMailto = unsubscribeMailto,
            attachments = attachments
        )
    }

    private fun textToHtml(text: String): String =
        "<p>${escapeHtml(text).replace("\n", "<br/>")}</p>"

    private fun stripTags(html: String): String =
        html.replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim()

    private fun escapeHtml(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun formatAddresses(addresses: Array<Address>?): String? {
        if (addresses.isNullOrEmpty()) return null
        return addresses.joinToString(", ") { addr ->
            val internet = addr as? InternetAddress
            if (internet == null) addr.toString()
            else if (!internet.personal.isNullOrBlank()) "${internet.personal} <${internet.address}>"
            else internet.address
        }
    }
}
