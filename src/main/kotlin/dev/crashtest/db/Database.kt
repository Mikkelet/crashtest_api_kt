package dev.crashtest.db

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import java.net.URI
import java.sql.DriverManager
import javax.sql.DataSource

data class PgDsn(
    val host: String,
    val port: Int,
    val database: String,
    val user: String?,
    val password: String?,
    val params: Map<String, String>,
) {
    fun toJdbcUrl(databaseOverride: String? = null): String {
        val db = databaseOverride ?: database
        val base = "jdbc:postgresql://$host:$port/$db"
        return if (params.isEmpty()) base
        else base + "?" + params.entries.joinToString("&") { "${it.key}=${it.value}" }
    }
}

fun parsePostgresUrl(raw: String): PgDsn {
    val uri = URI(raw)
    require(uri.scheme == "postgres" || uri.scheme == "postgresql") {
        "DATABASE_URL scheme must be postgres:// or postgresql://, got ${uri.scheme}"
    }
    val userInfo = uri.userInfo?.split(':', limit = 2) ?: emptyList()
    val params = uri.query
        ?.split('&')
        ?.mapNotNull {
            val parts = it.split('=', limit = 2)
            if (parts.size == 2) parts[0] to parts[1] else null
        }
        ?.toMap()
        .orEmpty()
    return PgDsn(
        host = uri.host ?: error("DATABASE_URL missing host"),
        port = if (uri.port == -1) 5432 else uri.port,
        database = uri.path.removePrefix("/").also {
            require(it.isNotEmpty()) { "DATABASE_URL missing database name" }
        },
        user = userInfo.getOrNull(0),
        password = userInfo.getOrNull(1),
        params = params,
    )
}

fun openPool(dsn: PgDsn): HikariDataSource {
    val cfg = HikariConfig().apply {
        jdbcUrl = dsn.toJdbcUrl()
        dsn.user?.let { username = it }
        dsn.password?.let { password = it }
        maximumPoolSize = 20
        minimumIdle = 5
        maxLifetime = 60 * 60 * 1000L
        connectionTimeout = 5_000
    }
    return HikariDataSource(cfg)
}

fun DataSource.useConn(block: (java.sql.Connection) -> Unit) {
    connection.use { block(it) }
}
