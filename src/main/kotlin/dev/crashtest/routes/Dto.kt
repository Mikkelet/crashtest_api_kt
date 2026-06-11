package dev.crashtest.routes

import dev.crashtest.db.Patch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

object OffsetDateTimeSerializer : KSerializer<OffsetDateTime> {
    override val descriptor: SerialDescriptor =
        kotlinx.serialization.descriptors.PrimitiveSerialDescriptor(
            "OffsetDateTime", kotlinx.serialization.descriptors.PrimitiveKind.STRING,
        )

    override fun serialize(encoder: Encoder, value: OffsetDateTime) {
        encoder.encodeString(value.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
    }

    override fun deserialize(decoder: Decoder): OffsetDateTime =
        OffsetDateTime.parse(decoder.decodeString())
}

@Serializable
data class ProjectDto(
    val id: String,
    val name: String,
    val description: String? = null,
    @Serializable(with = OffsetDateTimeSerializer::class) val created_at: OffsetDateTime,
    @Serializable(with = OffsetDateTimeSerializer::class) val updated_at: OffsetDateTime,
)

@Serializable
data class ApiDto(
    val id: String,
    val project_id: String,
    val name: String,
    val base_url: String,
    val description: String? = null,
    val enabled: Boolean,
    @Serializable(with = OffsetDateTimeSerializer::class) val created_at: OffsetDateTime,
    @Serializable(with = OffsetDateTimeSerializer::class) val updated_at: OffsetDateTime,
)

@Serializable
data class InterceptDto(
    val id: String,
    val api_id: String,
    val name: String,
    val method: String,
    val path_pattern: String,
    val priority: Int,
    val status_code: Int,
    val response_headers: Map<String, String>,
    val response_body: String,
    val delay_ms: Int,
    val enabled: Boolean,
    @Serializable(with = OffsetDateTimeSerializer::class) val created_at: OffsetDateTime,
    @Serializable(with = OffsetDateTimeSerializer::class) val updated_at: OffsetDateTime,
)

@Serializable
data class CreateProjectRequest(
    val id: String,
    val name: String,
    val description: String? = null,
)

@Serializable
data class UpdateProjectRequest(
    val name: String? = null,
    val description: JsonElement? = null,
)

@Serializable
data class CreateApiRequest(
    // Optional: when absent the server generates a slug from the name.
    val id: String? = null,
    val project_id: String,
    val name: String,
    val base_url: String,
    val description: String? = null,
    val enabled: Boolean? = null,
)

@Serializable
data class UpdateApiRequest(
    val name: String? = null,
    val base_url: String? = null,
    val description: JsonElement? = null,
    val enabled: Boolean? = null,
)

@Serializable
data class CreateInterceptRequest(
    val name: String,
    val method: String? = null,
    val path_pattern: String,
    val priority: Int? = null,
    val status_code: Int,
    val response_headers: Map<String, String>? = null,
    val response_body: String? = null,
    val delay_ms: Int? = null,
    val enabled: Boolean? = null,
)

@Serializable
data class UpdateInterceptRequest(
    val name: String? = null,
    val method: String? = null,
    val path_pattern: String? = null,
    val priority: Int? = null,
    val status_code: Int? = null,
    val response_headers: Map<String, String>? = null,
    val response_body: String? = null,
    val delay_ms: Int? = null,
    val enabled: Boolean? = null,
)

fun JsonElement?.toStringPatch(): Patch<String?> = when {
    this == null -> Patch.Absent
    this is JsonNull -> Patch.Set(null)
    this is JsonPrimitive && isString -> Patch.Set(content)
    else -> Patch.Absent
}
