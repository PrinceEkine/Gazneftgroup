package com.gazneftgroup.mail.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderPresetsTest {

    @Test
    fun `gmail preset matches the web client`() {
        val preset = ProviderPresets.byId("gmail")
        assertEquals("imap.gmail.com", preset.imapHost)
        assertEquals(993, preset.imapPort)
        assertEquals("smtp.gmail.com", preset.smtpHost)
        assertEquals(465, preset.smtpPort)
        assertEquals("#EA4335", preset.colorHex)
        assertTrue(preset.oauthSupported)
    }

    @Test
    fun `outlook covers microsoft 365 hosts`() {
        val preset = ProviderPresets.byId("outlook")
        assertEquals("outlook.office365.com", preset.imapHost)
        assertEquals(993, preset.imapPort)
        assertEquals("smtp.office365.com", preset.smtpHost)
        assertEquals(587, preset.smtpPort)
        assertTrue(preset.oauthSupported)
    }

    @Test
    fun `yahoo and icloud use app passwords`() {
        val yahoo = ProviderPresets.byId("yahoo")
        assertEquals("imap.mail.yahoo.com", yahoo.imapHost)
        assertEquals("smtp.mail.yahoo.com", yahoo.smtpHost)
        assertFalse(yahoo.oauthSupported)

        val icloud = ProviderPresets.byId("icloud")
        assertEquals("imap.mail.me.com", icloud.imapHost)
        assertEquals("smtp.mail.me.com", icloud.smtpHost)
        assertFalse(icloud.oauthSupported)
    }

    @Test
    fun `unknown provider falls back to custom`() {
        assertEquals(ProviderPresets.Custom, ProviderPresets.byId("zoho"))
        assertEquals(ProviderPresets.Custom, ProviderPresets.byId(""))
    }

    @Test
    fun `every preset has valid ports and a hex colour`() {
        ProviderPresets.all.forEach { preset ->
            assertTrue(preset.imapPort in 1..65535)
            assertTrue(preset.smtpPort in 1..65535)
            assertTrue(preset.colorHex.matches(Regex("#[0-9A-Fa-f]{6}")))
        }
    }

    @Test
    fun `default label matches the web format`() {
        assertEquals("Gmail (Ada)", ProviderPresets.defaultLabel(ProviderPresets.Gmail, "Ada"))
        assertEquals("Outlook (Ada)", ProviderPresets.defaultLabel(ProviderPresets.Outlook, "Ada"))
        assertEquals("Yahoo", ProviderPresets.defaultLabel(ProviderPresets.Yahoo, "  "))
    }
}
