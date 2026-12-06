package com.gazneftgroup.backend.admin

import com.gazneftgroup.backend.config.FirebaseProvider
import com.gazneftgroup.backend.mail.CredentialVault
import com.gazneftgroup.backend.mail.StoredCredentials
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.boot.ExitCodeGenerator
import org.springframework.boot.SpringApplication
import org.springframework.context.ApplicationContext
import org.springframework.stereotype.Component
import kotlin.system.exitProcess

/**
 * One-off migration: moves every plaintext mailbox secret left on account
 * documents into the encrypted vault. Inert on normal boots; runs only with
 * `--migrate-credentials` (needs CREDENTIALS_ENCRYPTION_KEY and Firebase
 * service credentials):
 *
 *   java -jar build/libs/gnmail-backend-1.0.0.jar --migrate-credentials
 *
 * Safe to re-run: accounts without plaintext fields are skipped. Accounts are
 * also migrated lazily on first use, so running this is about closing the
 * exposure window, not about correctness.
 */
@Component
class CredentialMigrationRunner(
    private val firebase: FirebaseProvider,
    private val vault: CredentialVault,
    private val context: ApplicationContext
) : ApplicationRunner {

    override fun run(args: ApplicationArguments) {
        if (!args.containsOption("migrate-credentials")) return
        var migrated = 0
        var failed = 0
        val accounts = firebase.db().collectionGroup("accounts").get().get().documents
        for (doc in accounts) {
            val legacy = StoredCredentials(
                password = doc.getString("password"),
                accessToken = doc.getString("accessToken"),
                refreshToken = doc.getString("refreshToken"),
                expiryDate = (doc.get("expiryDate") as? Number)?.toLong()
            )
            if (legacy == StoredCredentials()) continue
            val uid = doc.reference.parent.parent?.id ?: continue
            try {
                vault.migrate(uid, doc.id, legacy)
                migrated++
            } catch (e: Exception) {
                failed++
                System.err.println("Failed ${doc.reference.path}: ${e.message}")
            }
        }
        println("Credential migration done: migrated=$migrated failed=$failed scanned=${accounts.size}")
        exitProcess(SpringApplication.exit(context, ExitCodeGenerator { if (failed == 0) 0 else 1 }))
    }
}
