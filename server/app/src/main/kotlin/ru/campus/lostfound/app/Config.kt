package ru.campus.lostfound.app

import ru.campus.lostfound.storage.DatabaseConfig
import java.time.Duration

data class AppConfig(
    val database: DatabaseConfig, val host: String, val port: Int, val sessionLifetime: Duration,
) {
    companion object {
        fun fromEnvironment(env: Map<String, String> = System.getenv()): AppConfig {
            fun required(key: String): String = env[key]?.takeIf { it.isNotBlank() }
                ?: error("Missing environment variable: $key")
            fun number(key: String, default: Int, range: IntRange): Int {
                val value = env[key]?.let { it.toIntOrNull() ?: error("$key must be an integer") } ?: default
                require(value in range) { "$key is out of range" }
                return value
            }
            val url = required("DB_URL")
            require(url.startsWith("jdbc:postgresql:")) { "DB_URL must be a PostgreSQL JDBC URL" }
            return AppConfig(
                DatabaseConfig(url, required("DB_USER"), required("DB_PASSWORD"), number("DB_POOL_SIZE", 10, 2..50)),
                env["HOST"] ?: "0.0.0.0", number("PORT", 8080, 1..65535),
                Duration.ofHours(number("SESSION_TTL_HOURS", 24, 1..720).toLong()),
            )
        }
    }
}
