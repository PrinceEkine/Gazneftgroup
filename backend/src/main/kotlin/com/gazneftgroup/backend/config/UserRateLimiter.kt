package com.gazneftgroup.backend.config

import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap

/**
 * Small per-user fixed-window limiter (per instance). Used on routes a
 * signed-in user could abuse at someone else's expense: AI calls (our bill)
 * and connection tests (password guessing against third-party mail servers
 * from our IP).
 */
@Component
class UserRateLimiter {
    private val windows = ConcurrentHashMap<String, LongArray>() // key -> [windowStart, count]

    /** True if [uid] may make another [bucket] call; at most [limit] per [windowMs]. */
    fun allow(bucket: String, uid: String, limit: Int, windowMs: Long = 60_000): Boolean {
        val now = System.currentTimeMillis()
        if (windows.size > 20_000) windows.entries.removeIf { now - it.value[0] > 2 * windowMs }
        val w = windows.compute("$bucket:$uid") { _, old ->
            if (old == null || now - old[0] >= windowMs) longArrayOf(now, 1) else old.also { it[1]++ }
        }!!
        return w[1] <= limit
    }
}
