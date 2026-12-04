package com.gazneftgroup.mail.ui.settings

import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import com.gazneftgroup.mail.BuildConfig
import com.gazneftgroup.mail.ui.components.ErrorBanner

/** App settings: profile, accounts, guides, privacy rights and sign-out. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    userEmail: String,
    userName: String,
    onBack: () -> Unit,
    onManageAccounts: () -> Unit,
    onDeliverability: () -> Unit,
    onHelp: () -> Unit,
    onSignOut: () -> Unit,
    onAccountDeleted: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val privacy by viewModel.uiState.collectAsState()
    var editNameOpen by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }
    var nameDraft by remember(userName) { mutableStateOf(userName) }

    LaunchedEffect(viewModel) {
        viewModel.shareExport.collect { uri ->
            context.startActivity(
                android.content.Intent.createChooser(viewModel.shareIntent(uri), "Share your data")
            )
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.accountDeleted.collect { onAccountDeleted() }
    }

    if (editNameOpen) {
        AlertDialog(
            onDismissRequest = { editNameOpen = false },
            title = { Text("Your name") },
            text = {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = nameDraft.isNotBlank() && !privacy.isSavingName,
                    onClick = {
                        viewModel.saveDisplayName(nameDraft)
                        editNameOpen = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editNameOpen = false }) { Text("Cancel") }
            },
        )
    }

    if (deleteOpen) {
        AlertDialog(
            onDismissRequest = { if (!privacy.isDeleting) deleteOpen = false },
            title = { Text("Delete your account?") },
            text = {
                Text(
                    "This permanently deletes your GNmail profile, all linked mailboxes, " +
                        "drafts, templates and cached mail, and signs you out. " +
                        "Your mail stays with your providers (Google, Microsoft, …). " +
                        "This cannot be undone."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !privacy.isDeleting,
                    onClick = { viewModel.deleteAccount() },
                ) {
                    if (privacy.isDeleting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Delete everything", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            dismissButton = {
                TextButton(enabled = !privacy.isDeleting, onClick = { deleteOpen = false }) {
                    Text("Keep my account")
                }
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            SectionLabel("Profile")
            SettingsRow(
                icon = Icons.Outlined.Edit,
                title = userName.ifBlank { "Set your name" },
                body = userEmail.ifBlank { "GNmail user" },
                onClick = { nameDraft = userName; editNameOpen = true },
            )
            if (privacy.isSavingName) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Saving…", style = MaterialTheme.typography.bodySmall)
                }
            }
            privacy.error?.let {
                ErrorBanner(text = it, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            }
            privacy.info?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }

            SectionLabel("Mailbox")
            SettingsRow(
                icon = Icons.Outlined.MailOutline,
                title = "Manage accounts",
                body = "Link or remove mailboxes",
                onClick = onManageAccounts,
            )
            SettingsRow(
                icon = Icons.Outlined.VerifiedUser,
                title = "Deliverability guide",
                body = "Keep your mail out of spam",
                onClick = onDeliverability,
            )

            SectionLabel("Privacy — your data rights")
            SettingsRow(
                icon = Icons.Outlined.Download,
                title = if (privacy.isExporting) "Preparing download…" else "Download my data",
                body = "Get a copy of everything GNmail holds about you",
                onClick = viewModel::exportData,
            )
            SettingsRow(
                icon = Icons.Outlined.DeleteForever,
                title = "Delete my account",
                body = "Erase your profile and all GNmail data",
                onClick = { deleteOpen = true },
                danger = true,
            )
            SettingsRow(
                icon = Icons.Outlined.Policy,
                title = "Privacy policy",
                body = "How GNmail handles your data",
                onClick = {
                    val url = BuildConfig.API_BASE_URL.trimEnd('/') + "/?page=privacy"
                    CustomTabsIntent.Builder().build().launchUrl(context, url.toUri())
                },
            )

            SectionLabel("Support")
            SettingsRow(
                icon = Icons.AutoMirrored.Outlined.HelpOutline,
                title = "Help & feedback",
                body = "FAQs and support",
                onClick = onHelp,
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            SettingsRow(
                icon = Icons.AutoMirrored.Outlined.Logout,
                title = "Sign out",
                body = "Sign out of the GNmail app",
                onClick = onSignOut,
                danger = true,
            )
            Spacer(Modifier.height(24.dp))
            Text(
                "GNmail ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    body: String,
    onClick: () -> Unit,
    danger: Boolean = false,
) {
    val titleColor = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = titleColor)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
