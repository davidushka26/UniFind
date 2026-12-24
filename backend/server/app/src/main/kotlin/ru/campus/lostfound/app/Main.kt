package ru.campus.lostfound.app

import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import org.slf4j.LoggerFactory
import ru.campus.lostfound.lostfound.ClaimService
import ru.campus.lostfound.lostfound.PostService
import ru.campus.lostfound.storage.Database
import ru.campus.lostfound.storage.JdbcLostFoundStore
import java.time.Clock
import java.time.Duration
import java.util.concurrent.CountDownLatch

fun main() {
    System.setProperty("io.ktor.server.engine.ShutdownHook", "false")
    val config = AppConfig.fromEnvironment()
    val log = LoggerFactory.getLogger("server")
    Database(config.database).use { database ->
        database.migrate("lost_found")
        val store = JdbcLostFoundStore(database.dataSource)
        val clock = Clock.systemUTC()
        val posts = PostService(store, clock)
        val claims = ClaimService(store, clock)
        IdentityClient(config.identityAddress, config.identityDeadlineMillis).use { identity ->
            TemporalReturns(posts, config.temporalAddress, config.temporalNamespace).use { returns ->
                val drain = HttpDrain()
                val server =
                    embeddedServer(
                        Netty,
                        configure = {
                            connector {
                                host = config.host
                                port = config.port
                            }
                        },
                    ) {
                        apiModule(identity, posts, claims, database::isHealthy, returns::execute)
                        drain.install(this)
                    }.start(wait = false)
                val stopped = CountDownLatch(1)
                val shutdown =
                    Thread({
                        try {
                            log.info("HTTP drain completed={}", drain.awaitActive(Duration.ofSeconds(34)))
                            server.stop(1_000, 5_000)
                        } finally {
                            try {
                                returns.close()
                            } finally {
                                try {
                                    identity.close()
                                    database.close()
                                } finally {
                                    stopped.countDown()
                                }
                            }
                        }
                    }, "server-shutdown")
                Runtime.getRuntime().addShutdownHook(shutdown)
                stopped.await()
            }
        }
    }
}
