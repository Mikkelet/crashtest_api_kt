package dev.crashtest.db

import java.sql.ResultSet
import java.sql.SQLException
import java.time.OffsetDateTime
import javax.sql.DataSource

class ProjectStore(private val ds: DataSource) {

    fun list(): List<Project> = ds.connection.use { c ->
        c.prepareStatement(
            "SELECT id, name, description, created_at, updated_at FROM projects ORDER BY created_at DESC",
        ).use { ps ->
            ps.executeQuery().use { rs ->
                buildList { while (rs.next()) add(rs.toProject()) }
            }
        }
    }

    fun get(id: String): Project = ds.connection.use { c ->
        c.prepareStatement(
            "SELECT id, name, description, created_at, updated_at FROM projects WHERE id = ?",
        ).use { ps ->
            ps.setString(1, id)
            ps.executeQuery().use { rs ->
                if (!rs.next()) throw NotFoundException("project not found")
                rs.toProject()
            }
        }
    }

    fun create(id: String, name: String, description: String?): Project = ds.connection.use { c ->
        try {
            c.prepareStatement(
                """INSERT INTO projects (id, name, description)
                   VALUES (?, ?, ?)
                   RETURNING id, name, description, created_at, updated_at""",
            ).use { ps ->
                ps.setString(1, id)
                ps.setString(2, name)
                ps.setString(3, description)
                ps.executeQuery().use { rs ->
                    rs.next(); rs.toProject()
                }
            }
        } catch (e: SQLException) {
            if (e.sqlState == "23505") throw AlreadyExistsException("project already exists")
            throw e
        }
    }

    fun update(id: String, u: ProjectUpdate): Project = ds.connection.use { c ->
        val descProvided = u.description is Patch.Set
        val descValue = (u.description as? Patch.Set)?.value
        c.prepareStatement(
            """UPDATE projects SET
                  name        = COALESCE(?, name),
                  description = CASE WHEN ?::boolean THEN ? ELSE description END,
                  updated_at  = NOW()
               WHERE id = ?
               RETURNING id, name, description, created_at, updated_at""",
        ).use { ps ->
            ps.setObject(1, u.name)
            ps.setBoolean(2, descProvided)
            ps.setString(3, descValue)
            ps.setString(4, id)
            ps.executeQuery().use { rs ->
                if (!rs.next()) throw NotFoundException("project not found")
                rs.toProject()
            }
        }
    }

    fun delete(id: String) = ds.connection.use { c ->
        try {
            val n = c.prepareStatement("DELETE FROM projects WHERE id = ?").use { ps ->
                ps.setString(1, id); ps.executeUpdate()
            }
            if (n == 0) throw NotFoundException("project not found")
        } catch (e: SQLException) {
            if (e.sqlState == "23503") throw ConflictException("project still has apis")
            throw e
        }
    }

    private fun ResultSet.toProject() = Project(
        id = getString("id"),
        name = getString("name"),
        description = getString("description"),
        createdAt = getObject("created_at", OffsetDateTime::class.java),
        updatedAt = getObject("updated_at", OffsetDateTime::class.java),
    )
}
