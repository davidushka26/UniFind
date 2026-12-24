package ru.campus.lostfound.app

import ru.campus.lostfound.storage.DatabaseConfig
import ru.campus.lostfound.storage.databaseConfig

data class AppConfig(
    val database: DatabaseConfig,
    val host: String,
    val port: Int,
    val identityAddress: String,
    val identityDeadlineMillis: Long,
    val temporalAddress: String,
    val temporalNamespace: String,
) {
    companion object {
        fun fromEnvironment(env: Map<String, String> = System.getenv()): AppConfig {
            val database = databaseConfig(env)
            val port = (env["PORT"] ?: "8080").toInt().also { require(it in 1..65535) }
            val deadline = (env["IDENTITY_DEADLINE_MS"] ?: "2000").toLong().also { require(it in 100..5000) }
            return AppConfig(
                database,
                env["HOST"] ?: "0.0.0.0",
                port,
                env["IDENTITY_ADDRESS"] ?: "localhost:9090",
                deadline,
                env["TEMPORAL_ADDRESS"] ?: "localhost:7233",
                env["TEMPORAL_NAMESPACE"] ?: "default",
            )
        }
    }
}
