package com.gazneftgroup.backend.config

import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.servlet.FilterChain
import jakarta.servlet.ReadListener
import jakarta.servlet.ServletInputStream
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletRequestWrapper
import jakarta.servlet.http.HttpServletResponse
import org.springframework.core.annotation.Order
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader

/** Thrown mid-read when a body exceeds its cap. */
class RequestTooLargeException(capBytes: Long) :
    IOException("request body exceeds the ${capBytes / 1024 / 1024} MB limit")

/**
 * Request-size guard (M-3 fix). Rejects bodies over the per-surface cap
 * before Jackson parses them into memory: 1 MB for staff routes (same as
 * the old Express `1mb` limit), 50 MB for the mail proxy (base64
 * attachments ride inside JSON). A declared `Content-Length` fails fast;
 * chunked bodies are cut off mid-read by the bounded wrapper.
 */
@Component
@Order(0)
class RequestSizeLimitFilter(private val json: ObjectMapper) : OncePerRequestFilter() {

    companion object {
        private const val ADMIN_MAX = 1_048_576L // 1 MB
        private const val MAIL_MAX = 52_428_800L // 50 MB
        private val ADMIN_PREFIXES = listOf("/api/users", "/api/metrics", "/api/provision")
    }

    override fun shouldNotFilter(request: HttpServletRequest): Boolean {
        if (request.method != "POST" && request.method != "PUT" && request.method != "DELETE") return true
        val path = request.requestURI.substringBefore(';')
        return !(path == "/api" || path.startsWith("/api/"))
    }

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain
    ) {
        val path = request.requestURI.substringBefore(';')
        val admin = ADMIN_PREFIXES.any { path == it || path.startsWith("$it/") }
        val cap = if (admin) ADMIN_MAX else MAIL_MAX

        val declared = request.getHeader("content-length")?.toLongOrNull()
        if (declared != null && declared > cap) {
            return reject(response, cap)
        }
        try {
            filterChain.doFilter(CappedRequest(request, cap), response)
        } catch (e: RequestTooLargeException) {
            if (!response.isCommitted) {
                response.resetBuffer()
                reject(response, cap)
            }
        } catch (e: Exception) {
            // Jackson wraps stream failures (HttpMessageNotReadableException
            // et al); unwrap ours from anywhere in the chain, rethrow rest.
            var cause: Throwable? = e
            while (cause != null) {
                if (cause is RequestTooLargeException) {
                    if (!response.isCommitted) {
                        response.resetBuffer()
                        reject(response, cap)
                    }
                    return
                }
                cause = cause.cause
            }
            throw e
        }
    }

    private fun reject(response: HttpServletResponse, cap: Long) {
        response.status = 413
        response.contentType = MediaType.APPLICATION_JSON_VALUE
        response.writer.write(
            json.writeValueAsString(
                mapOf("error" to "Request body too large (max ${cap / 1024 / 1024} MB)")
            )
        )
    }

    private class CappedRequest(request: HttpServletRequest, private val cap: Long) :
        HttpServletRequestWrapper(request) {

        private var stream: CappedInputStream? = null

        override fun getInputStream(): ServletInputStream {
            if (stream == null) stream = CappedInputStream(super.getInputStream(), cap)
            return stream!!
        }

        override fun getReader(): BufferedReader {
            val encoding = characterEncoding ?: Charsets.UTF_8.name()
            return BufferedReader(InputStreamReader(inputStream, encoding))
        }
    }

    private class CappedInputStream(
        private val inner: ServletInputStream,
        private val cap: Long
    ) : ServletInputStream() {
        private var seen = 0L

        override fun read(): Int {
            val b = inner.read()
            if (b >= 0) {
                seen++
                if (seen > cap) throw RequestTooLargeException(cap)
            }
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = inner.read(b, off, len)
            if (n > 0) {
                seen += n
                if (seen > cap) throw RequestTooLargeException(cap)
            }
            return n
        }

        override fun isFinished(): Boolean = inner.isFinished
        override fun isReady(): Boolean = inner.isReady
        override fun setReadListener(readListener: ReadListener) = inner.setReadListener(readListener)
    }
}
