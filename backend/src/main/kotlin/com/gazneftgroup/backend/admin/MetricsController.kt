package com.gazneftgroup.backend.admin

import com.gazneftgroup.backend.config.AdminEndpoint
import com.gazneftgroup.backend.config.FirebaseProvider
import com.google.cloud.firestore.Query
import org.slf4j.LoggerFactory
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** Headline numbers for the dashboard. Behind [com.gazneftgroup.backend.config.AuthInterceptor]. */
@AdminEndpoint
@RestController
@RequestMapping("/api/metrics")
class MetricsController(private val firebase: FirebaseProvider) {

    private val log = LoggerFactory.getLogger(javaClass)

    @GetMapping
    fun metrics(): ResponseEntity<Any> = try {
        val db = firebase.db()
        val statsDoc = db.collection("stats").document("global").get().get()
        val usersCount = db.collection("users").count().get().get().count
        val recentAudit = db.collection("adminAuditLog")
            .orderBy("at", Query.Direction.DESCENDING)
            .limit(20)
            .get().get()
        ResponseEntity.ok(
            mapOf(
                "totalUsers" to usersCount,
                "stats" to if (statsDoc.exists()) statsDoc.data else emptyMap<String, Any>(),
                "recentAdminActions" to recentAudit.documents.map { d ->
                    mapOf(
                        "id" to d.id,
                        "action" to d.getString("action"),
                        "targetUid" to d.getString("targetUid"),
                        "actorEmail" to d.getString("actorEmail"),
                        "at" to d.getTimestamp("at")?.toDate()?.toInstant()?.toString()
                    )
                }
            )
        )
    } catch (e: Exception) {
        log.error("[admin-api] metrics failed", e)
        ResponseEntity.internalServerError().body(mapOf("error" to "Internal error"))
    }
}
