package dev.crashtest.proxy

import dev.crashtest.db.ApiStore
import dev.crashtest.db.InterceptStore
import dev.crashtest.db.NotFoundException
import io.ktor.client.HttpClient
import io.ktor.client.request.headers
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.httpMethod
import io.ktor.server.request.receiveStream
import io.ktor.server.request.uri
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.route
import kotlinx.coroutines.delay
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("dev.crashtest.proxy")

const val PROXY_PREFIX = "/p"

private val skipHeaders = setOf(
    "host", "content-length", "transfer-encoding",
    "connection", "upgrade", "keep-alive", "proxy-connection",
    "proxy-authorization", "te", "trailer", "accept-encoding",
)

fun Route.proxyRoutes(
    apis: ApiStore,
    intercepts: InterceptStore,
    client: HttpClient,
    matcher: PatternCache,
) {
    route("$PROXY_PREFIX/{apiId}") {
        handle { handleProxy(apis, intercepts, client, matcher) }
    }
    route("$PROXY_PREFIX/{apiId}/{rest...}") {
        handle { handleProxy(apis, intercepts, client, matcher) }
    }
}

private suspend fun RoutingContext.handleProxy(
    apis: ApiStore,
    intercepts: InterceptStore,
    client: HttpClient,
    matcher: PatternCache,
) {
    val apiId = call.parameters["apiId"] ?: return call.respond(HttpStatusCode.BadRequest)

    val api = try {
        apis.getEnabled(apiId)
    } catch (_: NotFoundException) {
        return call.respond(HttpStatusCode.NotFound, mapOf("error" to "unknown api-id"))
    }

    val restSegments = call.parameters.getAll("rest").orEmpty()
    val upstreamPath = "/" + restSegments.joinToString("/")

    val rules = intercepts.listEnabled(apiId)
    for (rule in rules) {
        if (!methodMatches(rule.method, call.request.httpMethod.value)) continue
        if (!matcher.match(rule.pathPattern, upstreamPath)) continue

        if (rule.delayMs > 0) delay(rule.delayMs.toLong())

        if (rule.statusCode == 0) {
            log.info("intercept passthrough api={} rule={} method={} path={}",
                apiId, rule.id, call.request.httpMethod.value, upstreamPath)
            return forwardUpstream(call, api.baseUrl, upstreamPath, client)
        }

        rule.responseHeaders.forEach { (k, v) ->
            if (k.lowercase() !in skipHeaders && !k.equals(HttpHeaders.ContentType, ignoreCase = true)) {
                call.response.headers.append(k, v, safeOnly = false)
            }
        }
        val ct = rule.responseHeaders.entries
            .firstOrNull { it.key.equals(HttpHeaders.ContentType, ignoreCase = true) }
            ?.let { ContentType.parse(it.value) }
            ?: ContentType.Application.OctetStream
        call.respondBytes(
            rule.responseBody.toByteArray(Charsets.UTF_8),
            status = HttpStatusCode.fromValue(rule.statusCode),
            contentType = ct,
        )
        log.info("intercept api={} rule={} status={} method={} path={}",
            apiId, rule.id, rule.statusCode, call.request.httpMethod.value, upstreamPath)
        return
    }

    forwardUpstream(call, api.baseUrl, upstreamPath, client)
}

private fun methodMatches(ruleMethod: String, requestMethod: String): Boolean {
    if (ruleMethod.isEmpty() || ruleMethod == "ANY") return true
    return ruleMethod.equals(requestMethod, ignoreCase = true)
}

private suspend fun forwardUpstream(
    call: ApplicationCall,
    baseUrl: String,
    upstreamPath: String,
    client: HttpClient,
) {
    val rawQuery = call.request.uri.substringAfter('?', "")
    val targetUrl = joinUrl(baseUrl, upstreamPath, rawQuery)

    val incomingHeaders = call.request.headers
    val xff = call.request.local.remoteAddress
    val host = incomingHeaders[HttpHeaders.Host] ?: ""

    val bodyBytes = if (hasBody(call)) call.receiveStream().use { it.readAllBytes() } else null

    val response = client.request(targetUrl) {
        method = HttpMethod.parse(call.request.httpMethod.value)
        headers {
            incomingHeaders.forEach { name, values ->
                if (name.lowercase() in skipHeaders) return@forEach
                values.forEach { append(name, it) }
            }
            append("X-Forwarded-For", xff)
            append("X-Forwarded-Host", host)
            append("X-Forwarded-Proto", "http")
        }
        if (bodyBytes != null) setBody(bodyBytes)
    }

    val respBytes = response.bodyAsBytes()
    val respCT = response.headers[HttpHeaders.ContentType]
        ?.let { runCatching { ContentType.parse(it) }.getOrNull() }
        ?: ContentType.Application.OctetStream

    response.headers.entries().forEach { (name, values) ->
        if (name.lowercase() in skipHeaders) return@forEach
        if (name.equals(HttpHeaders.ContentType, ignoreCase = true)) return@forEach
        values.forEach { call.response.headers.append(name, it, safeOnly = false) }
    }

    call.respondBytes(
        respBytes,
        status = HttpStatusCode.fromValue(response.status.value),
        contentType = respCT,
    )
}

private fun hasBody(call: ApplicationCall): Boolean {
    val m = call.request.httpMethod
    if (m == HttpMethod.Get || m == HttpMethod.Head || m == HttpMethod.Options) return false
    val cl = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: 0L
    val te = call.request.headers[HttpHeaders.TransferEncoding]
    return cl > 0 || (te != null && te.contains("chunked", ignoreCase = true))
}

private fun joinUrl(base: String, path: String, rawQuery: String): String {
    val baseNoSlash = if (base.endsWith("/")) base.dropLast(1) else base
    val pathSlash = if (path.startsWith("/")) path else "/$path"
    val q = if (rawQuery.isNotEmpty()) "?$rawQuery" else ""
    return "$baseNoSlash$pathSlash$q"
}
