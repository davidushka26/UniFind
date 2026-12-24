package ru.campus.lostfound.app

import io.grpc.ManagedChannel
import io.grpc.Metadata
import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder
import kotlinx.coroutines.delay
import ru.campus.lostfound.common.BusinessException
import ru.campus.lostfound.common.ErrorKind
import ru.campus.lostfound.common.requireValidText
import ru.campus.lostfound.rpc.identity.*
import java.util.concurrent.TimeUnit

class IdentityClient(
    target: String,
    private val deadlineMillis: Long,
) : AutoCloseable {
    private val channel: ManagedChannel =
        NettyChannelBuilder
            .forTarget(target)
            .usePlaintext()
            .disableRetry()
            .build()
    private val stub = IdentityRpcGrpcKt.IdentityRpcCoroutineStub(channel)

    suspend fun register(request: RegisterRequest): LoginResponse {
        requireValidText(request.name, "name")
        requireValidText(request.email, "email")
        requireValidText(request.password, "password")
        val message =
            RegisterAccount
                .newBuilder()
                .setName(request.name)
                .setEmail(request.email)
                .setPassword(request.password)
                .build()
        return execute { register(message) }.response()
    }

    suspend fun login(request: LoginRequest): LoginResponse {
        requireValidText(request.email, "email")
        requireValidText(request.password, "password")
        val message =
            LoginAccount
                .newBuilder()
                .setEmail(request.email)
                .setPassword(request.password)
                .build()
        return execute { login(message) }.response()
    }

    suspend fun authenticate(token: String): UserResponse? {
        val message = SessionToken.newBuilder().setToken(token).build()
        return try {
            execute(retryRead = true) { authenticate(message) }.response()
        } catch (error: BusinessException) {
            if (error.kind == ErrorKind.UNAUTHENTICATED) null else throw error
        }
    }

    suspend fun displayNames(ids: Set<String>): Map<String, String> {
        if (ids.isEmpty()) return emptyMap()
        val message = NameRequest.newBuilder().addAllIds(ids).build()
        return execute(retryRead = true) { displayNames(message) }.namesMap
    }

    suspend fun logout(token: String) {
        execute { logout(SessionToken.newBuilder().setToken(token).build()) }
    }

    private suspend fun <T> execute(
        retryRead: Boolean = false,
        operation: suspend IdentityRpcGrpcKt.IdentityRpcCoroutineStub.() -> T,
    ): T {
        val attempts = if (retryRead) 2 else 1
        repeat(attempts) { index ->
            try {
                return stub.withDeadlineAfter(deadlineMillis, TimeUnit.MILLISECONDS).operation()
            } catch (error: Exception) {
                if (error !is StatusException && error !is StatusRuntimeException) throw error
                val status = Status.fromThrowable(error)
                if (status.code != Status.Code.UNAVAILABLE || index == attempts - 1) {
                    throw status.businessError(Status.trailersFromThrowable(error))
                }
                delay(100)
            }
        }
        error("Unreachable gRPC retry state")
    }

    private fun Status.businessError(trailers: Metadata?): BusinessException {
        val codeFromService = trailers?.get(errorCodeKey)
        val kind =
            when (code) {
                Status.Code.INVALID_ARGUMENT -> ErrorKind.VALIDATION
                Status.Code.UNAUTHENTICATED -> ErrorKind.UNAUTHENTICATED
                Status.Code.PERMISSION_DENIED -> ErrorKind.FORBIDDEN
                Status.Code.NOT_FOUND -> ErrorKind.NOT_FOUND
                Status.Code.ALREADY_EXISTS, Status.Code.FAILED_PRECONDITION -> ErrorKind.CONFLICT
                Status.Code.UNAVAILABLE -> return BusinessException(ErrorKind.UNAVAILABLE, "IDENTITY_UNAVAILABLE", "Сервис аккаунтов недоступен")
                Status.Code.DEADLINE_EXCEEDED -> return BusinessException(ErrorKind.TIMEOUT, "IDENTITY_TIMEOUT", "Сервис аккаунтов не ответил вовремя")
                else -> return BusinessException(ErrorKind.UPSTREAM, "IDENTITY_ERROR", "Ошибка сервиса аккаунтов")
            }
        return BusinessException(kind, codeFromService ?: kind.name, description ?: "Запрос отклонён")
    }

    private fun Account.response() = UserResponse(id, name, email)

    private fun AccountSession.response() = LoginResponse(account.response(), token, expiresAt)

    override fun close() {
        channel.shutdown()
        if (!channel.awaitTermination(3, TimeUnit.SECONDS)) channel.shutdownNow()
    }

    private companion object {
        val errorCodeKey: Metadata.Key<String> = Metadata.Key.of("unifind-error-code", Metadata.ASCII_STRING_MARSHALLER)
    }
}
