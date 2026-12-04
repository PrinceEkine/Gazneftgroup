package com.gazneftgroup.backend.admin

import com.google.cloud.firestore.FieldValue
import com.gazneftgroup.backend.config.FirebaseProvider
import org.springframework.stereotype.Service

/**
 * Append-only audit trail of every privileged action. Non-negotiable in an
 * admin surface: when a user account is disabled or deleted, you must be able
 * to answer who did it, when, and to whom.
 */
@Service
class AuditService(private val firebase: FirebaseProvider) {

    fun audit(adminUid: String?, adminEmail: String?, ip: String?, action: String, targetUid: String?) {
        firebase.db().collection("adminAuditLog").add(
            mapOf(
                "action" to action,
                "targetUid" to targetUid,
                "actorUid" to (adminUid ?: "unknown"),
                "actorEmail" to (adminEmail ?: "unknown"),
                "ip" to ip,
                "at" to FieldValue.serverTimestamp()
            )
        ).get()
    }
}
