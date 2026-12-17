package ru.campus.lostfound.app

import io.grpc.Status
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import ru.campus.lostfound.common.BusinessException
import ru.campus.lostfound.common.ErrorKind
import ru.campus.lostfound.rpc.identity.Account
import ru.campus.lostfound.rpc.identity.AccountSession
import ru.campus.lostfound.rpc.identity.IdentityRpcGrpcKt
import ru.campus.lostfound.rpc.identity.RegisterAccount
import ru.campus.lostfound.rpc.identity.SessionToken
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class IdentityClientTest {
    @Test
    fun `a failed read is retried once`() =
        runBlocking {
            val calls = AtomicInteger()
            val service =
                object : IdentityRpcGrpcKt.IdentityRpcCoroutineImplBase() {
                    override suspend fun authenticate(request: SessionToken): Account {
                        if (calls.incrementAndGet() == 1) throw Status.UNAVAILABLE.asException()
                        return Account.newBuilder().setId("student").build()
                    }
                }
            withClient(service) { client ->
                assertEquals("student", client.authenticate("token")?.id)
                assertEquals(2, calls.get())
            }
        }

    @Test
    fun `an unavailable registration is attempted only once`() =
        runBlocking {
            val calls = AtomicInteger()
            val service =
                object : IdentityRpcGrpcKt.IdentityRpcCoroutineImplBase() {
                    override suspend fun register(request: RegisterAccount): AccountSession {
                        calls.incrementAndGet()
                        throw Status.UNAVAILABLE.asException()
                    }
                }
            withClient(service) { client ->
                val error =
                    assertFailsWith<BusinessException> {
                        client.register(RegisterRequest("Student", "student@example.org", "test password"))
                    }
                assertEquals(ErrorKind.UNAVAILABLE, error.kind)
                assertEquals(1, calls.get())
            }
        }

    @Test
    fun `a deadline maps to a timeout instead of an invalid token`() =
        runBlocking {
            val service =
                object : IdentityRpcGrpcKt.IdentityRpcCoroutineImplBase() {
                    override suspend fun authenticate(request: SessionToken): Account {
                        delay(1_000)
                        return Account.getDefaultInstance()
                    }
                }
            withClient(service, deadlineMillis = 200) { client ->
                val error = assertFailsWith<BusinessException> { client.authenticate("token") }
                assertEquals(ErrorKind.TIMEOUT, error.kind)
                assertEquals("IDENTITY_TIMEOUT", error.code)
            }
        }

    private suspend fun withClient(
        service: IdentityRpcGrpcKt.IdentityRpcCoroutineImplBase,
        deadlineMillis: Long = 3_000,
        test: suspend (IdentityClient) -> Unit,
    ) {
        val address = InetSocketAddress("127.0.0.1", 0)
        val server =
            NettyServerBuilder
                .forAddress(address)
                .addService(service)
                .build()
                .start()
        try {
            IdentityClient("127.0.0.1:${server.port}", deadlineMillis).use { test(it) }
        } finally {
            server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS)
        }
    }
}
