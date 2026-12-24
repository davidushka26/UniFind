package ru.campus.lostfound.identity.runtime

import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder
import org.slf4j.LoggerFactory
import ru.campus.lostfound.identity.IdentityService
import ru.campus.lostfound.storage.Database
import ru.campus.lostfound.storage.JdbcIdentityStore
import ru.campus.lostfound.storage.databaseConfig
import java.time.Clock
import java.time.Duration
import java.util.concurrent.TimeUnit

fun main() {
    val env = System.getenv()
    val port = (env["GRPC_PORT"] ?: "9090").toInt().also { require(it in 1..65535) }
    val sessionHours = (env["SESSION_TTL_HOURS"] ?: "24").toLong().also { require(it in 1..720) }
    Database(databaseConfig(env)).use { database ->
        database.migrate("identity")
        val identity =
            IdentityService(
                JdbcIdentityStore(database.dataSource),
                Pbkdf2Passwords(),
                SecureSessionTokens(),
                Clock.systemUTC(),
                Duration.ofHours(sessionHours),
            )
        val server =
            NettyServerBuilder
                .forPort(port)
                .addService(IdentityGrpcService(identity))
                .build()
                .start()
        val shutdown =
            Thread({
                try {
                    server.shutdown()
                    if (!server.awaitTermination(15, TimeUnit.SECONDS)) {
                        server.shutdownNow()
                        server.awaitTermination(5, TimeUnit.SECONDS)
                    }
                } finally {
                    database.close()
                }
            }, "identity-shutdown")
        Runtime.getRuntime().addShutdownHook(shutdown)
        LoggerFactory.getLogger("identity").info("Identity gRPC listening on {}", port)
        server.awaitTermination()
    }
}
