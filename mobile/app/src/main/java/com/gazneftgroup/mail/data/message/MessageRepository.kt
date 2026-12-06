package com.gazneftgroup.mail.data.message

import androidx.paging.ExperimentalPagingApi
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.gazneftgroup.mail.core.common.AppError
import com.gazneftgroup.mail.core.common.AppResult
import com.gazneftgroup.mail.core.common.IoDispatcher
import com.gazneftgroup.mail.core.db.AppDatabase
import com.gazneftgroup.mail.core.db.OutboxEntity
import com.gazneftgroup.mail.core.db.toDomain
import com.gazneftgroup.mail.core.network.FetchMessageBodyRequest
import com.gazneftgroup.mail.core.network.MailApi
import com.gazneftgroup.mail.core.network.MailOptionsDto
import com.gazneftgroup.mail.core.network.SendEmailRequest
import com.gazneftgroup.mail.core.network.UpdateFlagsRequest
import com.gazneftgroup.mail.data.account.AccountRepository
import com.gazneftgroup.mail.domain.model.EmailMessage
import com.gazneftgroup.mail.domain.model.MailFolder
import com.gazneftgroup.mail.domain.model.OutgoingEmail
import com.gazneftgroup.mail.domain.model.QueuedEmail
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MessageRepository @Inject constructor(
    private val api: MailApi,
    private val db: AppDatabase,
    private val accountRepository: AccountRepository,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    private val outboxMutex = Mutex()

    private companion object {
        const val MAX_AUTO_ATTEMPTS = 10
    }

    @OptIn(ExperimentalPagingApi::class)
    fun pagedMessages(
        accountId: String,
        folder: MailFolder,
        query: String = "",
        now: Long = System.currentTimeMillis(),
    ): Flow<PagingData<EmailMessage>> {
        val config = PagingConfig(
            pageSize = 25,
            prefetchDistance = 10,
            initialLoadSize = 25,
            enablePlaceholders = false,
        )
        val pager = when {
            folder is MailFolder.Snoozed -> Pager(config = config) {
                db.messageDao().pagingSnoozed(accountId, now)
            }
            query.isNotBlank() -> {
                val pattern = searchPattern(query)
                Pager(config = config) {
                    db.messageDao().pagingSearch(accountId, folder.wireName, pattern)
                }
            }
            else -> Pager(
                config = config,
                remoteMediator = MessageRemoteMediator(
                    accountId = accountId,
                    folder = folder.wireName,
                    api = api,
                    db = db,
                    accountRepository = accountRepository,
                ),
                pagingSourceFactory = { db.messageDao().pagingSource(accountId, folder.wireName, now) },
            )
        }
        return pager.flow.map { pagingData -> pagingData.map { it.toDomain() } }
    }

    fun searchPattern(raw: String): String {
        val escaped = raw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        return "%$escaped%"
    }

    fun observeMessage(messageId: String): Flow<EmailMessage?> =
        db.messageDao().observeMessage(messageId).map { it?.toDomain() }

    fun observeUnreadCount(accountId: String, folder: MailFolder): Flow<Int> =
        db.messageDao().observeUnreadCount(accountId, folder.wireName, System.currentTimeMillis())

    fun observeSnoozedCount(accountId: String): Flow<Int> =
        db.messageDao().observeSnoozedCount(accountId, System.currentTimeMillis())

    suspend fun setSnoozed(messageId: String, until: Long): Unit = withContext(ioDispatcher) {
        db.messageDao().setSnoozed(messageId, until)
    }

    /** Fetches the full body once and caches it; cached bodies are never refetched. */
    suspend fun ensureBody(message: EmailMessage): AppResult<Unit> = withContext(ioDispatcher) {
        if (message.body.isNotEmpty()) return@withContext AppResult.Success(Unit)
        runApi {
            val response = api.fetchMessageBody(
                FetchMessageBodyRequest(
                    accountId = message.accountId,
                    uid = message.uid,
                    folder = message.folder.wireName,
                )
            )
            check(response.success) { response.error ?: "Body fetch failed" }
            db.messageDao().updateBody(
                id = message.id,
                body = response.body,
                snippet = response.snippet,
                hasAttachments = response.attachments.isNotEmpty(),
            )
        }
    }

    /**
     * Optimistic read-state: Room is updated immediately (UI reacts instantly),
     * the IMAP flag write happens after and is rolled back on failure.
     */
    suspend fun setRead(message: EmailMessage, isRead: Boolean): AppResult<Unit> =
        withContext(ioDispatcher) {
            db.messageDao().updateReadState(message.id, isRead)
            val result = runApi {
                val response = api.updateFlags(
                    UpdateFlagsRequest(
                        accountId = message.accountId,
                        uid = message.uid,
                        flags = listOf("\\Seen"),
                        action = if (isRead) "add" else "remove",
                        folder = message.folder.wireName,
                    )
                )
                check(response.success) { response.error ?: "Flag update failed" }
            }
            if (result is AppResult.Error) {
                db.messageDao().updateReadState(message.id, !isRead)
            }
            result
        }

    /**
     * Sends one message. [idempotencyKey] makes retries safe: the server
     * records each key and refuses to send the same one twice, so a send
     * whose response was lost can be retried without a duplicate email.
     */
    suspend fun send(
        email: OutgoingEmail,
        idempotencyKey: String = java.util.UUID.randomUUID().toString(),
    ): AppResult<String> = withContext(ioDispatcher) {
        runApi {
            val response = api.sendEmail(
                SendEmailRequest(
                    accountId = email.accountId,
                    idempotencyKey = idempotencyKey,
                    mailOptions = MailOptionsDto(
                        to = email.to,
                        subject = email.subject,
                        html = email.body,
                        replyTo = email.replyTo,
                    ),
                )
            )
            check(response.success) { response.error ?: "Send failed" }
            response.messageId.orEmpty()
        }
    }

    // ---------- Outbox queue (local-only, Gmail-style unsent mail) ----------

    fun observeOutbox(accountId: String): Flow<List<QueuedEmail>> =
        db.outboxDao().observeForAccount(accountId).map { list ->
            list.map { it.toQueued() }
        }

    fun observeOutboxCount(accountId: String): Flow<Int> =
        db.outboxDao().observeCount(accountId)

    suspend fun enqueue(email: OutgoingEmail, error: String?, clientKey: String? = null): Long =
        withContext(ioDispatcher) {
            db.outboxDao().insert(
                OutboxEntity(
                    accountId = email.accountId,
                    to = email.to,
                    subject = email.subject,
                    body = email.body,
                    createdAt = System.currentTimeMillis(),
                    lastError = error,
                    attempts = 0,
                    replyTo = email.replyTo,
                    clientKey = clientKey,
                )
            )
        }

    suspend fun deleteQueued(id: Long): Unit = withContext(ioDispatcher) {
        db.outboxDao().delete(id)
    }

    /** Sends one queued message; dequeues on success, records the error otherwise. */
    suspend fun retryQueued(id: Long): AppResult<String> = withContext(ioDispatcher) {
        outboxMutex.withLock {
        val entry = db.outboxDao().all().firstOrNull { it.id == id }
            ?: return@withLock AppResult.Error(AppError.UNKNOWN)
        val result = send(entry.toOutgoing(), entry.sendKey())
        when (result) {
            is AppResult.Success -> db.outboxDao().delete(id)
            is AppResult.Error -> db.outboxDao().recordFailure(id, result.error.userMessage)
        }
        result
        }
    }

    /**
     * Sends everything queued (called by the periodic sync worker).
     * @return number of messages that still failed.
     */
    suspend fun flushOutbox(): Int = withContext(ioDispatcher) {
        // One sender at a time: the worker and a user's "Retry" tap must never
        // send the same entry concurrently.
        outboxMutex.withLock {
        var failures = 0
        for (entry in db.outboxDao().all()) {
            // Stop retrying on its own after MAX_AUTO_ATTEMPTS; the entry stays
            // in the Outbox with its error for the user to retry or discard.
            // Not counted as a failure, so the worker doesn't back off forever on it.
            if (entry.attempts >= MAX_AUTO_ATTEMPTS) continue
            val result = send(entry.toOutgoing(), entry.sendKey())
            when (result) {
                is AppResult.Success -> db.outboxDao().delete(entry.id)
                is AppResult.Error -> {
                    db.outboxDao().recordFailure(entry.id, result.error.userMessage)
                    failures += 1
                }
            }
        }
        failures
        }
    }

    private fun OutboxEntity.toOutgoing() = OutgoingEmail(
        accountId = accountId,
        to = to,
        subject = subject,
        body = body,
        replyTo = replyTo,
    )

    /** Stable per entry: legacy rows without a stored key derive one from id + createdAt. */
    private fun OutboxEntity.sendKey(): String = clientKey ?: "outbox-$id-$createdAt"

    private fun OutboxEntity.toQueued() = QueuedEmail(
        id = id,
        accountId = accountId,
        to = to,
        subject = subject,
        body = body,
        createdAt = createdAt,
        lastError = lastError,
        attempts = attempts,
        replyTo = replyTo,
    )

    private inline fun <T> runApi(block: () -> T): AppResult<T> =
        try {
            AppResult.Success(block())
        } catch (e: IOException) {
            AppResult.Error(AppError.NETWORK, e)
        } catch (e: retrofit2.HttpException) {
            val error = when (e.code()) {
                401, 403 -> AppError.AUTH_EXPIRED
                429 -> AppError.RATE_LIMITED
                in 500..599 -> AppError.SERVER
                else -> AppError.UNKNOWN
            }
            AppResult.Error(error, e)
        } catch (e: Exception) {
            val expired = e.message?.contains("expired", ignoreCase = true) == true
            AppResult.Error(if (expired) AppError.AUTH_EXPIRED else AppError.UNKNOWN, e)
        }
}
