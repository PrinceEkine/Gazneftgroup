package com.gazneftgroup.backend.config

import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.CorsRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

/**
 * CORS for the staff dashboard, which is deployed on a different origin than
 * this API in production. The mail proxy stays same-origin (web app) or
 * native (Android), exactly like the old backend.
 */
@Configuration
class WebConfig(private val config: AppConfig) : WebMvcConfigurer {

    override fun addCorsMappings(registry: CorsRegistry) {
        registry.addMapping("/api/users/**")
            .allowedOrigins(*config.adminWebOrigins.toTypedArray())
            .allowedMethods("GET", "POST", "DELETE", "OPTIONS")
            .allowedHeaders("Authorization", "Content-Type")
        registry.addMapping("/api/metrics/**")
            .allowedOrigins(*config.adminWebOrigins.toTypedArray())
            .allowedMethods("GET", "OPTIONS")
            .allowedHeaders("Authorization", "Content-Type")
        registry.addMapping("/api/provision/**")
            .allowedOrigins(*config.adminWebOrigins.toTypedArray())
            .allowedMethods("GET", "POST", "DELETE", "OPTIONS")
            .allowedHeaders("Authorization", "Content-Type")

        // H-3: the static web frontend is cross-origin from the jar host in
        // production, so the mail routes need explicit CORS cover. No
        // credentials: the mail API takes no cookies.
        val mailPaths = listOf(
            "/api/auth/**", "/api/send-email", "/api/fetch-emails",
            "/api/list-folders", "/api/fetch-message-body", "/api/update-flags",
            "/api/ai/**", "/api/test-connection"
        )
        for (path in mailPaths) {
            registry.addMapping(path)
                .allowedOrigins(*config.webOrigins.toTypedArray())
                .allowedMethods("GET", "POST", "OPTIONS")
                .allowedHeaders("Content-Type")
        }
    }
}
