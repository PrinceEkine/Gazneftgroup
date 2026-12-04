package com.gazneftgroup.mail.data.account

import com.gazneftgroup.mail.core.common.IoDispatcher
import com.gazneftgroup.mail.core.network.ImapConfigDto
import com.gazneftgroup.mail.core.network.MailApi
import com.gazneftgroup.mail.core.network.SimpleSuccessResponse
import com.gazneftgroup.mail.core.network.SmtpConfigDto
import com.gazneftgroup.mail.core.network.TestConnectionConfig
import com.gazneftgroup.mail.core.network.TestConnectionRequest
import com.gazneftgroup.mail.domain.model.AuthType
import com.gazneftgroup.mail.domain.model.EmailAccount
import com.gazneftgroup.mail.domain.model.ProviderPresets
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ConnectionTest {
    data object Ok : ConnectionTest
    data class Failed(val message: String) : ConnectionTest
}

/**
 * Linked email accounts, stored under /users/{uid}/accounts in Firestore —
 * the same documents the web client writes, so accounts added on web appear
 * on mobile instantly via snapshot listeners.
 */
@Singleton
class AccountRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val api: MailApi,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    private val json = Json { ignoreUnknownKeys = true }

    private fun requireUid(): String =
        auth.currentUser?.uid ?: error("Not signed in")

    fun observeAccounts(): Flow<List<EmailAccount>> = callbackFlow {
        val registration = firestore.collection("users")
            .document(requireUid())
            .collection("accounts")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                trySend(snapshot?.documents.orEmpty().mapNotNull { it.toAccount() })
            }
        awaitClose { registration.remove() }
    }.flowOn(ioDispatcher)

    suspend fun getAccount(accountId: String): EmailAccount? =
        firestore.collection("users").document(requireUid())
            .collection("accounts").document(accountId)
            .get().await().toAccount()

    /**
     * Wire credentials for the IMAP/SMTP proxy. Secrets are read on demand and
     * never cached in Room or held in memory beyond the request.
     */
    suspend fun getCredentials(accountId: String): AccountCredentials? {
        val doc = firestore.collection("users").document(requireUid())
            .collection("accounts").document(accountId)
            .get().await()
        val account = doc.toAccount() ?: return null
        return AccountCredentials(
            imap = ImapConfigDto(
                host = account.imapHost,
                port = account.imapPort,
                user = account.email,
                pass = doc.getString("password"),
            ),
            smtp = SmtpConfigDto(
                host = account.smtpHost,
                port = account.smtpPort,
                user = account.email,
                pass = doc.getString("password"),
            ),
            authType = if (account.authType == AuthType.OAUTH2) "oauth2" else "password",
            accessToken = doc.getString("accessToken"),
            refreshToken = doc.getString("refreshToken"),
            fromAddress = account.email,
        )
    }

    suspend fun deleteAccount(accountId: String) {
        firestore.collection("users").document(requireUid())
            .collection("accounts").document(accountId)
            .delete().await()
    }

    /** Saves a manually-entered account. Same document shape the web client writes. */
    suspend fun addManualAccount(
        email: String,
        label: String,
        provider: String,
        imapHost: String,
        imapPort: Int,
        smtpHost: String,
        smtpPort: Int,
        password: String,
        color: String,
    ): String = withContext(ioDispatcher) {
        val uid = requireUid()
        val doc = firestore.collection("users").document(uid)
            .collection("accounts")
            .add(
                mapOf(
                    "ownerUid" to uid,
                    "email" to email.trim(),
                    "label" to label.ifBlank { email.trim() },
                    "provider" to provider,
                    "authType" to "password",
                    "password" to password,
                    "imapHost" to imapHost.trim(),
                    "imapPort" to imapPort,
                    "smtpHost" to smtpHost.trim(),
                    "smtpPort" to smtpPort,
                    "color" to color,
                    "createdAt" to Instant.now().toString(),
                )
            ).await()
        doc.id
    }

    /** Saves an account connected via Google/Microsoft OAuth. */
    suspend fun addOAuthAccount(result: OAuthResult): String = withContext(ioDispatcher) {
        val uid = requireUid()
        val preset = when (result.provider) {
            "google" -> ProviderPresets.Gmail
            else -> ProviderPresets.Outlook
        }
        // Explicit nulls would fail the Firestore security rules; the web SDK drops them.
        val fields = buildMap<String, Any?> {
            put("ownerUid", uid)
            put("email", result.email)
            put("label", ProviderPresets.defaultLabel(preset, result.displayName))
            put("provider", preset.id)
            put("authType", "oauth2")
            put("accessToken", result.accessToken)
            put("refreshToken", result.refreshToken)
            put("expiryDate", result.expiryDate)
            put("imapHost", preset.imapHost)
            put("imapPort", preset.imapPort)
            put("smtpHost", preset.smtpHost)
            put("smtpPort", preset.smtpPort)
            put("color", preset.colorHex)
            put("createdAt", Instant.now().toString())
        }.filterValues { it != null }
        val doc = firestore.collection("users").document(uid)
            .collection("accounts")
            .add(fields).await()
        doc.id
    }

    suspend fun testConnection(
        host: String,
        port: Int,
        user: String,
        pass: String,
        type: String,
    ): ConnectionTest = withContext(ioDispatcher) {
        try {
            val response = api.testConnection(
                TestConnectionRequest(
                    config = TestConnectionConfig(host.trim(), port, user.trim(), pass),
                    type = type,
                )
            )
            if (response.success) ConnectionTest.Ok
            else ConnectionTest.Failed("Connection failed — check the host, port and app password.")
        } catch (e: IOException) {
            ConnectionTest.Failed("Can't reach GNmail. Check your connection and try again.")
        } catch (e: retrofit2.HttpException) {
            ConnectionTest.Failed(serverErrorMessage(e) ?: "Connection failed — check the host, port and app password.")
        } catch (e: Exception) {
            ConnectionTest.Failed(e.message ?: "Connection failed.")
        }
    }

    private fun serverErrorMessage(e: retrofit2.HttpException): String? = runCatching {
        val body = e.response()?.errorBody()?.string().orEmpty()
        if (body.isBlank()) return null
        json.decodeFromString<SimpleSuccessResponse>(body).error
    }.getOrNull()

    private fun DocumentSnapshot.toAccount(): EmailAccount? {
        if (!exists()) return null
        return EmailAccount(
            id = id,
            ownerUid = getString("ownerUid") ?: return null,
            email = getString("email") ?: return null,
            provider = getString("provider") ?: "custom",
            imapHost = getString("imapHost") ?: "",
            imapPort = (getLong("imapPort") ?: 993L).toInt(),
            smtpHost = getString("smtpHost") ?: "",
            smtpPort = (getLong("smtpPort") ?: 465L).toInt(),
            label = getString("label") ?: getString("email").orEmpty(),
            color = getString("color") ?: "#0EA5E9",
            authType = if (getString("authType") == "oauth2") AuthType.OAUTH2 else AuthType.PASSWORD,
            lastSynced = getTimestamp("lastSynced")?.toDate()?.time,
        )
    }
}

data class AccountCredentials(
    val imap: ImapConfigDto,
    val smtp: SmtpConfigDto,
    val authType: String,
    val accessToken: String?,
    val refreshToken: String?,
    val fromAddress: String,
)
