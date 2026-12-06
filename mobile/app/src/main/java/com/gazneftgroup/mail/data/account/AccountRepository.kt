package com.gazneftgroup.mail.data.account

import com.gazneftgroup.mail.core.common.IoDispatcher
import com.gazneftgroup.mail.core.network.AddAccountRequest
import com.gazneftgroup.mail.core.network.MailApi
import com.gazneftgroup.mail.core.network.SimpleSuccessResponse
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
 * Linked email accounts. The app reads account METADATA from Firestore
 * (/users/{uid}/accounts, written by the backend) so accounts added on web
 * appear here instantly. Secrets live only on the backend: adding and
 * removing accounts goes through the API.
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

    /** Unlinks a mailbox on the server, which also destroys its stored credentials. */
    suspend fun deleteAccount(accountId: String) = withContext(ioDispatcher) {
        api.deleteAccount(accountId)
        Unit
    }

    /**
     * Links a manually-entered account. The password goes to the backend once
     * over TLS; the server tests IMAP + SMTP, encrypts it, and creates the
     * account document. It is never written to Firestore by the app and the
     * app can never read it back.
     */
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
        try {
            val response = api.addAccount(
                AddAccountRequest(
                    email = email.trim(),
                    label = label.ifBlank { email.trim() },
                    provider = provider,
                    imapHost = imapHost.trim(),
                    imapPort = imapPort,
                    smtpHost = smtpHost.trim(),
                    smtpPort = smtpPort,
                    password = password,
                    color = color,
                )
            )
            response.accountId ?: error(response.error ?: "Could not save the account")
        } catch (e: retrofit2.HttpException) {
            error(serverErrorMessage(e) ?: "Could not save the account")
        }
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
