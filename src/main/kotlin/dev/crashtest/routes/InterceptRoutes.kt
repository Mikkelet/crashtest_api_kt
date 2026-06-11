package dev.crashtest.routes

import dev.crashtest.db.InterceptRule
import dev.crashtest.db.InterceptRuleUpdate
import dev.crashtest.db.InterceptStore
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import java.security.SecureRandom
import java.time.OffsetDateTime

private val allowedMethods = setOf("ANY", "GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS")
private const val MAX_DELAY_MS = 60_000
private const val MIN_STATUS = 100
private const val MAX_STATUS = 599

fun Route.interceptRoutes(store: InterceptStore) {

    get("/apis/{apiId}/intercepts") {
        val apiId = call.parameters["apiId"]!!
        call.respond(mapOf("intercepts" to store.list(apiId).map { it.toDto() }))
    }

    get("/apis/{apiId}/intercepts/{id}") {
        call.respond(store.get(call.parameters["apiId"]!!, call.parameters["id"]!!).toDto())
    }

    post("/apis/{apiId}/intercepts") {
        val apiId = call.parameters["apiId"]!!
        val req = call.receive<CreateInterceptRequest>()

        val name = req.name.trim()
        if (name.isEmpty()) return@post call.respondError(HttpStatusCode.BadRequest, "name is required")

        val method = (req.method ?: "ANY").trim().uppercase().ifEmpty { "ANY" }
        if (method !in allowedMethods)
            return@post call.respondError(HttpStatusCode.BadRequest, "method must be one of ${allowedMethods.joinToString()}")

        val pattern = req.path_pattern.trim()
        if (pattern.isEmpty()) return@post call.respondError(HttpStatusCode.BadRequest, "path_pattern is required")
        if (!pattern.startsWith("/")) return@post call.respondError(HttpStatusCode.BadRequest, "path_pattern must start with /")

        if (req.status_code != 0 && (req.status_code < MIN_STATUS || req.status_code > MAX_STATUS))
            return@post call.respondError(HttpStatusCode.BadRequest, "status_code must be 0 (forward) or between 100 and 599")

        val delay = req.delay_ms ?: 0
        if (delay < 0 || delay > MAX_DELAY_MS)
            return@post call.respondError(HttpStatusCode.BadRequest, "delay_ms must be between 0 and 60000")

        val rule = InterceptRule(
            id = newId(),
            apiId = apiId,
            name = name,
            method = method,
            pathPattern = pattern,
            priority = req.priority ?: 0,
            statusCode = req.status_code,
            responseHeaders = req.response_headers ?: emptyMap(),
            responseBody = req.response_body ?: "",
            delayMs = delay,
            enabled = req.enabled ?: true,
            createdAt = OffsetDateTime.now(),
            updatedAt = OffsetDateTime.now(),
        )
        call.respond(HttpStatusCode.Created, store.create(rule).toDto())
    }

    put("/apis/{apiId}/intercepts/{id}") {
        val apiId = call.parameters["apiId"]!!
        val id = call.parameters["id"]!!
        val req = call.receive<UpdateInterceptRequest>()

        val name = req.name?.trim()?.also {
            if (it.isEmpty()) return@put call.respondError(HttpStatusCode.BadRequest, "name cannot be empty")
        }
        val method = req.method?.trim()?.uppercase()?.also {
            if (it !in allowedMethods) return@put call.respondError(HttpStatusCode.BadRequest, "invalid method")
        }
        val pattern = req.path_pattern?.trim()?.also {
            if (it.isEmpty()) return@put call.respondError(HttpStatusCode.BadRequest, "path_pattern cannot be empty")
            if (!it.startsWith("/")) return@put call.respondError(HttpStatusCode.BadRequest, "path_pattern must start with /")
        }
        req.status_code?.let {
            if (it != 0 && (it < MIN_STATUS || it > MAX_STATUS))
                return@put call.respondError(HttpStatusCode.BadRequest, "status_code must be 0 (forward) or between 100 and 599")
        }
        req.delay_ms?.let {
            if (it < 0 || it > MAX_DELAY_MS)
                return@put call.respondError(HttpStatusCode.BadRequest, "delay_ms must be between 0 and 60000")
        }

        val updated = store.update(
            apiId, id,
            InterceptRuleUpdate(
                name = name,
                method = method,
                pathPattern = pattern,
                priority = req.priority,
                statusCode = req.status_code,
                responseHeaders = req.response_headers,
                responseBody = req.response_body,
                delayMs = req.delay_ms,
                enabled = req.enabled,
            ),
        )
        call.respond(updated.toDto())
    }

    delete("/apis/{apiId}/intercepts/{id}") {
        store.delete(call.parameters["apiId"]!!, call.parameters["id"]!!)
        call.respond(HttpStatusCode.NoContent)
    }
}

private val rng = SecureRandom()
private fun newId(): String {
    val b = ByteArray(12)
    rng.nextBytes(b)
    return b.joinToString("") { "%02x".format(it) }
}
