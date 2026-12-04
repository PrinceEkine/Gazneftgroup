package com.gazneftgroup.mail.data.account

import android.util.Base64
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Per-request OAuth nonce store (M-2 fix). The app issues an unguessable
 * nonce before opening the browser; the backend echoes it back through the
 * OAuth `state` round-trip, and the callback screen consumes it. A deeplink
 * fired by any other app can't guess the outstanding nonce, so injected
 * tokens are rejected. Single-use and process-local by design.
 */
@Singleton
class OAuthStateStore @Inject constructor() {
    private val random = SecureRandom()

    @Volatile
    private var pending: String? = null

    /** Issues a fresh nonce, replacing any outstanding one. */
    @Synchronized
    fun issue(): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        val nonce = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        pending = nonce
        return nonce
    }

    /**
     * True only when [candidate] equals the outstanding nonce. Consumes it:
     * every nonce works exactly once.
     */
    @Synchronized
    fun consume(candidate: String?): Boolean {
        if (candidate.isNullOrEmpty()) return false
        val expected = pending ?: return false
        pending = null
        if (expected.length != candidate.length) return false
        var diff = 0
        for (i in expected.indices) diff = diff or (expected[i].code xor candidate[i].code)
        return diff == 0
    }
}
