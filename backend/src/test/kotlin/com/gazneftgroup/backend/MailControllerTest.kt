package com.gazneftgroup.backend

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post

/**
 * Contract + access tests for the mail API. No credentials, no network.
 *
 * The core guarantee: every route that touches a mailbox, the AI provider or
 * an outbound connection refuses anonymous callers. Only the OAuth status
 * probe and the provider callbacks are public.
 */
@SpringBootTest
@AutoConfigureMockMvc
class MailControllerTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Test
    fun `auth status is public and reports booleans only`() {
        mockMvc.get("/api/auth/status")
            .andExpect {
                status { isOk() }
                jsonPath("$.google") { isBoolean() }
                jsonPath("$.microsoft") { isBoolean() }
            }
    }

    @Test
    fun `mail routes refuse anonymous callers`() {
        for (path in listOf(
            "/api/send-email", "/api/fetch-emails", "/api/list-folders",
            "/api/fetch-message-body", "/api/update-flags", "/api/ai/assist",
            "/api/test-connection", "/api/accounts", "/api/auth/complete"
        )) {
            mockMvc.post(path) {
                contentType = MediaType.APPLICATION_JSON
                content = """{"accountId":"x","task":"summarize","config":{"host":"127.0.0.1","port":993}}"""
            }.andExpect {
                status { isUnauthorized() }
                jsonPath("$.error") { value("Missing Authorization bearer token") }
            }
        }
    }

    @Test
    fun `account deletion and OAuth URLs refuse anonymous callers`() {
        mockMvc.delete("/api/accounts/abc").andExpect { status { isUnauthorized() } }
        mockMvc.get("/api/auth/google/url").andExpect { status { isUnauthorized() } }
        mockMvc.get("/api/auth/microsoft/url").andExpect { status { isUnauthorized() } }
    }

    @Test
    fun `OAuth callback without a valid state stores nothing and leaks nothing`() {
        mockMvc.get("/api/auth/google/callback?code=abc&state=forged")
            .andExpect {
                status { isOk() }
                content { string(org.hamcrest.Matchers.containsString("expired")) }
                content { string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("'*'"))) }
                header { string("Cache-Control", "no-store") }
            }
    }
}
