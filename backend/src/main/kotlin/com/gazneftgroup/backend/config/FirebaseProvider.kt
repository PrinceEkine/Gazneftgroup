package com.gazneftgroup.backend.config

import com.google.auth.oauth2.GoogleCredentials
import com.google.cloud.firestore.Firestore
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.cloud.FirestoreClient
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.io.ByteArrayInputStream

/** Thrown when a Firebase-backed route is hit without server credentials. */
class FirebaseNotConfiguredException(message: String) : RuntimeException(message)

/**
 * Lazy Firebase Admin holder. firebase-admin bypasses Firestore security rules
 * by design, so every route using it MUST sit behind [AdminAuthFilter].
 *
 * Initialization is lazy (unlike the old Node module, which crashed at boot
 * without credentials) so the mail proxy and health checks work on machines
 * that only run the public API. Admin routes answer 503 until credentials
 * exist.
 *
 * Credentials: `FIREBASE_SERVICE_ACCOUNT_JSON` (inline JSON, for platforms
 * without file mounts) wins; otherwise Application Default Credentials
 * (`GOOGLE_APPLICATION_CREDENTIALS` file, or the platform on Cloud Run/GCE).
 */
@Component
class FirebaseProvider(private val config: AppConfig) {

    private val log = LoggerFactory.getLogger(javaClass)
    private val lock = Any()

    @Volatile
    private var app: FirebaseApp? = null

    fun auth(): FirebaseAuth = FirebaseAuth.getInstance(firebaseApp())

    /**
     * Named-database rule: the clients read/write a NON-default Firestore
     * database, so we must open that same database id or we would see an
     * empty project (zero accounts, zero audit history).
     */
    fun db(): Firestore = FirestoreClient.getFirestore(firebaseApp(), config.firestoreDatabaseId)

    fun isConfigured(): Boolean = try {
        firebaseApp()
        true
    } catch (e: FirebaseNotConfiguredException) {
        log.debug("Firebase not configured: {}", e.message)
        false
    }

    private fun firebaseApp(): FirebaseApp {
        app?.let { return it }
        synchronized(lock) {
            app?.let { return it }
            FirebaseApp.getApps().firstOrNull()?.let {
                log.info("[admin-api] using Firestore database \"${config.firestoreDatabaseId}\"")
                app = it
                return it
            }
            val inlineJson = config.firebaseServiceAccountJson
            val credentials = if (inlineJson != null) {
                GoogleCredentials.fromStream(ByteArrayInputStream(inlineJson.toByteArray(Charsets.UTF_8)))
            } else {
                try {
                    GoogleCredentials.getApplicationDefault()
                } catch (e: Exception) {
                    throw FirebaseNotConfiguredException(
                        "Set FIREBASE_SERVICE_ACCOUNT_JSON or GOOGLE_APPLICATION_CREDENTIALS to use the admin API"
                    )
                }
            }
            val options = FirebaseOptions.builder().setCredentials(credentials).build()
            val created = FirebaseApp.initializeApp(options)
            log.info("[admin-api] using Firestore database \"${config.firestoreDatabaseId}\"")
            app = created
            return created
        }
    }
}
