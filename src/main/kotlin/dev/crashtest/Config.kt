package dev.crashtest

data class Config(
    val databaseUrl: String,
    val listenPort: Int,
    val allowedOrigins: Set<String>,
) {
    companion object {
        fun fromEnv(): Config {
            val databaseUrl = System.getenv("DATABASE_URL")
                ?: error("DATABASE_URL is required")
            val listenAddr = System.getenv("LISTEN_ADDR") ?: ":8080"
            val port = listenAddr.removePrefix(":").toIntOrNull()
                ?: error("LISTEN_ADDR must be ':<port>', got '$listenAddr'")
            val allowed = (System.getenv("ALLOWED_ORIGINS") ?: "")
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
            return Config(databaseUrl, port, allowed)
        }
    }
}
