package com.gazneftgroup.backend.scheduled

import com.gazneftgroup.backend.config.FirebaseProvider
import com.gazneftgroup.backend.mail.CredentialVault
import com.gazneftgroup.backend.mail.MailOptions
import com.gazneftgroup.backend.mail.MailService
import com.google.cloud.firestore.DocumentReference
import com.google.cloud.firestore.Query
import com.google.cloud.firestore.SetOptions
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Instant

/**
 * Sends due scheduled drafts every 15 minutes.
 *
 * Exactly-once intent: before sending, a draft is CLAIMED in a transaction
 * (`scheduled` → `sending`). Only the instance whose transaction wins sends
 * it, so two backend replicas — or a sweep overlapping a slow previous one —
 * cannot both send. After a send the draft is deleted; if that delete fails
 * it stays `sending` and is never picked up again as `scheduled`.
 *
 * A draft stuck in `sending` (the process died mid-send) is parked in the
 * Outbox with a warning after 30 minutes instead of being retried, because
 * the provider may already have delivered it. The user decides.
 *
 * Due drafts are queried by time (`scheduledAt <= now`), oldest first, so
 * future drafts can no longer crowd due ones out of the batch. This needs
 * the composite index in `firestore.indexes.json`.
 */
@Component
class ScheduledSendService(
    private val firebase: FirebaseProvider,
    private val mail: MailService,
    private val vault: CredentialVault
) {

    private val log = LoggerFactory.getLogger(javaClass)

    companion object {
        private const val BATCH = 25
        private const val STUCK_AFTER_MS = 30 * 60 * 1000L
    }

    @Scheduled(cron = "0 */15 * * * *", zone = "UTC")
    fun sendDueDrafts() {
        if (!firebase.isConfigured()) {
            log.warn("[scheduler] Firebase not configured, skipping scheduled-send sweep")
            return
        }
        try {
            parkStuckSends()
            sendBatch()
        } catch (e: Exception) {
            log.error("[scheduler] scheduled-send sweep failed", e)
        }
    }

    private fun sendBatch() {
        val db = firebase.db()
        val nowIso = Instant.now().toString()
        val due = db.collectionGroup("drafts")
            .whereEqualTo("status", "scheduled")
            .whereLessThanOrEqualTo("scheduledAt", nowIso)
            .orderBy("scheduledAt", Query.Direction.ASCENDING)
            .limit(BATCH)
            .get().get().documents

        var sent = 0
        val errors = mutableListOf<String>()
        for (doc in due) {
            if (!claim(doc.reference)) continue // another instance has it
            try {
                val userId = doc.getString("userId") ?: throw IllegalStateException("Draft without userId")
                // The draft must live under its owner's tree; never trust a
                // userId field that points somewhere else.
                val pathOwner = doc.reference.parent.parent?.id
                if (pathOwner != userId) throw IllegalStateException("Draft owner mismatch")
                val account = vault.resolve(userId, doc.getString("accountId"))
                mail.sendEmail(
                    mail.sendRequestFor(
                        account,
                        MailOptions(
                            to = doc.getString("to"),
                            replyTo = doc.getString("replyTo"),
                            subject = doc.getString("subject"),
                            html = doc.getString("body")
                        )
                    )
                )
                sent += 1
                runCatching { doc.reference.delete().get() }
                    .onFailure { log.error("[scheduler] sent {} but could not delete it: {}", doc.id, it.message) }
            } catch (e: Exception) {
                park(doc.reference, e.message ?: "Scheduled send failed")
                errors += "${doc.id}: ${e.message}"
            }
        }
        log.info("[scheduler] scheduled-send due=${due.size} sent=$sent errors=${errors.size} $errors")
    }

    /** `scheduled` → `sending`, atomically. False if someone else claimed it first. */
    private fun claim(ref: DocumentReference): Boolean = try {
        firebase.db().runTransaction { tx ->
            val snap = tx.get(ref).get()
            if (!snap.exists() || snap.getString("status") != "scheduled") return@runTransaction false
            tx.update(ref, mapOf("status" to "sending", "claimedAtMs" to System.currentTimeMillis()))
            true
        }.get()
    } catch (e: Exception) {
        log.warn("[scheduler] claim failed for {}: {}", ref.id, e.message)
        false
    }

    private fun park(ref: DocumentReference, reason: String) {
        runCatching {
            ref.set(
                mapOf("status" to "queued", "sendError" to reason, "updatedAt" to Instant.now().toString()),
                SetOptions.merge()
            ).get()
        }
    }

    private fun parkStuckSends() {
        val cutoff = System.currentTimeMillis() - STUCK_AFTER_MS
        val stuck = firebase.db().collectionGroup("drafts")
            .whereEqualTo("status", "sending")
            .limit(BATCH)
            .get().get().documents
            .filter { ((it.get("claimedAtMs") as? Number)?.toLong() ?: 0L) < cutoff }
        for (doc in stuck) {
            park(doc.reference, "This scheduled send was interrupted. Check your Sent folder before retrying — it may already have gone out.")
        }
    }
}
