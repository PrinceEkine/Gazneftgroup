package com.gazneftgroup.backend.config

import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.method.HandlerMethod
import org.springframework.web.servlet.HandlerInterceptor

/** Endpoint needs no identity (health, OAuth status/callbacks). Must be explicit. */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class PublicEndpoint

/** Endpoint needs a verified Firebase ID token for any signed-in user. */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class UserEndpoint

/** Endpoint needs a verified Firebase ID token carrying the `admin: true` claim. */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class AdminEndpoint

/** Request attributes set by [AuthInterceptor] for controllers to read. */
object AuthAttributes {
    const val USER_UID = "userUid"
    const val USER_EMAIL = "userEmail"
    const val ADMIN_UID = "adminUid"
    const val ADMIN_EMAIL = "adminEmail"
}

/**
 * The single access gate for every `/api/` handler.
 *
 * Why an interceptor and not a servlet filter: interceptors run AFTER Spring
 * has resolved the handler, so the decision is made on the controller that
 * will actually execute — not on a raw URI string. Path tricks that the old
 * prefix-matching filter had to chase one by one (`;` matrix params, `%75`
 * encoded letters, doubled slashes, case games) can no longer reach a
 * controller unchecked: whatever path Spring maps, the gate sees the mapped
 * method and its annotation.
 *
 * Default deny: a `/api` handler with no [PublicEndpoint], [UserEndpoint] or
 * [AdminEndpoint] annotation is refused, so a new controller cannot ship open
 * by accident. A method-level annotation overrides the class-level one.
 */
@Component
class AuthInterceptor(
    private val firebase: FirebaseProvider,
    private val json: ObjectMapper
) : HandlerInterceptor {

    private val log = LoggerFactory.getLogger(javaClass)

    private enum class Level { PUBLIC, USER, ADMIN, NONE }

    override fun preHandle(request: HttpServletRequest, response: HttpServletResponse, handler: Any): Boolean {
        // CORS preflights and static resources are not controller methods.
        if (handler !is HandlerMethod) return true

        return when (levelOf(handler)) {
            Level.PUBLIC -> true
            Level.NONE -> {
                log.error("[auth] {} has no access annotation; denied by default", handler.shortLogMessage)
                deny(response, HttpServletResponse.SC_FORBIDDEN, "Endpoint is not available")
            }
            Level.USER -> authenticate(request, response, requireAdmin = false)
            Level.ADMIN -> authenticate(request, response, requireAdmin = true)
        }
    }

    private fun levelOf(handler: HandlerMethod): Level {
        val method = handler.method
        val type = handler.beanType
        fun has(annotation: Class<out Annotation>, onMethod: Boolean) =
            if (onMethod) AnnotatedElementUtils.hasAnnotation(method, annotation)
            else AnnotatedElementUtils.hasAnnotation(type, annotation)

        for (onMethod in listOf(true, false)) {
            if (has(AdminEndpoint::class.java, onMethod)) return Level.ADMIN
            if (has(UserEndpoint::class.java, onMethod)) return Level.USER
            if (has(PublicEndpoint::class.java, onMethod)) return Level.PUBLIC
        }
        return Level.NONE
    }

    private fun authenticate(
        request: HttpServletRequest,
        response: HttpServletResponse,
        requireAdmin: Boolean
    ): Boolean {
        val header = request.getHeader("Authorization") ?: ""
        val token = if (header.startsWith("Bearer ")) header.removePrefix("Bearer ").trim() else null
        if (token.isNullOrEmpty()) {
            return deny(response, HttpServletResponse.SC_UNAUTHORIZED, "Missing Authorization bearer token")
        }
        return try {
            // Revocation is checked for everyone (one extra lookup): when an
            // admin disables a user or an admin is off-boarded, their live
            // tokens stop working at once instead of after up to an hour.
            // Mail calls take seconds of IMAP time, so the lookup is noise.
            val decoded = firebase.auth().verifyIdToken(token, true)
            if (requireAdmin) {
                if (decoded.claims["admin"] != true) {
                    return deny(response, HttpServletResponse.SC_FORBIDDEN, "Admin privileges required")
                }
                request.setAttribute(AuthAttributes.ADMIN_UID, decoded.uid)
                request.setAttribute(AuthAttributes.ADMIN_EMAIL, decoded.email)
            }
            request.setAttribute(AuthAttributes.USER_UID, decoded.uid)
            request.setAttribute(AuthAttributes.USER_EMAIL, decoded.email)
            true
        } catch (e: FirebaseNotConfiguredException) {
            deny(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, e.message ?: "Firebase not configured")
        } catch (e: Exception) {
            deny(response, HttpServletResponse.SC_UNAUTHORIZED, "Invalid or expired token")
        }
    }

    private fun deny(response: HttpServletResponse, status: Int, error: String): Boolean {
        response.status = status
        response.contentType = MediaType.APPLICATION_JSON_VALUE
        response.writer.write(json.writeValueAsString(mapOf("error" to error)))
        return false
    }
}
