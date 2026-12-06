package com.gazneftgroup.backend.mail

import com.fasterxml.jackson.databind.ObjectMapper
import com.gazneftgroup.backend.config.AppConfig
import com.gazneftgroup.backend.config.FirebaseProvider
import com.google.cloud.firestore.DocumentSnapshot
import com.google.cloud.firestore.FieldValue
import com.google.cloud.firestore.SetOptions
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** The caller does not own an account with that id (or it no longer exists). → 404 */
class AccountNotFoundException(message: String = "Mail account not found") : RuntimeException(message)

/** CREDENTIALS_ENCRYPTION_KEY is missing or malformed. → 503 */
class CredentialsNotConfiguredException(message: String) : RuntimeException(message)

/** Secrets for one mailbox. Never leaves the backend. */
data class StoredCredentials(
    val password: String? = null,
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val expiryDate: Long? = null
)

/** Everything the mail service needs to act on one account, resolved server-side. */
data class ResolvedAccount(
    val id: String,
    val uid: String,
    val email: String,
    val label: String,
    val provider: String,
    val authType: String,
    val imap: ImapConfig,
    val smtp: SmtpConfig,
    val accessToken: String?,
    val refreshToken: String?
)

/**
 * Mailbox credentials, owned by the backend.
 *
 * Layout: the public account document `users/{uid}/accounts/{id}` holds
 * metadata only (email, hosts, label, colour). Secrets live encrypted in
 * `users/{uid}/accounts/{id}/private/credentials`, which Firestore rules
 * close to every client — no app can read or write it, only this service.
 *
 * Encryption: AES-256-GCM with a random 96-bit IV per write. The account path
 * is bound in as associated data, so a ciphertext copied onto another user's
 * account fails to decrypt instead of granting access.
 *
 * Migration: accounts created before this change carry plaintext `password`,
 * `accessToken`, `refreshToken` fields on the account document. On first use
 * they are encrypted into the private document and deleted from the public
 * one (see also `--migrate-credentials` in [CredentialMigrationRunner]).
 */
@Service
class CredentialVault(
    private val firebase: FirebaseProvider,
    private val config: AppConfig,
    private val json: ObjectMapper
) {
    private val log = LoggerFactory.getLogger(javaClass)

    companion object {
        const val PRIVATE_COLLECTION = "private"
        const val CREDENTIALS_DOC = "credentials"
        val LEGACY_SECRET_FIELDS = listOf("password", "accessToken", "refreshToken", "expiryDate")
    }

    private fun accountRef(uid: String, accountId: String) =
        firebase.db().collection("users").document(uid).collection("accounts").document(accountId)

    private fun credentialsRef(uid: String, accountId: String) =
        accountRef(uid, accountId).collection(PRIVATE_COLLECTION).document(CREDENTIALS_DOC)

    // ------------------------------------------------------------- resolve

    /** Loads [accountId] for [uid] with its decrypted credentials, or throws [AccountNotFoundException]. */
    fun resolve(uid: String, accountId: String?): ResolvedAccount {
        if (accountId.isNullOrBlank() || accountId.contains('/')) throw AccountNotFoundException()
        val account = accountRef(uid, accountId).get().get()
        if (!account.exists() || account.getString("ownerUid") != uid) throw AccountNotFoundException()

        val creds = loadCredentials(uid, accountId, account)
        val email = account.getString("email") ?: throw AccountNotFoundException("Mail account has no address")
        val authType = if (account.getString("authType") == "oauth2") "oauth2" else "password"
        return ResolvedAccount(
            id = accountId,
            uid = uid,
            email = email,
            label = account.getString("label") ?: email,
            provider = account.getString("provider") ?: "custom",
            authType = authType,
            imap = ImapConfig(
                host = account.getString("imapHost") ?: "",
                port = (account.get("imapPort") as? Number)?.toInt() ?: 993,
                user = email,
                pass = creds.password
            ),
            smtp = SmtpConfig(
                host = account.getString("smtpHost") ?: "",
                port = (account.get("smtpPort") as? Number)?.toInt() ?: 465,
                user = email,
                pass = creds.password
            ),
            accessToken = creds.accessToken,
            refreshToken = creds.refreshToken
        )
    }

    private fun loadCredentials(uid: String, accountId: String, account: DocumentSnapshot): StoredCredentials {
        val stored = credentialsRef(uid, accountId).get().get()
        val blob = stored.getString("blob")
        if (stored.exists() && blob != null) return decrypt(blob, uid, accountId)

        // Legacy plaintext on the public document: use it, and migrate when we can.
        val legacy = StoredCredentials(
            password = account.getString("password"),
            accessToken = account.getString("accessToken"),
            refreshToken = account.getString("refreshToken"),
            expiryDate = (account.get("expiryDate") as? Number)?.toLong()
        )
        if (legacy == StoredCredentials()) return legacy
        if (keyOrNull() == null) {
            log.warn("[vault] account {}/{} still has plaintext secrets; set CREDENTIALS_ENCRYPTION_KEY to migrate", uid, accountId)
            return legacy
        }
        runCatching { migrate(uid, accountId, legacy) }
            .onFailure { log.error("[vault] migration failed for {}/{}: {}", uid, accountId, it.message) }
        return legacy
    }

    /** Moves legacy plaintext secrets into the encrypted private document. Idempotent. */
    fun migrate(uid: String, accountId: String, legacy: StoredCredentials) {
        save(uid, accountId, legacy)
        val deletes = LEGACY_SECRET_FIELDS.associateWith { FieldValue.delete() }
        accountRef(uid, accountId).update(deletes).get()
        log.info("[vault] migrated plaintext secrets for {}/{}", uid, accountId)
    }

    // ----------------------------------------------------------------- write

    /** Encrypts and stores [creds] for an account. */
    fun save(uid: String, accountId: String, creds: StoredCredentials) {
        credentialsRef(uid, accountId).set(
            mapOf(
                "blob" to encrypt(creds, uid, accountId),
                "updatedAt" to FieldValue.serverTimestamp()
            ),
            SetOptions.merge()
        ).get()
    }

    /**
     * Creates the public account document and its encrypted credentials.
     * Rolls the account document back if the secrets cannot be stored, so a
     * half-created account never appears in the apps.
     */
    fun createAccount(uid: String, fields: Map<String, Any?>, creds: StoredCredentials): String {
        requireKey() // fail before writing anything
        val safeFields = fields.filterKeys { it !in LEGACY_SECRET_FIELDS }.filterValues { it != null } +
            mapOf("ownerUid" to uid, "createdAt" to FieldValue.serverTimestamp())
        val ref = firebase.db().collection("users").document(uid).collection("accounts").add(safeFields).get()
        try {
            save(uid, ref.id, creds)
        } catch (e: Exception) {
            runCatching { ref.delete().get() }
            throw e
        }
        return ref.id
    }

    /** Deletes the credentials and the account document. */
    fun deleteAccount(uid: String, accountId: String) {
        if (accountId.isBlank() || accountId.contains('/')) throw AccountNotFoundException()
        val account = accountRef(uid, accountId).get().get()
        if (!account.exists() || account.getString("ownerUid") != uid) throw AccountNotFoundException()
        credentialsRef(uid, accountId).delete().get()
        accountRef(uid, accountId).delete().get()
    }

    // ---------------------------------------------------------------- crypto

    private fun keyOrNull(): SecretKeySpec? {
        val raw = config.credentialsEncryptionKey ?: return null
        val bytes = runCatching { Base64.getDecoder().decode(raw.trim()) }.getOrNull()
        if (bytes == null || bytes.size != 32) return null
        return SecretKeySpec(bytes, "AES")
    }

    private fun requireKey(): SecretKeySpec = keyOrNull() ?: throw CredentialsNotConfiguredException(
        "Set CREDENTIALS_ENCRYPTION_KEY (base64 of 32 random bytes) to store mail credentials"
    )

    internal fun encrypt(creds: StoredCredentials, uid: String, accountId: String): String =
        CredentialCipher(requireKey(), json).encrypt(creds, uid, accountId)

    internal fun decrypt(blob: String, uid: String, accountId: String): StoredCredentials =
        CredentialCipher(requireKey(), json).decrypt(blob, uid, accountId)
}

/**
 * AES-256-GCM for one credential blob. Separate from [CredentialVault] so it
 * can be unit-tested without Firebase. Format: `v1:` + base64(iv ‖ ciphertext‖tag),
 * with the owning account path as associated data.
 */
class CredentialCipher(private val key: SecretKeySpec, private val json: ObjectMapper) {
    private val random = SecureRandom()

    companion object {
        private const val PREFIX = "v1:"
        fun aad(uid: String, accountId: String) = "gnmail:creds:v1:$uid:$accountId".toByteArray(Charsets.UTF_8)
    }

    fun encrypt(creds: StoredCredentials, uid: String, accountId: String): String {
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        cipher.updateAAD(aad(uid, accountId))
        val ct = cipher.doFinal(json.writeValueAsBytes(creds))
        return PREFIX + Base64.getEncoder().encodeToString(iv + ct)
    }

    /** @throws javax.crypto.AEADBadTagException when the blob was altered or belongs to another account. */
    fun decrypt(blob: String, uid: String, accountId: String): StoredCredentials {
        require(blob.startsWith(PREFIX)) { "Unknown credential format" }
        val bytes = Base64.getDecoder().decode(blob.removePrefix(PREFIX))
        require(bytes.size > 12 + 16) { "Credential blob is truncated" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(aad(uid, accountId))
        val plain = cipher.doFinal(bytes, 12, bytes.size - 12)
        return json.readValue(plain, StoredCredentials::class.java)
    }
}
