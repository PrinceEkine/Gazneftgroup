package com.gazneftgroup.backend.config

import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

/**
 * Central error handler. Mirrors the old Node behavior: admin surfaces never
 * leak stack traces (generic "Internal error"), while mail-proxy handlers
 * return their own specific messages via explicit catches.
 */
@RestControllerAdvice
class GlobalExceptionHandler {

    private val log = LoggerFactory.getLogger(javaClass)

    @ExceptionHandler(FirebaseNotConfiguredException::class)
    fun firebaseNotConfigured(e: FirebaseNotConfiguredException): ResponseEntity<Map<String, String>> =
        ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(mapOf("error" to (e.message ?: "Firebase not configured")))

    @ExceptionHandler(IllegalArgumentException::class)
    fun badRequest(e: IllegalArgumentException): ResponseEntity<Map<String, String>> =
        ResponseEntity.badRequest().body(mapOf("error" to (e.message ?: "Bad request")))

    @ExceptionHandler(Exception::class)
    fun internal(e: Exception): ResponseEntity<Map<String, String>> {
        log.error("[backend] unhandled error", e)
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(mapOf("error" to "Internal error"))
    }
}
