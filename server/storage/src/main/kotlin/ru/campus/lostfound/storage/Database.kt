package ru.campus.lostfound.storage

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.flywaydb.core.Flyway
import ru.campus.lostfound.common.conflict
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.SQLException
import java.time.Instant
import javax.sql.DataSource

data class DatabaseConfig(
    val url: String,
    val user: String,
    val password: String,
    val poolSize: Int = 10,
)

fun databaseConfig(env: Map<String, String>): DatabaseConfig {
    fun required(key: String) =
        env[key]?.takeIf { it.isNotBlank() }
            ?: error("Missing environment variable: $key")
    val url = required("DB_URL").also { require(it.startsWith("jdbc:postgresql:")) }
    val poolSize = (env["DB_POOL_SIZE"] ?: "10").toInt().also { require(it in 2..50) }
    return DatabaseConfig(url, required("DB_USER"), required("DB_PASSWORD"), poolSize)
}

class Database(
    config: DatabaseConfig,
) : AutoCloseable {
    private val pool =
        HikariDataSource(
            HikariConfig().apply {
                jdbcUrl = config.url
                username = config.user
                password = config.password
                maximumPoolSize = config.poolSize
                minimumIdle = 1
                connectionTimeout = 5_000
                validationTimeout = 3_000
                poolName = "campus-db"
                connectionInitSql = "SET TIME ZONE 'UTC'"
            },
        )
    val dataSource: DataSource get() = pool

    fun migrate(domain: String) {
        Flyway
            .configure()
            .dataSource(pool)
            .locations("classpath:db/$domain")
            .defaultSchema(domain)
            .load()
            .migrate()
    }

    fun isHealthy(): Boolean = runCatching { pool.connection.use { it.isValid(2) } }.getOrDefault(false)

    override fun close() = pool.close()
}

fun <T> DataSource.inTransaction(block: (Connection) -> T): T =
    connection.use { connection ->
        connection.autoCommit = false
        connection.transactionIsolation = Connection.TRANSACTION_READ_COMMITTED
        try {
            connection.createStatement().use {
                it.execute("SET LOCAL lock_timeout = '5s'")
                it.execute("SET LOCAL statement_timeout = '10s'")
            }
            val result = block(connection)
            connection.commit()
            result
        } catch (error: Exception) {
            runCatching { connection.rollback() }.exceptionOrNull()?.let(error::addSuppressed)
            if (error is SQLException) {
                when (error.sqlState) {
                    "23505" -> conflict("DUPLICATE_RESOURCE", "Такая запись уже существует")
                    "40001", "40P01", "55P03" -> conflict("CONCURRENT_CHANGE", "Конкурентное изменение, повторите запрос")
                }
            }
            throw error
        }
    }

fun PreparedStatement.bind(values: List<Any?>) {
    values.forEachIndexed { index, value ->
        when (value) {
            is Instant -> setTimestamp(index + 1, java.sql.Timestamp.from(value))
            is Enum<*> -> setString(index + 1, value.name)
            else -> setObject(index + 1, value)
        }
    }
}

fun Connection.execute(
    sql: String,
    vararg values: Any?,
): Int =
    prepareStatement(sql).use {
        it.bind(values.toList())
        it.executeUpdate()
    }

fun <T> Connection.query(
    sql: String,
    values: List<Any?> = emptyList(),
    map: (ResultSet) -> T,
): List<T> =
    prepareStatement(sql).use { statement ->
        statement.bind(values)
        statement.executeQuery().use { result -> buildList { while (result.next()) add(map(result)) } }
    }
