package dev.crashtest

import dev.crashtest.db.ApiStore
import dev.crashtest.db.AlreadyExistsException
import dev.crashtest.db.ConflictException
import dev.crashtest.db.InterceptStore
import dev.crashtest.db.NotFoundException
import dev.crashtest.db.ProjectStore
import dev.crashtest.db.initializeDatabase
import dev.crashtest.db.openPool
import dev.crashtest.db.parsePostgresUrl
import dev.crashtest.proxy.PatternCache
import dev.crashtest.proxy.proxyRoutes
import dev.crashtest.routes.apiRoutes
import dev.crashtest.routes.interceptRoutes
import dev.crashtest.routes.projectRoutes
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("dev.crashtest.Application")

fun main() {
    val cfg = Config.fromEnv()
    val dsn = parsePostgresUrl(cfg.databaseUrl)

    initializeDatabase(dsn)
    val pool = openPool(dsn)

    val projects = ProjectStore(pool)
    val apis = ApiStore(pool)
    val intercepts = InterceptStore(pool)

    val httpClient = HttpClient(CIO) {
        followRedirects = false
        expectSuccess = false
    }
    val matcher = PatternCache()

    val server = embeddedServer(Netty, port = cfg.listenPort) {
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = false; encodeDefaults = true })
        }
        install(CORS) {
            if (cfg.allowedOrigins.isEmpty()) {
                anyHost()
            } else {
                cfg.allowedOrigins.forEach {
                    val (scheme, host) = it.split("://", limit = 2).let { p ->
                        if (p.size == 2) p[0] to p[1] else "https" to p[0]
                    }
                    allowHost(host, schemes = listOf(scheme))
                }
            }
            allowMethod(io.ktor.http.HttpMethod.Get)
            allowMethod(io.ktor.http.HttpMethod.Post)
            allowMethod(io.ktor.http.HttpMethod.Put)
            allowMethod(io.ktor.http.HttpMethod.Delete)
            allowMethod(io.ktor.http.HttpMethod.Options)
            allowHeader(io.ktor.http.HttpHeaders.ContentType)
            allowHeader(io.ktor.http.HttpHeaders.Authorization)
        }
        install(StatusPages) {
            exception<NotFoundException> { call, cause ->
                call.respond(HttpStatusCode.NotFound, mapOf("error" to (cause.message ?: "not found")))
            }
            exception<AlreadyExistsException> { call, cause ->
                call.respond(HttpStatusCode.Conflict, mapOf("error" to (cause.message ?: "already exists")))
            }
            exception<ConflictException> { call, cause ->
                call.respond(HttpStatusCode.Conflict, mapOf("error" to (cause.message ?: "conflict")))
            }
            exception<kotlinx.serialization.SerializationException> { call, cause ->
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid JSON body: ${cause.message}"))
            }
            exception<Throwable> { call, cause ->
                log.error("unhandled error", cause)
                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "internal error"))
            }
        }
        routing {
            get("/healthz") { call.respond(HttpStatusCode.OK) }
            projectRoutes(projects, apis)
            apiRoutes(apis)
            interceptRoutes(intercepts)
            proxyRoutes(apis, intercepts, httpClient, matcher)
        }
    }

    Runtime.getRuntime().addShutdownHook(Thread {
        log.info("shutting down")
        server.stop(2_000, 10_000)
        httpClient.close()
        pool.close()
    })

    log.info("listening on :{}", cfg.listenPort)
    server.start(wait = true)
}
