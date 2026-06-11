package dev.crashtest.db

import java.time.OffsetDateTime

data class Project(
    val id: String,
    val name: String,
    val description: String?,
    val createdAt: OffsetDateTime,
    val updatedAt: OffsetDateTime,
)

data class Api(
    val id: String,
    val projectId: String,
    val name: String,
    val baseUrl: String,
    val description: String?,
    val enabled: Boolean,
    val createdAt: OffsetDateTime,
    val updatedAt: OffsetDateTime,
)

data class InterceptRule(
    val id: String,
    val apiId: String,
    val name: String,
    val method: String,
    val pathPattern: String,
    val priority: Int,
    val statusCode: Int,
    val responseHeaders: Map<String, String>,
    val responseBody: String,
    val delayMs: Int,
    val enabled: Boolean,
    val createdAt: OffsetDateTime,
    val updatedAt: OffsetDateTime,
)

// Update payloads: a null value means "no change", a Some(null) means "clear it".
// We use Optional<T?> to distinguish the two for nullable columns.
sealed interface Patch<out T> {
    data object Absent : Patch<Nothing>
    data class Set<T>(val value: T) : Patch<T>
}

fun <T> Patch<T>?.orAbsent(): Patch<T> = this ?: Patch.Absent

data class ProjectUpdate(
    val name: String? = null,
    val description: Patch<String?> = Patch.Absent,
)

data class ApiUpdate(
    val name: String? = null,
    val baseUrl: String? = null,
    val description: Patch<String?> = Patch.Absent,
    val enabled: Boolean? = null,
)

data class InterceptRuleUpdate(
    val name: String? = null,
    val method: String? = null,
    val pathPattern: String? = null,
    val priority: Int? = null,
    val statusCode: Int? = null,
    val responseHeaders: Map<String, String>? = null,
    val responseBody: String? = null,
    val delayMs: Int? = null,
    val enabled: Boolean? = null,
)

class NotFoundException(message: String) : RuntimeException(message)
class AlreadyExistsException(message: String) : RuntimeException(message)
class ConflictException(message: String) : RuntimeException(message)
