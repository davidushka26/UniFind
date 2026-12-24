package ru.campus.lostfound.app

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.plugins.callid.callId
import io.ktor.server.response.respond
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

class HttpDrain {
    private val lock = ReentrantLock()
    private val accepting = AtomicBoolean(true)
    private val active = AtomicInteger()
    private val drained = CountDownLatch(1)

    fun install(application: Application) {
        application.intercept(ApplicationCallPipeline.Monitoring) {
            if (!enter()) {
                call.respond(
                    HttpStatusCode.ServiceUnavailable,
                    ApiError("SERVER_SHUTTING_DOWN", "Сервер завершает работу", call.callId ?: "unknown"),
                )
                finish()
                return@intercept
            }
            try {
                proceed()
            } finally {
                leave()
            }
        }
    }

    private fun enter(): Boolean =
        lock.withLock {
            if (!accepting.get()) return false
            active.incrementAndGet()
            true
        }

    private fun leave() =
        lock.withLock {
            if (active.decrementAndGet() == 0 && !accepting.get()) drained.countDown()
        }

    fun awaitActive(timeout: Duration): Boolean {
        lock.withLock {
            accepting.set(false)
            if (active.get() == 0) drained.countDown()
        }
        return drained.await(timeout.toNanos(), TimeUnit.NANOSECONDS)
    }
}
