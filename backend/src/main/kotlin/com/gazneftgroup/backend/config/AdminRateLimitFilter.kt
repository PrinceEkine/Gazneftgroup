package com.gazneftgroup.backend.config

import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.core.annotation.Order
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import java.util.concurrent.ConcurrentHashMap

/**
 * Defense in depth: the admin surface is low-traffic by nature, so a tight
 * fixed-window limit (120 requests/minute per IP, same as the old
 * express-rate-limit setup) costs nothing and blunts token-guessing and
 * scripted abuse. The high-traffic mail proxy is deliberately exempt.
 */
@Component
@Order(1)
class AdminRateLimitFilter(private val json: ObjectMapper) : OncePerRequestFilter() {

    private data class Window(var count: Int, var windowStart: Long)

    private val windows = ConcurrentHashMap<String, Window>()

    companion object {
        private const val LIMIT = 120
        private const val WINDOW_MS = 60_000L
        private val RATE_LIMITED_PREFIXES = listOf("/api/users", "/api/metrics", "/api/provision")
    }

    override fun shouldNotFilter(request: HttpServletRequest): Boolean {
        val path = normalizedPath(request)
        return RATE_LIMITED_PREFIXES.none { path == it || path.startsWith("$it/") }
    }

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain
    ) {
        val key = request.remoteAddr ?: "unknown"
        val now = System.currentTimeMillis()
        val allowed = synchronized(this) {
            // L-1: bound memory — drop windows idle for 2+ windows once large.
            if (windows.size > 10_000) {
                windows.entries.removeIf { now - it.value.windowStart >= 2 * WINDOW_MS }
            }
            val window = windows.compute(key) { _, existing ->
                if (existing == null || now - existing.windowStart >= WINDOW_MS) {
                    Window(1, now)
                } else {
                    existing.count += 1
                    existing
                }
            }!!
            window.count <= LIMIT
        }
        if (!allowed) {
            response.status = 429
            response.setHeader("Retry-After", "60")
            response.contentType = MediaType.APPLICATION_JSON_VALUE
            response.writer.write(json.writeValueAsString(mapOf("error" to "Too many requests")))
            return
        }
        filterChain.doFilter(request, response)
    }

    /** Same normalization as the auth gate (H-2): match what Spring maps. */
    private fun normalizedPath(request: HttpServletRequest): String {
        var path = request.requestURI.substringBefore(';')
        val encoded = path.indexOf("%3b", ignoreCase = true)
        if (encoded >= 0) path = path.substring(0, encoded)
        return path.replace(Regex("/+"), "/")
    }
}
