package ru.campus.lostfound.identity.runtime

import io.grpc.Metadata
import io.grpc.Status
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import ru.campus.lostfound.common.BusinessException
import ru.campus.lostfound.common.ErrorKind
import ru.campus.lostfound.common.invalid
import ru.campus.lostfound.common.unauthenticated
import ru.campus.lostfound.identity.IdentityService
import ru.campus.lostfound.identity.LoginResult
import ru.campus.lostfound.identity.User
import ru.campus.lostfound.rpc.identity.*
import java.sql.SQLException
import java.sql.SQLTransientException
import java.util.UUID

class IdentityGrpcService(
    private val identity: IdentityService,
) : IdentityRpcGrpcKt.IdentityRpcCoroutineImplBase() {
    override suspend fun register(request: RegisterAccount): AccountSession = handle { identity.register(request.name, request.email, request.password).response() }

    override suspend fun login(request: LoginAccount): AccountSession = handle { identity.login(request.email, request.password).response() }

    override suspend fun authenticate(request: SessionToken): Account = handle { (identity.authenticate(request.token) ?: unauthenticated()).response() }

    override suspend fun displayNames(request: NameRequest): NameDirectory =
        handle {
            if (request.idsCount > 100) invalid("Слишком много пользователей")
            val ids = request.idsList.map { runCatching { UUID.fromString(it) }.getOrNull() ?: invalid("Некорректный id") }.toSet()
            val names = identity.displayNames(ids).mapKeys { it.key.toString() }
            NameDirectory.newBuilder().putAllNames(names).build()
        }

    override suspend fun logout(request: SessionToken): LogoutResult =
        handle {
            identity.logout(request.token)
            LogoutResult.getDefaultInstance()
        }

    private suspend fun <T> handle(action: () -> T): T =
        withContext(Dispatchers.IO) {
            try {
                action()
            } catch (error: BusinessException) {
                val status =
                    when (error.kind) {
                        ErrorKind.VALIDATION -> Status.INVALID_ARGUMENT
                        ErrorKind.UNAUTHENTICATED -> Status.UNAUTHENTICATED
                        ErrorKind.FORBIDDEN -> Status.PERMISSION_DENIED
                        ErrorKind.NOT_FOUND -> Status.NOT_FOUND
                        ErrorKind.CONFLICT -> Status.ALREADY_EXISTS
                        ErrorKind.UNAVAILABLE -> Status.UNAVAILABLE
                        ErrorKind.TIMEOUT -> Status.DEADLINE_EXCEEDED
                        ErrorKind.UPSTREAM -> Status.INTERNAL
                    }
                val trailers = Metadata().apply { put(errorCodeKey, error.code) }
                throw status.withDescription(error.message).asException(trailers)
            } catch (error: CancellationException) {
                throw error
            } catch (error: SQLException) {
                if (error is SQLTransientException || error.sqlState?.startsWith("08") == true) {
                    throw Status.UNAVAILABLE.withDescription("База аккаунтов временно недоступна").asException()
                }
                log.error("Identity database error, SQL state={}", error.sqlState)
                throw Status.INTERNAL.withDescription("Ошибка хранилища аккаунтов").asException()
            } catch (error: Exception) {
                log.error("Identity request failed, type={}", error.javaClass.simpleName)
                throw Status.INTERNAL.withDescription("Ошибка сервиса аккаунтов").asException()
            }
        }

    private fun LoginResult.response(): AccountSession =
        AccountSession
            .newBuilder()
            .setAccount(user.response())
            .setToken(token)
            .setExpiresAt(expiresAt.toString())
            .build()

    private fun User.response(): Account =
        Account
            .newBuilder()
            .setId(id.toString())
            .setName(name)
            .setEmail(email)
            .build()

    private companion object {
        val log = LoggerFactory.getLogger(IdentityGrpcService::class.java)
        val errorCodeKey: Metadata.Key<String> = Metadata.Key.of("unifind-error-code", Metadata.ASCII_STRING_MARSHALLER)
    }
}
