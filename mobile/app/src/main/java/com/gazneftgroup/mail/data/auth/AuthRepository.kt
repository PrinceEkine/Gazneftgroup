package com.gazneftgroup.mail.data.auth

import com.gazneftgroup.mail.core.common.AppError
import com.gazneftgroup.mail.core.common.AppResult
import com.gazneftgroup.mail.core.db.AppDatabase
import com.gazneftgroup.mail.domain.model.AgeBand
import com.gazneftgroup.mail.domain.model.AgeGateState
import com.gazneftgroup.mail.domain.model.UserProfile
import android.util.Log
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.gazneftgroup.mail.core.network.MailApi
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton

sealed interface DeleteAccountOutcome {
    data object Deleted : DeleteAccountOutcome
    /** Cloud data and cache are gone, but the login needs a fresh sign-in to finish deleting. */
    data object DataDeletedLoginExpired : DeleteAccountOutcome
}

/**
 * App sign-in via Firebase Auth. Firebase Auth is horizontally managed by
 * Google and comfortably handles millions of users — no custom auth server
 * to scale or secure.
 */
@Singleton
class AuthRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val db: AppDatabase,
    private val api: MailApi,
) {

    private val exportJson = Json { prettyPrint = true }

    val currentUser: UserProfile?
        get() = auth.currentUser?.let {
            UserProfile(it.uid, it.email.orEmpty(), it.displayName, it.photoUrl?.toString())
        }

    fun observeAuthState(): Flow<UserProfile?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser?.let {
                UserProfile(it.uid, it.email.orEmpty(), it.displayName, it.photoUrl?.toString())
            })
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    suspend fun signIn(email: String, password: String): AppResult<UserProfile> = runAuth {
        auth.signInWithEmailAndPassword(email, password).await()
        ensureProfileDocument()
        registerPushToken()
        requireNotNull(currentUser)
    }

    suspend fun signUp(email: String, password: String): AppResult<UserProfile> = runAuth {
        auth.createUserWithEmailAndPassword(email, password).await()
        ensureProfileDocument()
        registerPushToken()
        requireNotNull(currentUser)
    }

    /** Exchanges a Google ID token (from Credential Manager) for a Firebase session. Creates the user on first use. */
    suspend fun signInWithGoogle(idToken: String): AppResult<UserProfile> = runAuth {
        auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
        ensureProfileDocument()
        registerPushToken()
        requireNotNull(currentUser)
    }

    fun signOut() = auth.signOut()

    /**
     * Signs out and wipes everything this user left on the device: the mail
     * cache and outbox (Room), and this device's push token, so the next
     * person on the phone gets none of the previous user's notifications.
     */
    suspend fun signOutAndClearCache() {
        unregisterPushToken() // needs the session, so before signOut()
        auth.signOut()
        runCatching { withContext(Dispatchers.IO) { db.clearAllTables() } }
    }

    /**
     * Registers this device for new-mail push under the signed-in user.
     * Called after every sign-in: FirebaseMessagingService.onNewToken only
     * fires when the token changes, which usually happens before anyone has
     * signed in, so relying on it alone left most devices unregistered.
     */
    suspend fun registerPushToken() {
        val uid = auth.currentUser?.uid ?: return
        runCatching {
            val token = FirebaseMessaging.getInstance().token.await()
            firestore.collection("users").document(uid)
                .collection("fcmTokens").document(token)
                .set(
                    mapOf("platform" to "android", "updatedAt" to FieldValue.serverTimestamp()),
                    SetOptions.merge(),
                ).await()
        }.onFailure { Log.w(TAG, "Push token registration failed", it) }
    }

    private suspend fun unregisterPushToken() {
        val uid = auth.currentUser?.uid ?: return
        runCatching {
            val token = FirebaseMessaging.getInstance().token.await()
            firestore.collection("users").document(uid)
                .collection("fcmTokens").document(token).delete().await()
            FirebaseMessaging.getInstance().deleteToken().await()
        }.onFailure { Log.w(TAG, "Push token removal failed", it) }
    }

    /** Deletes the Firebase account and signs out. Best-effort on the delete. */
    suspend fun deleteAccountAndSignOut() {
        runCatching { auth.currentUser?.delete()?.await() }
        auth.signOut()
    }

    suspend fun ageGateState(): AgeGateState {
        val user = auth.currentUser ?: return AgeGateState.Unknown
        return try {
            val doc = firestore.collection("users").document(user.uid).get().await()
            when (AgeBand.fromWire(doc.getString("ageBand"))) {
                null -> AgeGateState.NeedsAge
                AgeBand.UNDER_13 -> AgeGateState.Blocked
                AgeBand.ADULT_18_PLUS -> AgeGateState.Verified
                AgeBand.TEEN_13_17 ->
                    if (doc.getBoolean("parentalConsent") == true) AgeGateState.Verified
                    else AgeGateState.NeedsAge
            }
        } catch (e: Exception) {
            Log.w(TAG, "Age gate read failed; asking again", e)
            AgeGateState.NeedsAge
        }
    }

    /** Records the age check. Only the birth year is kept, never the full date of birth. */
    suspend fun saveAgeGate(
        birthYear: Int,
        band: AgeBand,
        parentalConsent: Boolean = false,
        parentEmail: String? = null,
    ) {
        val user = auth.currentUser ?: return
        val fields = buildMap<String, Any?> {
            put("birthYear", birthYear)
            put("ageBand", band.wire)
            put("parentalConsent", parentalConsent)
            put("parentEmail", parentEmail?.trim()?.ifBlank { null })
            put("ageCheckedAt", com.google.firebase.firestore.FieldValue.serverTimestamp())
            put("privacyConsentAt", com.google.firebase.firestore.FieldValue.serverTimestamp())
            put("privacyPolicyVersion", PRIVACY_POLICY_VERSION)
        }.filterValues { it != null }
        firestore.collection("users").document(user.uid)
            .set(fields, SetOptions.merge()).await()
    }

    /**
     * Mirrors the web client: /users/{uid} profile doc used by the admin side.
     * Best-effort: the user is already signed in by the time this runs, so a
     * Firestore hiccup must not be reported as a failed sign-in.
     */
    private suspend fun ensureProfileDocument() {
        val user = auth.currentUser ?: return
        try {
            firestore.collection("users").document(user.uid)
                .set(
                    mapOf(
                        "uid" to user.uid,
                        "email" to user.email,
                        "displayName" to user.displayName,
                        "photoURL" to user.photoUrl?.toString(),
                        "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                    ),
                    SetOptions.merge(),
                ).await()
        } catch (e: Exception) {
            Log.w(TAG, "Profile document write failed; continuing signed in", e)
        }
    }

    /** Everything GNmail holds about the user as JSON. Secrets are replaced with presence flags. */
    suspend fun exportUserDataJson(): String = withContext(Dispatchers.IO) {
        val user = auth.currentUser ?: error("Not signed in")
        val userRef = firestore.collection("users").document(user.uid)
        val profile = userRef.get().await().data.orEmpty()

        suspend fun collection(name: String): List<Map<String, Any?>> =
            userRef.collection(name).get().await().documents.map { snap ->
                snap.data.orEmpty() + ("_id" to snap.id)
            }

        val accounts = collection("accounts").map { doc ->
            doc - "password" - "accessToken" - "refreshToken" +
                ("hasPassword" to doc.containsKey("password")) +
                ("hasOAuthTokens" to (doc.containsKey("accessToken") || doc.containsKey("refreshToken")))
        }
        val element = JsonObject(
            mapOf(
                "exportedAt" to JsonPrimitive(System.currentTimeMillis()),
                "profile" to profile.toJsonElement(),
                "accounts" to JsonArray(accounts.map { it.toJsonElement() }),
                "drafts" to JsonArray(collection("drafts").map { it.toJsonElement() }),
                "templates" to JsonArray(collection("templates").map { it.toJsonElement() }),
            )
        )
        exportJson.encodeToString(JsonObject.serializer(), element)
    }

    private fun Map<String, Any?>.toJsonElement(): JsonObject =
        JsonObject(mapValues { (_, value) -> value.toJsonElement() })

    private fun Any?.toJsonElement(): JsonElement = when (this) {
        null -> JsonNull
        is String -> JsonPrimitive(this)
        is Number -> JsonPrimitive(this)
        is Boolean -> JsonPrimitive(this)
        is Timestamp -> JsonPrimitive(seconds * 1000 + nanoseconds / 1_000_000)
        is Map<*, *> -> JsonObject(
            entries.associate { (key, value) -> key.toString() to value.toJsonElement() }
        )
        is List<*> -> JsonArray(map { it.toJsonElement() })
        else -> JsonPrimitive(toString())
    }

    suspend fun updateDisplayName(name: String) {
        val user = auth.currentUser ?: return
        user.updateProfile(
            UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build()
        ).await()
        firestore.collection("users").document(user.uid)
            .set(mapOf("displayName" to name.trim()), SetOptions.merge()).await()
    }

    /** Deletes every cloud document, then the login, then signs out and wipes the cache. */
    suspend fun deleteAllUserData(): DeleteAccountOutcome = withContext(Dispatchers.IO) {
        val user = auth.currentUser ?: return@withContext DeleteAccountOutcome.Deleted
        val userRef = firestore.collection("users").document(user.uid)
        // Unlink mailboxes through the backend first, so their encrypted
        // credentials are destroyed rather than orphaned.
        runCatching {
            userRef.collection("accounts").get().await().documents.forEach { doc ->
                runCatching { api.deleteAccount(doc.id) }
            }
        }
        listOf("accounts", "drafts", "templates", "messages", "fcmTokens").forEach { collection ->
            var page = userRef.collection(collection).limit(400).get().await()
            while (!page.isEmpty) {
                val batch = firestore.batch()
                page.documents.forEach { batch.delete(it.reference) }
                batch.commit().await()
                page = userRef.collection(collection).limit(400).get().await()
            }
        }
        runCatching { userRef.delete().await() }
        val outcome = try {
            user.delete().await()
            DeleteAccountOutcome.Deleted
        } catch (e: FirebaseAuthException) {
            if (e.errorCode == "ERROR_REQUIRES_RECENT_LOGIN") {
                DeleteAccountOutcome.DataDeletedLoginExpired
            } else throw e
        }
        signOutAndClearCache()
        outcome
    }

    private inline fun <T> runAuth(block: () -> T): AppResult<T> =
        try {
            AppResult.Success(block())
        } catch (e: FirebaseAuthWeakPasswordException) {
            AppResult.Error(AppError.WEAK_PASSWORD, e)
        } catch (e: FirebaseAuthUserCollisionException) {
            AppResult.Error(AppError.EMAIL_IN_USE, e)
        } catch (e: FirebaseAuthInvalidCredentialsException) {
            AppResult.Error(AppError.INVALID_CREDENTIALS, e)
        } catch (e: FirebaseAuthInvalidUserException) {
            AppResult.Error(AppError.INVALID_CREDENTIALS, e)
        } catch (e: FirebaseAuthException) {
            Log.w(TAG, "Auth failed: ${e.errorCode}", e)
            AppResult.Error(AppError.UNKNOWN, e)
        } catch (e: FirebaseNetworkException) {
            AppResult.Error(AppError.OFFLINE, e)
        } catch (e: FirebaseTooManyRequestsException) {
            AppResult.Error(AppError.RATE_LIMITED, e)
        } catch (e: Exception) {
            Log.w(TAG, "Auth failed unexpectedly", e)
            AppResult.Error(AppError.UNKNOWN, e)
        }

    companion object {
        const val TAG = "AuthRepository"
        const val PRIVACY_POLICY_VERSION = "v1-ndpa"
    }
}
