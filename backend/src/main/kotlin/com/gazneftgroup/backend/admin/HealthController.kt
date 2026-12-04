package com.gazneftgroup.backend.admin

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

/** Liveness probe for the host platform. Open — no admin token needed. */
@RestController
class HealthController {

    @GetMapping("/healthz")
    fun health(): Map<String, Boolean> = mapOf("ok" to true)
}
