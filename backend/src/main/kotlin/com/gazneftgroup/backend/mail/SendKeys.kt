package com.gazneftgroup.backend.mail

import com.gazneftgroup.backend.config.FirebaseProvider
import com.google.cloud.Timestamp
import com.google.cloud.firestore.DocumentReference
import org.springframework.stereotype.Service
import java.util.concurrent.TimeUnit

/**
 * Exactly-once guard for sends that carry an idempotency key.
 *
 * `users/{uid}/sendKeys/{key}` is created atomically before sending
 * (`create` fails if it exists), marked `sent` after the provider accepts the
 * message, and deleted if the send fails. A retry with the same key therefore
 * either sends (first time / after a failure), returns "already sent", or —
 * if a previous attempt died mid-send — refuses and asks the user to check
 * Sent, rather than risking a duplicate.
 *
 * `expireAt` is for a Firestore TTL policy on the `sendKeys` collection group
 * (7 days); without the policy the documents are simply small leftovers.
 * Clients have no rules for this collection (default deny).
 */
@Service
class SendKeys(private val firebase: FirebaseProvider) {

    enum class Reservation { RESERVED, ALREADY_SENT, IN_FLIGHT }

    fun ref(uid: String, key: String): DocumentReference =
        firebase.db().collection("users").document(uid).collection("sendKeys").document(key)

    fun reserve(ref: DocumentReference): Reservation {
        return try {
            ref.create(
                mapOf(
                    "state" to "sending",
                    "at" to Timestamp.now(),
                    "expireAt" to Timestamp.ofTimeSecondsAndNanos(
                        Timestamp.now().seconds + TimeUnit.DAYS.toSeconds(7), 0
                    )
                )
            ).get()
            Reservation.RESERVED
        } catch (e: Exception) {
            val existing = ref.get().get()
            if (!existing.exists()) {
                // Lost a race with a release; treat as in flight to stay safe.
                Reservation.IN_FLIGHT
            } else if (existing.getString("state") == "sent") {
                Reservation.ALREADY_SENT
            } else {
                Reservation.IN_FLIGHT
            }
        }
    }

    fun markSent(ref: DocumentReference) {
        runCatching { ref.update("state", "sent").get() }
    }

    fun release(ref: DocumentReference) {
        runCatching { ref.delete().get() }
    }
}
