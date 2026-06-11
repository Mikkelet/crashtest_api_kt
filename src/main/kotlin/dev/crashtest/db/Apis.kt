package dev.crashtest.db

import java.sql.ResultSet
import java.sql.SQLException
import java.time.OffsetDateTime
import javax.sql.DataSource

private const val API_COLUMNS = "id, project_id, name, base_url, description, enabled, created_at, updated_at"

class ApiStore(private val ds: DataSource) {

    fun list(): List<Api> = ds.connection.use { c ->
        c.prepareStatement("SELECT $API_COLUMNS FROM apis ORDER BY created_at DESC").use { ps ->
            ps.executeQuery().use { rs ->
                buildList { while (rs.next()) add(rs.toApi()) }
            }
        }
    }

    fun listByProject(projectId: String): List<Api> = ds.connection.use { c ->
        c.prepareStatement(
            "SELECT $API_COLUMNS FROM apis WHERE project_id = ? ORDER BY created_at DESC",
        ).use { ps ->
            ps.setString(1, projectId)
            ps.executeQuery().use { rs ->
                buildList { while (rs.next()) add(rs.toApi()) }
            }
        }
    }

    fun get(id: String): Api = ds.connection.use { c ->
        c.prepareStatement("SELECT $API_COLUMNS FROM apis WHERE id = ?").use { ps ->
            ps.setString(1, id)
            ps.executeQuery().use { rs ->
                if (!rs.next()) throw NotFoundException("api not found")
                rs.toApi()
            }
        }
    }

    fun getEnabled(id: String): Api = ds.connection.use { c ->
        c.prepareStatement("SELECT $API_COLUMNS FROM apis WHERE id = ? AND enabled = TRUE").use { ps ->
            ps.setString(1, id)
            ps.executeQuery().use { rs ->
                if (!rs.next()) throw NotFoundException("api not found")
                rs.toApi()
            }
        }
    }

    fun create(
        id: String,
        projectId: String,
        name: String,
        baseUrl: String,
        description: String?,
        enabled: Boolean,
    ): Api = ds.connection.use { c ->
        try {
            c.prepareStatement(
                """INSERT INTO apis (id, project_id, name, base_url, description, enabled)
                   VALUES (?, ?, ?, ?, ?, ?)
                   RETURNING $API_COLUMNS""",
            ).use { ps ->
                ps.setString(1, id)
                ps.setString(2, projectId)
                ps.setString(3, name)
                ps.setString(4, baseUrl)
                ps.setString(5, description)
                ps.setBoolean(6, enabled)
                ps.executeQuery().use { rs ->
                    rs.next(); rs.toApi()
                }
            }
        } catch (e: SQLException) {
            when (e.sqlState) {
                "23505" -> throw AlreadyExistsException("api already exists")
                "23503" -> throw NotFoundException("project not found")
                else -> throw e
            }
        }
    }

    fun update(id: String, u: ApiUpdate): Api = ds.connection.use { c ->
        val descProvided = u.description is Patch.Set
        val descValue = (u.description as? Patch.Set)?.value
        c.prepareStatement(
            """UPDATE apis SET
                  name        = COALESCE(?, name),
                  base_url    = COALESCE(?, base_url),
                  description = CASE WHEN ?::boolean THEN ? ELSE description END,
                  enabled     = COALESCE(?, enabled),
                  updated_at  = NOW()
               WHERE id = ?
               RETURNING $API_COLUMNS""",
        ).use { ps ->
            ps.setObject(1, u.name)
            ps.setObject(2, u.baseUrl)
            ps.setBoolean(3, descProvided)
            ps.setString(4, descValue)
            ps.setObject(5, u.enabled)
            ps.setString(6, id)
            ps.executeQuery().use { rs ->
                if (!rs.next()) throw NotFoundException("api not found")
                rs.toApi()
            }
        }
    }

    fun delete(id: String) = ds.connection.use { c ->
        val n = c.prepareStatement("DELETE FROM apis WHERE id = ?").use { ps ->
            ps.setString(1, id); ps.executeUpdate()
        }
        if (n == 0) throw NotFoundException("api not found")
    }

    private fun ResultSet.toApi() = Api(
        id = getString("id"),
        projectId = getString("project_id"),
        name = getString("name"),
        baseUrl = getString("base_url"),
        description = getString("description"),
        enabled = getBoolean("enabled"),
        createdAt = getObject("created_at", OffsetDateTime::class.java),
        updatedAt = getObject("updated_at", OffsetDateTime::class.java),
    )
}
