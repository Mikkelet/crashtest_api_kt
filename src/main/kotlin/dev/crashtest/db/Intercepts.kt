package dev.crashtest.db

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.postgresql.util.PGobject
import java.sql.ResultSet
import java.sql.SQLException
import java.time.OffsetDateTime
import javax.sql.DataSource

private const val INTERCEPT_COLUMNS =
    "id, api_id, name, method, path_pattern, priority, status_code, " +
        "response_headers, response_body, delay_ms, enabled, created_at, updated_at"

class InterceptStore(private val ds: DataSource) {

    fun list(apiId: String): List<InterceptRule> = ds.connection.use { c ->
        c.prepareStatement(
            """SELECT $INTERCEPT_COLUMNS
               FROM intercept_rules
               WHERE api_id = ?
               ORDER BY priority DESC, created_at ASC""",
        ).use { ps ->
            ps.setString(1, apiId)
            ps.executeQuery().use { rs -> buildList { while (rs.next()) add(rs.toRule()) } }
        }
    }

    fun listEnabled(apiId: String): List<InterceptRule> = ds.connection.use { c ->
        c.prepareStatement(
            """SELECT $INTERCEPT_COLUMNS
               FROM intercept_rules
               WHERE api_id = ? AND enabled = TRUE
               ORDER BY priority DESC, created_at ASC""",
        ).use { ps ->
            ps.setString(1, apiId)
            ps.executeQuery().use { rs -> buildList { while (rs.next()) add(rs.toRule()) } }
        }
    }

    fun get(apiId: String, id: String): InterceptRule = ds.connection.use { c ->
        c.prepareStatement(
            "SELECT $INTERCEPT_COLUMNS FROM intercept_rules WHERE api_id = ? AND id = ?",
        ).use { ps ->
            ps.setString(1, apiId); ps.setString(2, id)
            ps.executeQuery().use { rs ->
                if (!rs.next()) throw NotFoundException("intercept rule not found")
                rs.toRule()
            }
        }
    }

    fun create(rule: InterceptRule): InterceptRule = ds.connection.use { c ->
        try {
            c.prepareStatement(
                """INSERT INTO intercept_rules (
                       id, api_id, name, method, path_pattern, priority, status_code,
                       response_headers, response_body, delay_ms, enabled
                   ) VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?)
                   RETURNING $INTERCEPT_COLUMNS""",
            ).use { ps ->
                ps.setString(1, rule.id)
                ps.setString(2, rule.apiId)
                ps.setString(3, rule.name)
                ps.setString(4, rule.method)
                ps.setString(5, rule.pathPattern)
                ps.setInt(6, rule.priority)
                ps.setInt(7, rule.statusCode)
                ps.setString(8, headersToJson(rule.responseHeaders))
                ps.setString(9, rule.responseBody)
                ps.setInt(10, rule.delayMs)
                ps.setBoolean(11, rule.enabled)
                ps.executeQuery().use { rs -> rs.next(); rs.toRule() }
            }
        } catch (e: SQLException) {
            if (e.sqlState == "23503") throw NotFoundException("api not found")
            throw e
        }
    }

    fun update(apiId: String, id: String, u: InterceptRuleUpdate): InterceptRule = ds.connection.use { c ->
        val headersProvided = u.responseHeaders != null
        val headersJson = u.responseHeaders?.let(::headersToJson)
        c.prepareStatement(
            """UPDATE intercept_rules SET
                  name             = COALESCE(?, name),
                  method           = COALESCE(?, method),
                  path_pattern     = COALESCE(?, path_pattern),
                  priority         = COALESCE(?, priority),
                  status_code      = COALESCE(?, status_code),
                  response_headers = CASE WHEN ?::boolean THEN ?::jsonb ELSE response_headers END,
                  response_body    = COALESCE(?, response_body),
                  delay_ms         = COALESCE(?, delay_ms),
                  enabled          = COALESCE(?, enabled),
                  updated_at       = NOW()
               WHERE api_id = ? AND id = ?
               RETURNING $INTERCEPT_COLUMNS""",
        ).use { ps ->
            ps.setObject(1, u.name)
            ps.setObject(2, u.method)
            ps.setObject(3, u.pathPattern)
            ps.setObject(4, u.priority)
            ps.setObject(5, u.statusCode)
            ps.setBoolean(6, headersProvided)
            ps.setString(7, headersJson)
            ps.setObject(8, u.responseBody)
            ps.setObject(9, u.delayMs)
            ps.setObject(10, u.enabled)
            ps.setString(11, apiId)
            ps.setString(12, id)
            ps.executeQuery().use { rs ->
                if (!rs.next()) throw NotFoundException("intercept rule not found")
                rs.toRule()
            }
        }
    }

    fun delete(apiId: String, id: String) = ds.connection.use { c ->
        val n = c.prepareStatement("DELETE FROM intercept_rules WHERE api_id = ? AND id = ?").use { ps ->
            ps.setString(1, apiId); ps.setString(2, id); ps.executeUpdate()
        }
        if (n == 0) throw NotFoundException("intercept rule not found")
    }

    private fun ResultSet.toRule(): InterceptRule {
        val headersObj = getObject("response_headers")
        val headersRaw = when (headersObj) {
            is PGobject -> headersObj.value ?: "{}"
            is String -> headersObj
            null -> "{}"
            else -> headersObj.toString()
        }
        return InterceptRule(
            id = getString("id"),
            apiId = getString("api_id"),
            name = getString("name"),
            method = getString("method"),
            pathPattern = getString("path_pattern"),
            priority = getInt("priority"),
            statusCode = getInt("status_code"),
            responseHeaders = jsonToHeaders(headersRaw),
            responseBody = getString("response_body"),
            delayMs = getInt("delay_ms"),
            enabled = getBoolean("enabled"),
            createdAt = getObject("created_at", OffsetDateTime::class.java),
            updatedAt = getObject("updated_at", OffsetDateTime::class.java),
        )
    }

    private fun headersToJson(h: Map<String, String>): String =
        Json.encodeToString(
            kotlinx.serialization.json.JsonObject.serializer(),
            JsonObject(h.mapValues { (_, v) -> JsonPrimitive(v) }),
        )

    private fun jsonToHeaders(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val element = Json.parseToJsonElement(raw) as? JsonObject ?: return emptyMap()
        return element.mapValues { (_, v) -> (v as? JsonPrimitive)?.contentOrNull ?: "" }
    }
}
