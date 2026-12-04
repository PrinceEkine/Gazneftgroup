package com.gazneftgroup.mail.ui.settings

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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The website's Deliverability Guide as a native screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeliverabilityScreen(onBack: () -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("Deliverability guide", fontWeight = FontWeight.Bold) },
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
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Text(
                "Ensure your emails land in the inbox, not spam.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))

            GuideSection(
                number = "1",
                title = "Domain Authentication",
                icon = Icons.Outlined.CheckCircle,
            ) {
                Text(
                    "Spam filters check if you are authorized to send from your domain. Configure these three records in your DNS:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                AuthRecord("SPF (Sender Policy Framework)", "Specifies which IP addresses and domains may send mail on your behalf.")
                AuthRecord("DKIM (DomainKeys Identified Mail)", "Adds a digital signature proving your mail wasn't tampered with in transit.")
                AuthRecord("DMARC (Domain-based Message Authentication)", "Tells receiving servers what to do when SPF or DKIM fails (quarantine or reject).")
            }

            GuideSection(number = "2", title = "Content Best Practices", icon = Icons.Outlined.Info) {
                GuideTip("Avoid spammy keywords", "Words like “Free”, “Winner”, “Urgent” and “Guaranteed” often trigger filters.")
                GuideTip("Balance text & images", "Image-only emails with no text look highly suspicious to spam filters.")
                GuideTip("Personalize", "Use the recipient's name — generic “Dear Customer” greetings are common in spam.")
                GuideTip("Clean links", "Don't use URL shorteners (like bit.ly); phishers love them, so filters do too.")
            }

            GuideSection(number = "3", title = "Technical Reputation", icon = Icons.Outlined.WarningAmber) {
                Text(
                    "On a custom SMTP server, make sure your IP isn't on any blacklists (check with MXToolbox). New IPs must warm up: start with small volumes and grow over several weeks to earn ISP trust.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            GuideSection(number = "4", title = "List Hygiene", icon = Icons.Outlined.DeleteOutline) {
                GuideTip("Remove bounces", "Immediately drop any address that hard-bounces.")
                GuideTip("Sunset policy", "Stop mailing people who haven't opened anything in 3–6 months.")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun GuideSection(
    number: String,
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit,
) {
    Text(
        "$number. $title",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
    )
    content()
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun AuthRecord(title: String, body: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row {
                Icon(
                    Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            }
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun GuideTip(title: String, body: String) {
    Row(modifier = Modifier.padding(bottom = 10.dp)) {
        Icon(
            Icons.Outlined.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
