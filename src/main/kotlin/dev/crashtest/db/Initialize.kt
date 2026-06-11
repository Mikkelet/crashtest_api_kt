package dev.crashtest.db

import org.slf4j.LoggerFactory
import java.sql.DriverManager
import java.sql.SQLException

private val log = LoggerFactory.getLogger("dev.crashtest.db.Initialize")

fun initializeDatabase(dsn: PgDsn) {
    ensureDatabase(dsn)
    applyMigrations(dsn)
}

private fun ensureDatabase(dsn: PgDsn) {
    val admin = dsn.toJdbcUrl(databaseOverride = "postgres")
    DriverManager.getConnection(admin, dsn.user, dsn.password).use { conn ->
        conn.prepareStatement("SELECT 1 FROM pg_database WHERE datname = ?").use { ps ->
            ps.setString(1, dsn.database)
            ps.executeQuery().use { rs ->
                if (rs.next()) return
            }
        }
        try {
            conn.createStatement().use { st ->
                st.executeUpdate("""CREATE DATABASE "${dsn.database.replace("\"", "\"\"")}"""")
            }
            log.info("created database {}", dsn.database)
        } catch (e: SQLException) {
            if (e.sqlState == "42P04") return // duplicate_database (race)
            throw e
        }
    }
}

private fun applyMigrations(dsn: PgDsn) {
    DriverManager.getConnection(dsn.toJdbcUrl(), dsn.user, dsn.password).use { conn ->
        conn.createStatement().use { st ->
            st.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS schema_migrations (
                    version    TEXT PRIMARY KEY,
                    applied_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                )
                """.trimIndent(),
            )
        }

        val files = listMigrationFiles()
        for (name in files) {
            val applied = conn.prepareStatement(
                "SELECT 1 FROM schema_migrations WHERE version = ?",
            ).use { ps ->
                ps.setString(1, name)
                ps.executeQuery().use { it.next() }
            }
            if (applied) continue

            val body = readMigration(name)
            conn.autoCommit = false
            try {
                conn.createStatement().use { it.executeUpdate(body) }
                conn.prepareStatement("INSERT INTO schema_migrations(version) VALUES (?)").use { ps ->
                    ps.setString(1, name)
                    ps.executeUpdate()
                }
                conn.commit()
                log.info("applied migration {}", name)
            } catch (e: Exception) {
                conn.rollback()
                throw RuntimeException("exec migration $name: ${e.message}", e)
            } finally {
                conn.autoCommit = true
            }
        }
    }
}

// Explicit ordered list — append new files here when adding migrations.
// Mirrors the embed.FS approach in the Go service.
private val MIGRATIONS = listOf(
    "001_init.sql",
    "002_intercept_rules.sql",
    "003_projects.sql",
)

private fun listMigrationFiles(): List<String> = MIGRATIONS

private fun readMigration(name: String): String {
    val cl = Thread.currentThread().contextClassLoader
    val url = cl.getResource("migrations/$name") ?: error("missing migration resource $name")
    return url.openStream().use { it.readBytes().toString(Charsets.UTF_8) }
}
