package com.gazneftgroup.backend.admin

import com.gazneftgroup.backend.config.AdminEndpoint
import com.gazneftgroup.backend.config.AuthAttributes
import com.gazneftgroup.backend.config.FirebaseProvider
import com.google.firebase.auth.AuthErrorCode
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.UserRecord
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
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
import java.time.Instant

/**
 * Staff user management. All routes sit behind [com.gazneftgroup.backend.config.AuthInterceptor].
 * Responses mirror the old Express shapes so the dashboard works unchanged.
 */
@AdminEndpoint
@RestController
@RequestMapping("/api/users")
class UsersController(
    private val firebase: FirebaseProvider,
    private val audit: AuditService,
    private val mailserver: MailServerClient
) {

    private val log = LoggerFactory.getLogger(javaClass)

    /**
     * Cursor-paginated listing straight from Firebase Auth (the identity
     * source of truth). Cursor pagination stays O(page) no matter how many
     * users exist — offset pagination would fall over long before 1M.
     */
    @GetMapping
    fun listUsers(
        @RequestParam(required = false) pageToken: String?,
        @RequestParam(required = false, defaultValue = "50") limit: Int
    ): ResponseEntity<Any> = try {
        val page = firebase.auth().listUsers(pageToken?.takeIf { it.isNotBlank() }, limit.coerceIn(1, 1000))
        ResponseEntity.ok(
            mapOf(
                "users" to page.values.map { userJson(it) },
                "nextPageToken" to page.nextPageToken
            )
        )
    } catch (e: Exception) {
        log.error("[admin-api] listUsers failed", e)
        ResponseEntity.internalServerError().body(mapOf("error" to "Internal error"))
    }

    /** Exact-match search by email. */
    @GetMapping("/lookup")
    fun lookupByEmail(@RequestParam(required = false) email: String?): ResponseEntity<Any> {
        if (email.isNullOrBlank() || !EMAIL_REGEX.matches(email)) {
            return ResponseEntity.badRequest().body(mapOf("error" to "Invalid email"))
        }
        return try {
            val u = firebase.auth().getUserByEmail(email)
            ResponseEntity.ok(mapOf("user" to userJson(u)))
        } catch (e: FirebaseAuthException) {
            if (e.authErrorCode == AuthErrorCode.USER_NOT_FOUND) {
                ResponseEntity.status(404).body(mapOf("error" to "No user with that email"))
            } else {
                log.error("[admin-api] lookup failed", e)
                ResponseEntity.internalServerError().body(mapOf("error" to "Internal error"))
            }
        }
    }

    /**
     * Profile + per-collection usage counts. Uses Firestore COUNT aggregation:
     * the server counts index entries and returns a single number, so this
     * stays cheap even for users with huge mailbox caches.
     */
    @GetMapping("/{uid}")
    fun getUser(@PathVariable uid: String): ResponseEntity<Any> {
        return try {
            val userRecord = firebase.auth().getUser(uid)
            val userDoc = firebase.db().collection("users").document(uid)
            val accountsSnap = userDoc.collection("accounts").get().get()
            val messagesCount = userDoc.collection("messages").count().get().get().count
            val templatesCount = userDoc.collection("templates").count().get().get().count
            val draftsCount = userDoc.collection("drafts").count().get().get().count
            ResponseEntity.ok(
                mapOf(
                    "user" to userJson(userRecord),
                    "usage" to mapOf(
                        "linkedAccounts" to accountsSnap.documents.map { d ->
                            // Never ship credentials to the admin UI — metadata only.
                            mapOf(
                                "id" to d.id,
                                "email" to d.getString("email"),
                                "provider" to d.getString("provider"),
                                "authType" to (d.getString("authType") ?: "password"),
                                "lastSynced" to d.get("lastSynced")
                            )
                        },
                        "cachedMessages" to messagesCount,
                        "templates" to templatesCount,
                        "drafts" to draftsCount
                    )
                )
            )
        } catch (e: FirebaseAuthException) {
            if (e.authErrorCode == AuthErrorCode.USER_NOT_FOUND) {
                ResponseEntity.status(404).body(mapOf("error" to "User not found"))
            } else {
                log.error("[admin-api] getUser failed", e)
                ResponseEntity.internalServerError().body(mapOf("error" to "Internal error"))
            }
        } catch (e: Exception) {
            log.error("[admin-api] getUser failed", e)
            ResponseEntity.internalServerError().body(mapOf("error" to "Internal error"))
        }
    }

    /** Suspend sign-in. */
    @PostMapping("/{uid}/disable")
    fun disableUser(
        @PathVariable uid: String,
        @RequestAttribute(AuthAttributes.ADMIN_UID) adminUid: String,
        @RequestAttribute(AuthAttributes.ADMIN_EMAIL) adminEmail: String?,
        request: HttpServletRequest
    ): ResponseEntity<Any> = try {
        firebase.auth().updateUser(UserRecord.UpdateRequest(uid).setDisabled(true))
        // Kill live sessions too — the mobile/web token refresh will fail immediately.
        firebase.auth().revokeRefreshTokens(uid)
        audit.audit(adminUid, adminEmail, request.remoteAddr, "user.disable", uid)
        ResponseEntity.ok(mapOf("success" to true))
    } catch (e: Exception) {
        log.error("[admin-api] disable failed", e)
        ResponseEntity.internalServerError().body(mapOf("error" to "Internal error"))
    }

    /** Restore sign-in. */
    @PostMapping("/{uid}/enable")
    fun enableUser(
        @PathVariable uid: String,
        @RequestAttribute(AuthAttributes.ADMIN_UID) adminUid: String,
        @RequestAttribute(AuthAttributes.ADMIN_EMAIL) adminEmail: String?,
        request: HttpServletRequest
    ): ResponseEntity<Any> = try {
        firebase.auth().updateUser(UserRecord.UpdateRequest(uid).setDisabled(false))
        audit.audit(adminUid, adminEmail, request.remoteAddr, "user.enable", uid)
        ResponseEntity.ok(mapOf("success" to true))
    } catch (e: Exception) {
        log.error("[admin-api] enable failed", e)
        ResponseEntity.internalServerError().body(mapOf("error" to "Internal error"))
    }

    /** Grant/revoke admin. Body: `{ admin: boolean }`. */
    @PostMapping("/{uid}/admin")
    fun setAdmin(
        @PathVariable uid: String,
        @RequestBody body: Map<String, Any?>,
        @RequestAttribute(AuthAttributes.ADMIN_UID) adminUid: String,
        @RequestAttribute(AuthAttributes.ADMIN_EMAIL) adminEmail: String?,
        request: HttpServletRequest
    ): ResponseEntity<Any> {
        val admin = body["admin"] as? Boolean
            ?: return ResponseEntity.badRequest().body(mapOf("error" to "Body must be { admin: boolean }"))
        if (uid == adminUid && !admin) {
            return ResponseEntity.badRequest().body(mapOf("error" to "You cannot revoke your own admin access"))
        }
        return try {
            val existing = HashMap(firebase.auth().getUser(uid).customClaims ?: emptyMap())
            existing["admin"] = admin
            firebase.auth().setCustomUserClaims(uid, existing)
            audit.audit(adminUid, adminEmail, request.remoteAddr, if (admin) "user.grantAdmin" else "user.revokeAdmin", uid)
            ResponseEntity.ok(mapOf("success" to true))
        } catch (e: Exception) {
            log.error("[admin-api] setAdmin failed", e)
            ResponseEntity.internalServerError().body(mapOf("error" to "Internal error"))
        }
    }

    /**
     * Full GDPR-style erasure: auth record plus the entire `/users/{uid}`
     * document tree (accounts, cached messages, templates, drafts, FCM
     * tokens). recursiveDelete handles arbitrarily large subtrees with its
     * own batching.
     */
    @DeleteMapping("/{uid}")
    fun deleteUser(
        @PathVariable uid: String,
        @RequestAttribute(AuthAttributes.ADMIN_UID) adminUid: String,
        @RequestAttribute(AuthAttributes.ADMIN_EMAIL) adminEmail: String?,
        request: HttpServletRequest
    ): ResponseEntity<Any> {
        if (uid == adminUid) {
            return ResponseEntity.badRequest().body(mapOf("error" to "You cannot delete your own account from here"))
        }
        return try {
            try {
                firebase.auth().deleteUser(uid)
            } catch (e: FirebaseAuthException) {
                if (e.authErrorCode != AuthErrorCode.USER_NOT_FOUND) throw e
            }
            val db = firebase.db()
            db.recursiveDelete(db.collection("users").document(uid)).get()
            // Data that lives outside /users/{uid}: shared drafts, pending
            // OAuth attempts, and any native @gnmail mailbox + its handle.
            for (doc in db.collection("sharedDrafts").whereEqualTo("ownerUid", uid).get().get().documents) {
                doc.reference.delete().get()
            }
            for (collection in listOf("oauthStates", "oauthPending")) {
                for (doc in db.collection(collection).whereEqualTo("uid", uid).get().get().documents) {
                    doc.reference.delete().get()
                }
            }
            for (doc in db.collection("gnmailHandles").whereEqualTo("uid", uid).get().get().documents) {
                if (mailserver.isConfigured()) runCatching { mailserver.deleteMailbox(doc.id) }
                doc.reference.delete().get()
            }
            audit.audit(adminUid, adminEmail, request.remoteAddr, "user.delete", uid)
            ResponseEntity.ok(mapOf("success" to true))
        } catch (e: Exception) {
            log.error("[admin-api] delete failed", e)
            ResponseEntity.internalServerError().body(mapOf("error" to "Internal error"))
        }
    }

    private fun userJson(u: UserRecord): Map<String, Any?> = mapOf(
        "uid" to u.uid,
        "email" to u.email,
        "displayName" to u.displayName,
        "photoURL" to u.photoUrl,
        "disabled" to u.isDisabled,
        "emailVerified" to u.isEmailVerified,
        "isAdmin" to (u.customClaims?.get("admin") == true),
        "createdAt" to u.userMetadata?.creationTimestamp?.let { Instant.ofEpochMilli(it).toString() },
        "lastSignInAt" to u.userMetadata?.lastSignInTimestamp?.let { Instant.ofEpochMilli(it).toString() }
    )

    companion object {
        private val EMAIL_REGEX = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    }
}
