package com.gazneftgroup.backend.admin

import com.gazneftgroup.backend.config.AdminAuthFilter
import com.gazneftgroup.backend.config.AppConfig
import com.gazneftgroup.backend.config.FirebaseProvider
import com.google.cloud.firestore.FieldValue
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestAttribute
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * Native `@gnmail` mailbox provisioning. Behind [AdminAuthFilter].
 */
@RestController
@RequestMapping("/api/provision")
class ProvisionController(
    private val firebase: FirebaseProvider,
    private val audit: AuditService,
    private val mailserver: MailServerClient,
    private val config: AppConfig
) {

    private val log = LoggerFactory.getLogger(javaClass)

    companion object {
        private val HANDLE_REGEX = Regex("^[a-z0-9](?:[a-z0-9.]*[a-z0-9])?$")
        private val RESERVED = setOf("admin", "root", "postmaster", "abuse", "support", "info", "noreply", "gnmail")
    }

    /**
     * Creates the user's private mailbox on OUR mail server and links it as a
     * `provider: "gnmail"` account under `/users/{uid}/accounts` — the web and
     * Android apps pick it up through their existing account listeners with
     * zero client changes.
     *
     * The handle registry (`/gnmailHandles/{handle}`) makes uniqueness atomic:
     * two concurrent claims race on a create() of the same doc ID and exactly
     * one wins, regardless of how many API replicas are running.
     */
    @PostMapping("/gnmail")
    fun provision(
        @RequestBody body: Map<String, Any?>,
        @RequestAttribute(AdminAuthFilter.ATTR_ADMIN_UID) adminUid: String,
        @RequestAttribute(AdminAuthFilter.ATTR_ADMIN_EMAIL) adminEmail: String?,
        request: HttpServletRequest
    ): ResponseEntity<Any> {
        val uid = body["uid"] as? String
        val handle = body["handle"] as? String
        if (uid.isNullOrBlank() || handle == null || handle.length !in 3..30 || !HANDLE_REGEX.matches(handle)) {
            return ResponseEntity.badRequest()
                .body(mapOf("error" to "Invalid handle: lowercase letters, digits, single dots"))
        }
        if (handle in RESERVED) {
            return ResponseEntity.status(409).body(mapOf("error" to "That handle is reserved"))
        }
        if (!mailserver.isConfigured()) {
            return ResponseEntity.status(503).body(mapOf("error" to "GNmail mail server is not configured yet"))
        }
        return try {
            val userRecord = try {
                firebase.auth().getUser(uid)
            } catch (e: Exception) {
                return ResponseEntity.status(404).body(mapOf("error" to "User not found"))
            }
            val address = "$handle@${mailserver.domain}"
            val registryRef = firebase.db().collection("gnmailHandles").document(handle)

            // Atomic claim — throws when someone else owns the handle.
            try {
                registryRef.create(
                    mapOf("uid" to uid, "claimedAt" to FieldValue.serverTimestamp())
                ).get()
            } catch (e: Exception) {
                log.info("[admin-api] handle claim race lost for {}: {}", handle, e.message)
                return ResponseEntity.status(409).body(mapOf("error" to "That handle is already taken"))
            }

            val mailboxPassword = mailserver.generateMailboxPassword()
            try {
                mailserver.createMailbox(handle, mailboxPassword, userRecord.displayName)
            } catch (e: Exception) {
                registryRef.delete() // roll back the claim
                throw e
            }

            // Link the mailbox as a normal account doc; clients treat
            // provider:"gnmail" like "custom" (plain IMAP/SMTP) but can badge
            // it as a native address.
            val accountRef = firebase.db()
                .collection("users").document(uid)
                .collection("accounts")
                .add(
                    mapOf(
                        "ownerUid" to uid,
                        "email" to address,
                        "provider" to "gnmail",
                        "authType" to "password",
                        "password" to mailboxPassword,
                        "imapHost" to config.gnmailImapHost,
                        "imapPort" to config.gnmailImapPort,
                        "smtpHost" to config.gnmailSmtpHost,
                        "smtpPort" to config.gnmailSmtpPort,
                        "label" to "GNmail · $address",
                        "color" to "#0EA5E9",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).get()

            audit.audit(adminUid, adminEmail, request.remoteAddr, "gnmail.provision", uid)
            ResponseEntity.ok(mapOf("success" to true, "address" to address, "accountId" to accountRef.id))
        } catch (e: Exception) {
            log.error("[admin-api] provision failed", e)
            ResponseEntity.internalServerError().body(mapOf("error" to (e.message ?: "Internal error")))
        }
    }

    /** Decommissions a native mailbox. */
    @DeleteMapping("/gnmail/{handle}")
    fun deprovision(
        @PathVariable handle: String,
        @RequestAttribute(AdminAuthFilter.ATTR_ADMIN_UID) adminUid: String,
        @RequestAttribute(AdminAuthFilter.ATTR_ADMIN_EMAIL) adminEmail: String?,
        request: HttpServletRequest
    ): ResponseEntity<Any> {
        if (handle.length !in 3..30 || !HANDLE_REGEX.matches(handle)) {
            return ResponseEntity.badRequest().body(mapOf("error" to "Invalid handle"))
        }
        return try {
            val registry = firebase.db().collection("gnmailHandles").document(handle).get().get()
            if (!registry.exists()) {
                return ResponseEntity.status(404).body(mapOf("error" to "Handle not found"))
            }
            val ownerUid = registry.getString("uid") ?: ""

            mailserver.deleteMailbox(handle)
            registry.reference.delete()

            val accounts = firebase.db()
                .collection("users").document(ownerUid)
                .collection("accounts")
                .whereEqualTo("email", "$handle@${mailserver.domain}")
                .get().get()
            for (doc in accounts.documents) doc.reference.delete()

            audit.audit(adminUid, adminEmail, request.remoteAddr, "gnmail.deprovision", ownerUid)
            ResponseEntity.ok(mapOf("success" to true))
        } catch (e: Exception) {
            log.error("[admin-api] deprovision failed", e)
            ResponseEntity.internalServerError().body(mapOf("error" to (e.message ?: "Internal error")))
        }
    }
}
