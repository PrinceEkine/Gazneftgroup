package com.gazneftgroup.mail.ui.navigation

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.gazneftgroup.mail.ui.accounts.AddAccountScreen
import com.gazneftgroup.mail.ui.accounts.ManageAccountsScreen
import com.gazneftgroup.mail.ui.accounts.OAuthCallbackScreen
import com.gazneftgroup.mail.ui.auth.AgeGateScreen
import com.gazneftgroup.mail.ui.auth.AuthViewModel
import com.gazneftgroup.mail.ui.auth.SignInScreen
import com.gazneftgroup.mail.ui.compose.ComposeEmailScreen
import com.gazneftgroup.mail.ui.inbox.InboxScreen
import com.gazneftgroup.mail.ui.message.MessageDetailScreen
import com.gazneftgroup.mail.ui.settings.DeliverabilityScreen
import com.gazneftgroup.mail.ui.settings.HelpScreen
import com.gazneftgroup.mail.ui.settings.SettingsScreen
import com.gazneftgroup.mail.ui.theme.GazneftMotion
import com.gazneftgroup.mail.domain.model.AgeGateState
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object Routes {
    const val SIGN_IN = "sign_in"
    const val AGE_GATE = "age_gate"
    const val INBOX = "inbox"
    const val MESSAGE = "message/{messageId}"
    const val COMPOSE = "compose?accountId={accountId}&to={to}&subject={subject}"
    const val ACCOUNTS = "accounts"
    const val ADD_ACCOUNT = "add_account"
    const val OAUTH_CALLBACK = "oauth/callback?status={status}&code={code}&email={email}&message={message}"
    const val SETTINGS = "settings"
    const val HELP = "help"
    const val DELIVERABILITY = "deliverability"

    fun message(messageId: String) =
        "message/${URLEncoder.encode(messageId, StandardCharsets.UTF_8)}"

    fun compose(accountId: String, to: String = "", subject: String = ""): String {
        fun enc(v: String) = URLEncoder.encode(v, StandardCharsets.UTF_8)
        return "compose?accountId=${enc(accountId)}&to=${enc(to)}&subject=${enc(subject)}"
    }
}

@Composable
fun GazneftNavGraph(authViewModel: AuthViewModel = hiltViewModel()) {
    val navController = rememberNavController()
    val user by authViewModel.user.collectAsState()
    val ageGate by authViewModel.ageGate.collectAsState()

    NavHost(
        navController = navController,
        startDestination = when {
            user == null -> Routes.SIGN_IN
            ageGate == AgeGateState.Verified -> Routes.INBOX
            else -> Routes.AGE_GATE
        },
    ) {
        composable(
            Routes.SIGN_IN,
            enterTransition = { GazneftMotion.fadeEnter },
            exitTransition = { GazneftMotion.fadeExit },
        ) {
            SignInScreen(
                onSignedIn = {
                    navController.navigate(Routes.AGE_GATE) {
                        popUpTo(Routes.SIGN_IN) { inclusive = true }
                    }
                },
            )
        }
        composable(
            Routes.AGE_GATE,
            enterTransition = { GazneftMotion.fadeEnter },
            exitTransition = { GazneftMotion.fadeExit },
        ) {
            androidx.compose.runtime.LaunchedEffect(ageGate) {
                if (ageGate == AgeGateState.Verified) {
                    navController.navigate(Routes.INBOX) {
                        popUpTo(Routes.AGE_GATE) { inclusive = true }
                    }
                }
            }
            AgeGateScreen(
                onVerified = {
                    authViewModel.refreshAgeGate()
                    navController.navigate(Routes.INBOX) {
                        popUpTo(Routes.AGE_GATE) { inclusive = true }
                    }
                },
                onSignedOut = {
                    navController.navigate(Routes.SIGN_IN) {
                        popUpTo(Routes.AGE_GATE) { inclusive = true }
                    }
                },
            )
        }
        composable(
            Routes.INBOX,
            enterTransition = { GazneftMotion.fadeEnter },
            exitTransition = { GazneftMotion.pushExit },
            popEnterTransition = { GazneftMotion.popEnter },
            popExitTransition = { GazneftMotion.fadeExit },
        ) {
            InboxScreen(
                onOpenMessage = { navController.navigate(Routes.message(it)) },
                onCompose = { accountId -> navController.navigate(Routes.compose(accountId)) },
                onManageAccounts = { navController.navigate(Routes.ACCOUNTS) },
                onAddAccount = { navController.navigate(Routes.ADD_ACCOUNT) },
                onSettings = { navController.navigate(Routes.SETTINGS) },
                onHelp = { navController.navigate(Routes.HELP) },
                onSignOut = {
                    authViewModel.signOut()
                    navController.navigate(Routes.SIGN_IN) {
                        popUpTo(Routes.INBOX) { inclusive = true }
                    }
                },
            )
        }
        composable(
            Routes.MESSAGE,
            arguments = listOf(navArgument("messageId") { type = NavType.StringType }),
            enterTransition = { GazneftMotion.pushEnter },
            exitTransition = { GazneftMotion.pushExit },
            popEnterTransition = { GazneftMotion.popEnter },
            popExitTransition = { GazneftMotion.popExit },
        ) {
            MessageDetailScreen(
                onBack = { navController.popBackStack() },
                onReply = { accountId, to, subject ->
                    navController.navigate(Routes.compose(accountId, to, subject))
                },
            )
        }
        composable(
            Routes.COMPOSE,
            arguments = listOf(
                navArgument("accountId") { type = NavType.StringType },
                navArgument("to") { type = NavType.StringType; defaultValue = "" },
                navArgument("subject") { type = NavType.StringType; defaultValue = "" },
            ),
            enterTransition = { GazneftMotion.pushEnter },
            exitTransition = { GazneftMotion.pushExit },
            popEnterTransition = { GazneftMotion.popEnter },
            popExitTransition = { GazneftMotion.popExit },
        ) {
            ComposeEmailScreen(onDone = { navController.popBackStack() })
        }
        composable(
            Routes.ACCOUNTS,
            enterTransition = { GazneftMotion.pushEnter },
            exitTransition = { GazneftMotion.pushExit },
            popEnterTransition = { GazneftMotion.popEnter },
            popExitTransition = { GazneftMotion.popExit },
        ) {
            ManageAccountsScreen(
                onBack = { navController.popBackStack() },
                onAddAccount = { navController.navigate(Routes.ADD_ACCOUNT) },
            )
        }
        composable(
            Routes.ADD_ACCOUNT,
            enterTransition = { GazneftMotion.pushEnter },
            exitTransition = { GazneftMotion.pushExit },
            popEnterTransition = { GazneftMotion.popEnter },
            popExitTransition = { GazneftMotion.popExit },
        ) {
            AddAccountScreen(
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() },
            )
        }
        composable(
            Routes.OAUTH_CALLBACK,
            arguments = listOf(
                navArgument("status") { type = NavType.StringType; defaultValue = "" },
                navArgument("code") { type = NavType.StringType; defaultValue = "" },
                navArgument("email") { type = NavType.StringType; defaultValue = "" },
                navArgument("message") { type = NavType.StringType; defaultValue = "" },
            ),
            deepLinks = listOf(
                navDeepLink { uriPattern = "gnmail://oauth/callback?status={status}&code={code}&email={email}&message={message}" }
            ),
            enterTransition = { GazneftMotion.fadeEnter },
            exitTransition = { GazneftMotion.fadeExit },
        ) {
            val context = LocalContext.current
            OAuthCallbackScreen(
                onDone = {
                    // Warm start opens a fresh activity on top: finish it. Cold start pops instead.
                    val activity = context as? Activity
                    if (activity?.isTaskRoot == false) activity.finish()
                    else navController.popBackStack()
                },
            )
        }
        composable(
            Routes.SETTINGS,
            enterTransition = { GazneftMotion.pushEnter },
            exitTransition = { GazneftMotion.pushExit },
            popEnterTransition = { GazneftMotion.popEnter },
            popExitTransition = { GazneftMotion.popExit },
        ) {
            SettingsScreen(
                userEmail = user?.email.orEmpty(),
                userName = user?.displayName.orEmpty(),
                onBack = { navController.popBackStack() },
                onManageAccounts = { navController.navigate(Routes.ACCOUNTS) },
                onDeliverability = { navController.navigate(Routes.DELIVERABILITY) },
                onHelp = { navController.navigate(Routes.HELP) },
                onSignOut = {
                    authViewModel.signOut()
                    navController.navigate(Routes.SIGN_IN) {
                        popUpTo(Routes.INBOX) { inclusive = true }
                    }
                },
                onAccountDeleted = {
                    navController.navigate(Routes.SIGN_IN) {
                        popUpTo(Routes.INBOX) { inclusive = true }
                    }
                },
            )
        }
        composable(
            Routes.HELP,
            enterTransition = { GazneftMotion.pushEnter },
            exitTransition = { GazneftMotion.pushExit },
            popEnterTransition = { GazneftMotion.popEnter },
            popExitTransition = { GazneftMotion.popExit },
        ) {
            HelpScreen(onBack = { navController.popBackStack() })
        }
        composable(
            Routes.DELIVERABILITY,
            enterTransition = { GazneftMotion.pushEnter },
            exitTransition = { GazneftMotion.pushExit },
            popEnterTransition = { GazneftMotion.popEnter },
            popExitTransition = { GazneftMotion.popExit },
        ) {
            DeliverabilityScreen(onBack = { navController.popBackStack() })
        }
    }
}
