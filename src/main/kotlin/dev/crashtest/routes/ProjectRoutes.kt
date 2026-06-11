package dev.crashtest.routes

import dev.crashtest.db.ApiStore
import dev.crashtest.db.ProjectStore
import dev.crashtest.db.ProjectUpdate
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put

fun Route.projectRoutes(projects: ProjectStore, apis: ApiStore) {

    get("/projects") {
        call.respond(mapOf("projects" to projects.list().map { it.toDto() }))
    }

    get("/projects/{id}") {
        val id = call.parameters["id"]!!
        call.respond(projects.get(id).toDto())
    }

    post("/projects") {
        val req = call.receive<CreateProjectRequest>()
        val id = req.id.trim()
        val name = req.name.trim()
        if (id.isEmpty()) return@post call.respondError(HttpStatusCode.BadRequest, "id is required")
        if (name.isEmpty()) return@post call.respondError(HttpStatusCode.BadRequest, "name is required")
        val created = projects.create(id, name, req.description?.trim()?.ifEmpty { null })
        call.respond(HttpStatusCode.Created, created.toDto())
    }

    put("/projects/{id}") {
        val id = call.parameters["id"]!!
        val req = call.receive<UpdateProjectRequest>()
        val name = req.name?.trim()?.also {
            if (it.isEmpty()) return@put call.respondError(HttpStatusCode.BadRequest, "name cannot be empty")
        }
        val updated = projects.update(id, ProjectUpdate(name = name, description = req.description.toStringPatch()))
        call.respond(updated.toDto())
    }

    delete("/projects/{id}") {
        projects.delete(call.parameters["id"]!!)
        call.respond(HttpStatusCode.NoContent)
    }

    get("/projects/{id}/apis") {
        val id = call.parameters["id"]!!
        projects.get(id) // 404 if absent
        call.respond(mapOf("apis" to apis.listByProject(id).map { it.toDto() }))
    }
}
