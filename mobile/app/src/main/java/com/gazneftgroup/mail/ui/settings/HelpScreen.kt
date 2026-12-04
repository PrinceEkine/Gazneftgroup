package com.gazneftgroup.mail.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private data class Faq(val question: String, val answer: String)

private val FAQS = listOf(
    Faq(
        "Which mailboxes can I link?",
        "Gmail and Outlook/ Microsoft 365 with one-tap sign-in, plus Yahoo, iCloud and any other provider over IMAP/SMTP using an app password. Open Manage accounts → Add account to link up to 20 mailboxes.",
    ),
    Faq(
        "What is an app password?",
        "Providers no longer accept your normal password inside mail apps. You create a special app password once on the provider's site (Google, Microsoft, Yahoo and Apple all offer this under Security settings) and paste it into GNmail instead. GNmail stores it with your account and only sends it to your provider's own servers.",
    ),
    Faq(
        "Why did my Google connection expire?",
        "While our Google integration is in testing mode, Google revokes access after 7 days. Remove the account and re-add it to reconnect. Moving the Google Cloud project to Production removes this limit.",
    ),
    Faq(
        "Do my emails stay available offline?",
        "Yes. GNmail keeps a copy of your synced mail on the phone, so you can read and search even without a connection. Messages you send offline wait in the Outbox and go out automatically.",
    ),
    Faq(
        "How do I snooze an email?",
        "Open the message, tap the clock icon and pick when it should return. Snoozed mail hides from the Inbox and reappears at the top when its time comes.",
    ),
    Faq(
        "How do I keep my mail out of spam?",
        "See the Deliverability guide in Settings: authenticate your domain (SPF, DKIM, DMARC), avoid spammy wording and URL shorteners, warm up new sending addresses slowly, and remove addresses that bounce.",
    ),
)

/** Help & feedback FAQs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(onBack: () -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("Help & feedback", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize().padding(horizontal = 16.dp),
        ) {
            item {
                Text(
                    "Frequently asked questions",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
            items(FAQS) { faq ->
                var open by remember { mutableStateOf(false) }
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { open = !open }
                            .padding(16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                faq.question,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        AnimatedVisibility(visible = open) {
                            Text(
                                faq.answer,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
