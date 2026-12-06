package com.gazneftgroup.mail.data.account

/**
 * Outcome of the OAuth round trip, from
 * `gnmail://oauth/callback?status=ok&code=…&email=…` or `?status=error&message=…`.
 *
 * The deep link never carries tokens. It carries a single-use claim code the
 * app redeems with the signed-in user's ID token; the backend links the
 * mailbox only if that user started the flow. A forged link therefore links
 * nothing: its code is unknown, or belongs to someone else.
 */
sealed interface OAuthResult {
    data class Linked(val code: String, val email: String) : OAuthResult
    data class Failed(val message: String) : OAuthResult

    companion object {
        private const val GENERIC_ERROR = "Couldn't connect that mailbox. Please try again."
        private const val MAX_TEXT = 200

        private val CODE = Regex("^[A-Za-z0-9_-]{43}$")

        fun parse(status: String?, code: String?, email: String?, message: String?): OAuthResult = when (status) {
            "ok" -> {
                val address = email.orEmpty().trim().take(MAX_TEXT)
                val claim = code.orEmpty().trim()
                if (address.contains('@') && CODE.matches(claim)) Linked(claim, address) else Failed(GENERIC_ERROR)
            }
            "error" -> Failed(message.orEmpty().trim().take(MAX_TEXT).ifEmpty { GENERIC_ERROR })
            else -> Failed(GENERIC_ERROR)
        }
    }
}
