package com.gazneftgroup.backend.config

import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.CorsRegistry
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

/**
 * MVC wiring: the access gate for every `/api` handler, plus CORS.
 *
 * Both the web app and the staff dashboard are static sites on other origins
 * in production, so they need CORS. Both authenticate with a Firebase ID
 * token in the `Authorization` header — never cookies — so credentials mode
 * stays off and CORS only decides which browser origins may read responses.
 * (CORS is not the security boundary; [AuthInterceptor] is.)
 */
@Configuration
class WebConfig(
    private val config: AppConfig,
    private val authInterceptor: AuthInterceptor
) : WebMvcConfigurer {

    override fun addInterceptors(registry: InterceptorRegistry) {
        // The interceptor decides on the mapped handler's annotation, so it
        // sees exactly the controller Spring routed to — see AuthInterceptor.
        registry.addInterceptor(authInterceptor).addPathPatterns("/api/**")
    }

    override fun addCorsMappings(registry: CorsRegistry) {
        val staff = config.adminWebOrigins.toTypedArray()
        registry.addMapping("/api/users/**")
            .allowedOrigins(*staff)
            .allowedMethods("GET", "POST", "DELETE", "OPTIONS")
            .allowedHeaders("Authorization", "Content-Type")
        registry.addMapping("/api/metrics/**")
            .allowedOrigins(*staff)
            .allowedMethods("GET", "OPTIONS")
            .allowedHeaders("Authorization", "Content-Type")
        registry.addMapping("/api/provision/**")
            .allowedOrigins(*staff)
            .allowedMethods("GET", "POST", "DELETE", "OPTIONS")
            .allowedHeaders("Authorization", "Content-Type")

        val web = config.webOrigins.toTypedArray()
        val mailPaths = listOf(
            "/api/auth/**", "/api/accounts", "/api/accounts/**",
            "/api/send-email", "/api/fetch-emails", "/api/list-folders",
            "/api/fetch-message-body", "/api/update-flags",
            "/api/ai/**", "/api/test-connection"
        )
        for (path in mailPaths) {
            registry.addMapping(path)
                .allowedOrigins(*web)
                .allowedMethods("GET", "POST", "DELETE", "OPTIONS")
                .allowedHeaders("Authorization", "Content-Type")
        }
    }
}
