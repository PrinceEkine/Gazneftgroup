package com.gazneftgroup.backend

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get

/**
 * The admin gate must deny unauthenticated requests on every protected tree.
 * (Positive-path tests need a Firebase emulator/service account, so they are
 * intentionally left out of the unit suite.)
 */
@SpringBootTest
@AutoConfigureMockMvc
class AdminSecurityTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Test
    fun `health check stays open`() {
        mockMvc.get("/healthz")
            .andExpect {
                status { isOk() }
                jsonPath("$.ok") { value(true) }
            }
    }

    @Test
    fun `users tree requires a bearer token`() {
        mockMvc.get("/api/users")
            .andExpect {
                status { isUnauthorized() }
                jsonPath("$.error") { value("Missing Authorization bearer token") }
            }
    }

    @Test
    fun `metrics tree requires a bearer token`() {
        mockMvc.get("/api/metrics")
            .andExpect {
                status { isUnauthorized() }
            }
    }

    @Test
    fun `provision tree requires a bearer token`() {
        mockMvc.get("/api/provision/gnmail/x")
            .andExpect {
                status { isUnauthorized() }
            }
    }

    @Test
    fun `matrix parameters do not bypass the gate`() {
        // H-2 regression: Spring strips `;…` before mapping, so the filter
        // must match the normalized path, not the raw URI.
        mockMvc.get("/api/users;x")
            .andExpect {
                status { isUnauthorized() }
            }
    }
}
