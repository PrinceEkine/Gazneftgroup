package com.gazneftgroup.backend.admin

import com.gazneftgroup.backend.config.FirebaseProvider
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.boot.ExitCodeGenerator
import org.springframework.boot.SpringApplication
import org.springframework.context.ApplicationContext
import org.springframework.stereotype.Component
import kotlin.system.exitProcess

/**
 * Bootstraps the first admin (custom claims can only be set server-side).
 * Inert on normal boots — acts only when `--grant-admin=<email>` is passed:
 *
 *   GOOGLE_APPLICATION_CREDENTIALS=./service-account.json \
 *     ./gradlew bootRun --args='--grant-admin=admin@gazneftgroup.com'
 *
 * or against the built jar:
 *
 *   java -jar build/libs/gnmail-backend-1.0.0.jar --grant-admin=admin@gazneftgroup.com
 */
@Component
class GrantAdminRunner(
    private val firebase: FirebaseProvider,
    private val context: ApplicationContext
) : ApplicationRunner {

    override fun run(args: ApplicationArguments) {
        val emails = args.getOptionValues("grant-admin") ?: return
        val email = emails.firstOrNull()?.takeIf { it.isNotBlank() }
        if (email == null) {
            System.err.println("Usage: --grant-admin=<email>")
            exitProcess(SpringApplication.exit(context, ExitCodeGenerator { 1 }))
        }
        val user = firebase.auth().getUserByEmail(email)
        val claims = HashMap(user.customClaims ?: emptyMap())
        claims["admin"] = true
        firebase.auth().setCustomUserClaims(user.uid, claims)
        println("Granted admin to $email (${user.uid}).")
        println("They must sign out and back in (or refresh their token) for the claim to apply.")
        exitProcess(SpringApplication.exit(context, ExitCodeGenerator { 0 }))
    }
}
