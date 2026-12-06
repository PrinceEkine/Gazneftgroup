package com.gazneftgroup.backend

import com.gazneftgroup.backend.mail.MailHostGuard
import org.junit.jupiter.api.Test
import java.net.InetAddress
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** SSRF classification for user-supplied mail hosts (pure, no DNS). */
class MailHostGuardTest {

    private fun ip(text: String): InetAddress = InetAddress.getByName(text) // literals never hit DNS

    @Test
    fun `private, loopback, metadata and reserved addresses are refused`() {
        for (addr in listOf(
            "127.0.0.1", "10.1.2.3", "172.16.0.5", "192.168.1.1", "169.254.169.254",
            "0.0.0.0", "100.64.0.1", "198.18.0.1", "255.255.255.255",
            "::1", "fd00::1", "fe80::1", "::ffff:127.0.0.1"
        )) {
            assertTrue(MailHostGuard.isNonPublic(ip(addr)), "$addr should be refused")
        }
    }

    @Test
    fun `public addresses are allowed`() {
        for (addr in listOf("8.8.8.8", "142.250.1.109", "2607:f8b0:4004:c07::6c")) {
            assertFalse(MailHostGuard.isNonPublic(ip(addr)), "$addr should be allowed")
        }
    }

    @Test
    fun `only mail ports are allowed`() {
        assertTrue(993 in MailHostGuard.Kind.IMAP.ports)
        assertTrue(587 in MailHostGuard.Kind.SMTP.ports)
        assertFalse(22 in MailHostGuard.Kind.IMAP.ports)
        assertFalse(6379 in MailHostGuard.Kind.SMTP.ports)
    }
}
