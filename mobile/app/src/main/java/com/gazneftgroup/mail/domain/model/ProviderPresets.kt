package com.gazneftgroup.mail.domain.model

/** Presets for the manual "add account" form. Password always means an app password. */
data class ProviderPreset(
    val id: String,
    val label: String,
    val imapHost: String,
    val imapPort: Int,
    val smtpHost: String,
    val smtpPort: Int,
    val colorHex: String,
    val oauthSupported: Boolean,
    val passwordHint: String,
)

object ProviderPresets {

    val Gmail = ProviderPreset(
        id = "gmail",
        label = "Gmail",
        imapHost = "imap.gmail.com",
        imapPort = 993,
        smtpHost = "smtp.gmail.com",
        smtpPort = 465,
        colorHex = "#EA4335",
        oauthSupported = true,
        passwordHint = "Use a Google App Password (Google Account → Security → 2-Step Verification → App passwords).",
    )

    /** Outlook.com, Hotmail, Live and Microsoft 365 work/school accounts. */
    val Outlook = ProviderPreset(
        id = "outlook",
        label = "Outlook",
        imapHost = "outlook.office365.com",
        imapPort = 993,
        smtpHost = "smtp.office365.com",
        smtpPort = 587,
        colorHex = "#0078D4",
        oauthSupported = true,
        passwordHint = "Use a Microsoft App Password (account.microsoft.com → Security → Advanced security options).",
    )

    val Yahoo = ProviderPreset(
        id = "yahoo",
        label = "Yahoo",
        imapHost = "imap.mail.yahoo.com",
        imapPort = 993,
        smtpHost = "smtp.mail.yahoo.com",
        smtpPort = 465,
        colorHex = "#6001D2",
        oauthSupported = false,
        passwordHint = "Use a Yahoo App Password (Account Security → Generate app password).",
    )

    /** Covers @icloud.com, @me.com and @mac.com addresses. */
    val Icloud = ProviderPreset(
        id = "icloud",
        label = "iCloud",
        imapHost = "imap.mail.me.com",
        imapPort = 993,
        smtpHost = "smtp.mail.me.com",
        smtpPort = 587,
        colorHex = "#8E8E93",
        oauthSupported = false,
        passwordHint = "Use an Apple App-Specific Password (appleid.apple.com → Sign-In and Security).",
    )

    val Custom = ProviderPreset(
        id = "custom",
        label = "Other (IMAP)",
        imapHost = "",
        imapPort = 993,
        smtpHost = "",
        smtpPort = 587,
        colorHex = "#0EA5E9",
        oauthSupported = false,
        passwordHint = "Enter the IMAP/SMTP hosts from your provider's help pages (works with Zoho, GMX, Fastmail, your company's server, …).",
    )

    val all: List<ProviderPreset> = listOf(Gmail, Outlook, Yahoo, Icloud, Custom)

    fun byId(id: String): ProviderPreset = all.firstOrNull { it.id == id } ?: Custom

    /** Default label, matching the web client (`Gmail (Ada)`). */
    fun defaultLabel(preset: ProviderPreset, displayName: String): String {
        val name = displayName.trim()
        return if (name.isEmpty()) preset.label else "${preset.label} ($name)"
    }
}
