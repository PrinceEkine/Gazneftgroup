package com.gazneftgroup.backend.mail

import com.gazneftgroup.backend.config.AppConfig
import org.springframework.stereotype.Component
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * SSRF guard for user-supplied mail servers.
 *
 * Users may connect any IMAP/SMTP server they like, which means the backend
 * opens TCP connections to hosts chosen by strangers. Without a guard that
 * turns the service into a port scanner and a pivot into whatever private
 * network it runs in (cloud metadata at 169.254.169.254, internal databases).
 *
 * Rules: only standard mail ports, and every address the host resolves to
 * must be public. `ALLOW_PRIVATE_MAIL_HOSTS=true` lifts the address rule for
 * local development or a self-hosted server on a private network.
 *
 * Known limit: the mail library resolves the name again when connecting, so a
 * hostile DNS server could answer differently the second time (rebinding).
 * The port allowlist keeps that to mail ports only.
 */
@Component
class MailHostGuard(private val config: AppConfig) {

    enum class Kind(val ports: Set<Int>) {
        IMAP(setOf(143, 993)),
        SMTP(setOf(25, 465, 587, 2525))
    }

    fun check(host: String, port: Int, kind: Kind) {
        val name = host.trim()
        require(name.isNotEmpty()) { "Missing ${kind.name} host" }
        require(port in kind.ports) {
            "${kind.name} port $port is not allowed. Use one of ${kind.ports.sorted().joinToString()}."
        }
        if (config.allowPrivateMailHosts) return
        val addresses = try {
            InetAddress.getAllByName(name)
        } catch (e: UnknownHostException) {
            throw IllegalArgumentException("Unknown ${kind.name} host: $name")
        }
        require(addresses.isNotEmpty() && addresses.none { isNonPublic(it) }) {
            "${kind.name} host $name points to a private or reserved address and is not allowed."
        }
    }

    companion object {
        fun isNonPublic(address: InetAddress): Boolean {
            if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
                address.isSiteLocalAddress || address.isMulticastAddress
            ) return true
            val b = address.address.map { it.toInt() and 0xFF }
            return when (address) {
                is Inet4Address -> when {
                    b[0] == 0 -> true                                  // 0.0.0.0/8
                    b[0] == 100 && b[1] in 64..127 -> true             // 100.64.0.0/10 CGNAT
                    b[0] == 192 && b[1] == 0 && b[2] == 0 -> true      // 192.0.0.0/24
                    b[0] == 198 && b[1] in 18..19 -> true              // 198.18.0.0/15
                    b[0] >= 240 -> true                                // 240.0.0.0/4, broadcast
                    else -> false
                }
                is Inet6Address -> when {
                    (b[0] and 0xFE) == 0xFC -> true                    // fc00::/7 unique local
                    b[0] == 0x20 && b[1] == 0x01 && b[2] == 0x0d && b[3] == 0xb8 -> true // doc range
                    // IPv4-mapped (::ffff:a.b.c.d): judge the embedded IPv4 address.
                    b.subList(0, 10).all { it == 0 } && b[10] == 0xFF && b[11] == 0xFF ->
                        isNonPublic(InetAddress.getByAddress(address.address.copyOfRange(12, 16)))
                    else -> false
                }
                else -> true
            }
        }
    }
}
