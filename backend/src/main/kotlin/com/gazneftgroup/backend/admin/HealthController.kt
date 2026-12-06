package com.gazneftgroup.backend.admin

import com.gazneftgroup.backend.config.PublicEndpoint
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

/** Liveness probe for the host platform. Open — no admin token needed. */
@PublicEndpoint
@RestController
class HealthController {

    @GetMapping("/healthz")
    fun health(): Map<String, Boolean> = mapOf("ok" to true)
}
