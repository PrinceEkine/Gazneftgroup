package com.gazneftgroup.backend.scheduled

import com.gazneftgroup.backend.config.FirebaseProvider
import com.gazneftgroup.backend.mail.MailOptions
import com.gazneftgroup.backend.mail.MailService
import com.gazneftgroup.backend.mail.SendEmailRequest
import com.gazneftgroup.backend.mail.SmtpConfig
import com.google.cloud.firestore.SetOptions
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Instant

/**
 * Sends due scheduled drafts every 15 minutes (replaces the Netlify
 * `scheduled-send` function). Unlike the old function it calls the mail
 * sender in-process instead of over HTTP — same outcome, one less hop.
 *
 * The sweep query is single-field on purpose: a compound collectionGroup
 * query would need a composite index, while scheduled drafts are few enough
 * to filter by time in code.
 */
@Component
class ScheduledSendService(
    private val firebase: FirebaseProvider,
    private val mail: MailService
) {

    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "0 */15 * * * *", zone = "UTC")
    fun sendDueDrafts() {
        if (!firebase.isConfigured()) {
            log.warn("[scheduler] Firebase not configured, skipping scheduled-send sweep")
            return
        }
        val nowIso = Instant.now().toString()
        try {
            val db = firebase.db()
            val snap = db.collectionGroup("drafts")
                .whereEqualTo("status", "scheduled")
                .limit(50)
                .get().get()
            val due = snap.documents
                .filter { (it.getString("scheduledAt") ?: "") <= nowIso }
                .take(20)

            var sent = 0
            val errors = mutableListOf<String>()
            for (doc in due) {
                try {
                    val userId = doc.getString("userId")
                        ?: throw IllegalStateException("Draft without userId")
                    val accountId = doc.getString("accountId")
                        ?: throw IllegalStateException("Draft without accountId")
                    val accountSnap = db.collection("users").document(userId)
                        .collection("accounts").document(accountId).get().get()
                    if (!accountSnap.exists()) throw IllegalStateException("Linked mailbox no longer exists")

                    mail.sendEmail(
                        SendEmailRequest(
                            smtpConfig = SmtpConfig(
                                host = accountSnap.getString("smtpHost") ?: "",
                                port = (accountSnap.get("smtpPort") as? Number)?.toInt() ?: 465,
                                user = accountSnap.getString("email") ?: "",
                                pass = accountSnap.getString("password")
                            ),
                            authType = accountSnap.getString("authType"),
                            accessToken = accountSnap.getString("accessToken"),
                            refreshToken = accountSnap.getString("refreshToken"),
                            mailOptions = MailOptions(
                                from = "\"${accountSnap.getString("label") ?: accountSnap.getString("email")}\" <${accountSnap.getString("email")}>",
                                to = doc.getString("to"),
                                replyTo = doc.getString("replyTo"),
                                subject = doc.getString("subject"),
                                html = doc.getString("body")
                            )
                        )
                    )
                    doc.reference.delete().get()
                    sent += 1
                } catch (e: Exception) {
                    // Park failures in the Outbox with the reason instead of retrying blindly.
                    try {
                        doc.reference.set(
                            mapOf(
                                "status" to "queued",
                                "sendError" to (e.message ?: "Scheduled send failed"),
                                "updatedAt" to nowIso
                            ),
                            SetOptions.merge()
                        ).get()
                    } catch (_: Exception) {
                        // Draft vanished mid-send; nothing left to update.
                    }
                    errors += "${doc.id}: ${e.message}"
                }
            }
            log.info("[scheduler] scheduled-send checked=${snap.size()} sent=$sent errors=${errors.size} $errors")
        } catch (e: Exception) {
            log.error("[scheduler] scheduled-send sweep failed", e)
        }
    }
}
