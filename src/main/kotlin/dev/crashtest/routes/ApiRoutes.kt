package dev.crashtest.routes

import dev.crashtest.db.Api
import dev.crashtest.db.ApiStore
import dev.crashtest.db.ApiUpdate
import dev.crashtest.db.Project
import dev.crashtest.db.InterceptRule
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import java.net.URI
import java.security.SecureRandom
import java.text.Normalizer

fun Route.apiRoutes(apis: ApiStore) {

    get("/apis") {
        call.respond(mapOf("apis" to apis.list().map { it.toDto() }))
    }

    get("/apis/{id}") {
        call.respond(apis.get(call.parameters["id"]!!).toDto())
    }

    post("/apis") {
        val req = call.receive<CreateApiRequest>()
        val projectId = req.project_id.trim()
        val name = req.name.trim()
        val baseUrl = req.base_url.trim()

        if (projectId.isEmpty()) return@post call.respondError(HttpStatusCode.BadRequest, "project_id is required")
        if (name.isEmpty()) return@post call.respondError(HttpStatusCode.BadRequest, "name is required")
        validateBaseUrl(baseUrl)?.let { return@post call.respondError(HttpStatusCode.BadRequest, it) }

        // The client no longer supplies an id; derive a URL-safe slug from the
        // name plus a short random suffix. An explicit id is still honored.
        val id = req.id?.trim()?.ifEmpty { null } ?: generateApiId(name)

        val created = apis.create(
            id = id,
            projectId = projectId,
            name = name,
            baseUrl = baseUrl,
            description = req.description?.trim()?.ifEmpty { null },
            enabled = req.enabled ?: true,
        )
        call.respond(HttpStatusCode.Created, created.toDto())
    }

    put("/apis/{id}") {
        val id = call.parameters["id"]!!
        val req = call.receive<UpdateApiRequest>()
        val name = req.name?.trim()?.also {
            if (it.isEmpty()) return@put call.respondError(HttpStatusCode.BadRequest, "name cannot be empty")
        }
        val baseUrl = req.base_url?.trim()?.also {
            validateBaseUrl(it)?.let { msg ->
                return@put call.respondError(HttpStatusCode.BadRequest, msg)
            }
        }
        val updated = apis.update(
            id,
            ApiUpdate(
                name = name,
                baseUrl = baseUrl,
                description = req.description.toStringPatch(),
                enabled = req.enabled,
            ),
        )
        call.respond(updated.toDto())
    }

    delete("/apis/{id}") {
        apis.delete(call.parameters["id"]!!)
        call.respond(HttpStatusCode.NoContent)
    }
}

fun validateBaseUrl(raw: String): String? {
    if (raw.isEmpty()) return "base_url is required"
    val uri = try { URI(raw) } catch (_: Exception) { return "base_url is not a valid URL" }
    if (uri.scheme != "http" && uri.scheme != "https") return "base_url must use http or https scheme"
    if (uri.host.isNullOrEmpty()) return "base_url must include a host"
    return null
}

fun Project.toDto() = ProjectDto(id, name, description, createdAt, updatedAt)
fun Api.toDto() = ApiDto(id, projectId, name, baseUrl, description, enabled, createdAt, updatedAt)
fun InterceptRule.toDto() = InterceptDto(
    id, apiId, name, method, pathPattern, priority, statusCode,
    responseHeaders, responseBody, delayMs, enabled, createdAt, updatedAt,
)

suspend fun ApplicationCall.respondError(status: HttpStatusCode, message: String) {
    respond(status, mapOf("error" to message))
}

private val slugRng = SecureRandom()
private const val SUFFIX_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789"

/** Build a URL-safe id from [name]: a slug of the name plus a short random suffix. */
fun generateApiId(name: String, suffixLength: Int = 6): String {
    val suffix = buildString {
        repeat(suffixLength) { append(SUFFIX_CHARS[slugRng.nextInt(SUFFIX_CHARS.length)]) }
    }
    val slug = slugify(name)
    return if (slug.isEmpty()) suffix else "$slug-$suffix"
}

private fun slugify(name: String): String =
    Normalizer.normalize(name, Normalizer.Form.NFKD)
        .replace("[^\\p{ASCII}]".toRegex(), "")
        .lowercase()
        .replace("[^a-z0-9]+".toRegex(), "-")
        .trim('-')
