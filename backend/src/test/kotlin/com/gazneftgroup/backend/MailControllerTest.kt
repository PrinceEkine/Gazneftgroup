package com.gazneftgroup.backend

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post

/**
 * Contract tests for the public mail proxy. They need no credentials and no
 * network: they pin the routes, status codes and JSON shapes the web and
 * Android clients depend on.
 */
@SpringBootTest
@AutoConfigureMockMvc
class MailControllerTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Test
    fun `auth status reports booleans not secrets`() {
        mockMvc.get("/api/auth/status")
            .andExpect {
                status { isOk() }
                jsonPath("$.google") { isBoolean() }
                jsonPath("$.microsoft") { isBoolean() }
            }
    }

    @Test
    fun `google auth url fails closed without credentials`() {
        mockMvc.get("/api/auth/google/url")
            .andExpect {
                status { isInternalServerError() }
                jsonPath("$.error") { exists() }
            }
    }

    @Test
    fun `unknown AI task is rejected`() {
        mockMvc.post("/api/ai/assist") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"task":"teleport","subject":"hi","body":"there"}"""
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.error") { value("Unknown AI task") }
        }
    }

    @Test
    fun `AI assist reports unconfigured backend`() {
        // No MODEL_API_KEY / GEMINI_API_KEY in test env → 501, like the old proxy.
        mockMvc.post("/api/ai/assist") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"task":"summarize","subject":"hi","body":"there"}"""
        }.andExpect {
            status { isEqualTo(501) }
            jsonPath("$.success") { doesNotExist() }
        }
    }

    @Test
    fun `send-email requires configuration and mail options`() {
        mockMvc.post("/api/send-email") {
            contentType = MediaType.APPLICATION_JSON
            content = """{}"""
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.error") { value("Missing configuration or mail options") }
        }
    }

    @Test
    fun `fetch-emails requires IMAP configuration`() {
        mockMvc.post("/api/fetch-emails") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"folder":"INBOX"}"""
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.error") { value("Missing IMAP configuration") }
        }
    }
}
