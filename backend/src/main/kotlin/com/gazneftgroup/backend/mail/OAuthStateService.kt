package com.gazneftgroup.backend.mail

import com.gazneftgroup.backend.config.FirebaseProvider
import org.springframework.stereotype.Service
import java.security.SecureRandom
import java.util.Base64

/** A pending OAuth attempt, created by an authenticated user. */
data class OAuthAttempt(
    val uid: String,
    val provider: String,     // "google" | "microsoft"
    val platform: String,     // "web" | "android"
    val webOrigin: String?    // exact origin the popup reports back to (web only)
)

/**
 * Server-side OAuth `state`.
 *
 * The signed-in client asks for an authorization URL; we mint a 256-bit
 * random nonce bound to that user and store it (10-minute life). The provider
 * echoes it to the callback, which consumes it exactly once in a transaction.
 *
 * This is what lets the callback store the tokens directly under the right
 * user without ever handing them to a browser or app: an attacker cannot make
 * a victim's callback succeed (no valid state), and cannot attach their own
 * mailbox to a victim's account (the state names the user who started it).
 *
 * Storage: `oauthStates/{nonce}` — no client rules, so default deny.
 */
/** What the callback learned, waiting for its owner to claim it. */
data class PendingOAuth(val uid: String, val provider: String, val email: String, val name: String)

data class ClaimedOAuth(val info: PendingOAuth, val creds: StoredCredentials)

@Service
class OAuthStateService(private val firebase: FirebaseProvider) {

    private val random = SecureRandom()
    private val nonceRegex = Regex("^[A-Za-z0-9_-]{43}$")

    companion object {
        const val COLLECTION = "oauthStates"
        const val PENDING = "oauthPending"
        private const val TTL_MS = 10 * 60 * 1000L
    }

    fun issue(attempt: OAuthAttempt): String {
        val bytes = ByteArray(32).also(random::nextBytes)
        val nonce = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        firebase.db().collection(COLLECTION).document(nonce).set(
            mapOf(
                "uid" to attempt.uid,
                "provider" to attempt.provider,
                "platform" to attempt.platform,
                "webOrigin" to attempt.webOrigin,
                "expiresAtMs" to System.currentTimeMillis() + TTL_MS
            )
        ).get()
        return nonce
    }

    /** Returns the attempt for [state] and deletes it, or null if unknown, expired or for another provider. */
    fun consume(state: String?, provider: String): OAuthAttempt? {
        if (state == null || !nonceRegex.matches(state)) return null
        val db = firebase.db()
        val ref = db.collection(COLLECTION).document(state)
        return db.runTransaction { tx ->
            val snap = tx.get(ref).get()
            if (!snap.exists()) return@runTransaction null
            tx.delete(ref)
            val expires = (snap.get("expiresAtMs") as? Number)?.toLong() ?: 0L
            if (expires < System.currentTimeMillis()) return@runTransaction null
            if (snap.getString("provider") != provider) return@runTransaction null
            OAuthAttempt(
                uid = snap.getString("uid") ?: return@runTransaction null,
                provider = provider,
                platform = snap.getString("platform") ?: "web",
                webOrigin = snap.getString("webOrigin")
            )
        }.get()
    }

    /**
     * Parks an OAuth result (tokens encrypted, bound to its owner) and
     * returns a single-use claim code. `oauthPending/{code}` — backend only.
     */
    fun park(info: PendingOAuth, creds: StoredCredentials, vault: CredentialVault): String {
        val bytes = ByteArray(32).also(random::nextBytes)
        val code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        firebase.db().collection(PENDING).document(code).set(
            mapOf(
                "uid" to info.uid,
                "provider" to info.provider,
                "email" to info.email,
                "name" to info.name,
                "blob" to vault.encrypt(creds, info.uid, "oauth-pending:$code"),
                "expiresAtMs" to System.currentTimeMillis() + TTL_MS
            )
        ).get()
        return code
    }

    /**
     * Redeems [code] for [callerUid]. Returns null — and leaves the pending
     * result in place for its real owner — when the code is unknown, expired
     * or was issued to a different user.
     */
    fun claim(code: String?, callerUid: String, vault: CredentialVault): ClaimedOAuth? {
        if (code == null || !nonceRegex.matches(code)) return null
        val db = firebase.db()
        val ref = db.collection(PENDING).document(code)
        val snap = db.runTransaction { tx ->
            val doc = tx.get(ref).get()
            if (!doc.exists() || doc.getString("uid") != callerUid) return@runTransaction null
            tx.delete(ref)
            doc
        }.get() ?: return null
        val expires = (snap.get("expiresAtMs") as? Number)?.toLong() ?: 0L
        if (expires < System.currentTimeMillis()) return null
        val info = PendingOAuth(
            uid = callerUid,
            provider = snap.getString("provider") ?: return null,
            email = snap.getString("email") ?: return null,
            name = snap.getString("name").orEmpty()
        )
        val blob = snap.getString("blob") ?: return null
        return ClaimedOAuth(info, vault.decrypt(blob, callerUid, "oauth-pending:$code"))
    }
}
