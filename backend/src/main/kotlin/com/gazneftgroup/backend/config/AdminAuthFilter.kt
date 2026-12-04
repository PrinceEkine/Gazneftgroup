package com.gazneftgroup.backend.config

import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.core.annotation.Order
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

/**
 * Admin gate: verifies the Firebase ID token AND the `admin: true` custom
 * claim. Claims live inside the signed token, so this check costs no extra
 * network round-trip per request.
 *
 * `checkRevoked` is deliberately enabled: when an admin is off-boarded
 * (revokeRefreshTokens), their existing tokens stop working within seconds
 * rather than living out their 1-hour lifetime.
 *
 * Applies only to the staff route trees; the public mail proxy stays open.
 */
@Component
@Order(2)
class AdminAuthFilter(
    private val firebase: FirebaseProvider,
    private val json: ObjectMapper
) : OncePerRequestFilter() {

    companion object {
        const val ATTR_ADMIN_UID = "adminUid"
        const val ATTR_ADMIN_EMAIL = "adminEmail"
        private val PROTECTED_PREFIXES = listOf("/api/users", "/api/metrics", "/api/provision")
    }

    override fun shouldNotFilter(request: HttpServletRequest): Boolean {
        val path = normalizedPath(request)
        if (PROTECTED_PREFIXES.none { path == it || path.startsWith("$it/") }) return true
        // CORS preflights carry no credentials; let the CORS mapping answer.
        if (request.method == "OPTIONS") return true
        return false
    }

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain
    ) {
        val header = request.getHeader("Authorization") ?: ""
        val token = if (header.startsWith("Bearer ")) header.removePrefix("Bearer ").trim() else null
        if (token.isNullOrEmpty()) {
            return deny(response, HttpServletResponse.SC_UNAUTHORIZED, "Missing Authorization bearer token")
        }
        try {
            val decoded = firebase.auth().verifyIdToken(token, true)
            if (decoded.claims["admin"] != true) {
                return deny(response, HttpServletResponse.SC_FORBIDDEN, "Admin privileges required")
            }
            request.setAttribute(ATTR_ADMIN_UID, decoded.uid)
            request.setAttribute(ATTR_ADMIN_EMAIL, decoded.email)
        } catch (e: FirebaseNotConfiguredException) {
            return deny(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, e.message ?: "Firebase not configured")
        } catch (e: Exception) {
            return deny(response, HttpServletResponse.SC_UNAUTHORIZED, "Invalid or expired token")
        }
        filterChain.doFilter(request, response)
    }

    private fun deny(response: HttpServletResponse, status: Int, error: String) {
        response.status = status
        response.contentType = MediaType.APPLICATION_JSON_VALUE
        response.writer.write(json.writeValueAsString(mapOf("error" to error)))
    }

    /**
     * Path as Spring's handler mapping will see it. The raw `requestURI`
     * keeps `;` matrix parameters (and %-encoded forms) that mapping
     * strips, which previously let `/api/users;…` slip past this gate
     * unauthenticated (H-2). Staff path segments never legitimately
     * contain `;` or `%`, so cutting there is safe.
     */
    private fun normalizedPath(request: HttpServletRequest): String {
        var path = request.requestURI.substringBefore(';')
        val encoded = path.indexOf("%3b", ignoreCase = true)
        if (encoded >= 0) path = path.substring(0, encoded)
        return path.replace(Regex("/+"), "/")
    }
}
