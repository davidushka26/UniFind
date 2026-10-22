package ru.campus.lostfound.app

import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import ru.campus.lostfound.identity.IdentityService
import ru.campus.lostfound.lostfound.*
import ru.campus.lostfound.storage.*
import java.time.Clock

fun main() {
    val config = AppConfig.fromEnvironment()
    val database = Database(config.database)
    try {
        database.migrate()
        val clock = Clock.systemUTC()
        val identity = IdentityService(JdbcIdentityStore(database.dataSource), Pbkdf2Passwords(),
            SecureSessionTokens(), clock, config.sessionLifetime)
        val store = JdbcLostFoundStore(database.dataSource)
        embeddedServer(Netty, host = config.host, port = config.port) {
            monitor.subscribe(ApplicationStopped) { database.close() }
            apiModule(identity, PostService(store, clock), ClaimService(store, clock), database::isHealthy)
        }.start(wait = true)
    } finally {
        database.close()
    }
}
