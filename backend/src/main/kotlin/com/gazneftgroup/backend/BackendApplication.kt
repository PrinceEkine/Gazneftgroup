package com.gazneftgroup.backend

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.scheduling.annotation.EnableScheduling

/**
 * GNmail backend: one Spring Boot service hosting the stateless mail proxy
 * (`/api/...`, formerly Express `server.js` + the Netlify `api` function) and
 * the staff admin API (`/api/users|metrics|provision`, formerly
 * `admin/api`), plus the 15-minute scheduled-send worker.
 */
@SpringBootApplication
@EnableScheduling
class BackendApplication

fun main(args: Array<String>) {
    runApplication<BackendApplication>(*args)
}
