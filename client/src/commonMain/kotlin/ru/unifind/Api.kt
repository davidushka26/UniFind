package ru.unifind

import io.ktor.client.*
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable data class Account(
    val id: String,
    val name: String,
    val email: String,
    val rating: Long? = null,
)

@Serializable data class Session(
    val token: String,
    val user: Account,
)

@Serializable data class ReturnPartner(
    val name: String,
    val rating: Long,
)

@Serializable data class Post(
    val id: String,
    val authorId: String,
    val type: String,
    val category: String,
    val title: String,
    val description: String,
    val campus: String,
    val location: String,
    val eventDate: String,
    val status: String,
    val updatedAt: String,
    val partner: ReturnPartner? = null,
)

@Serializable data class Claim(
    val id: String,
    val postId: String,
    val evidence: String,
    val contact: String,
    val status: String,
    val createdAt: String,
    val updatedAt: String,
    val meetingCampus: String? = null,
)

@Serializable data class Page<T>(
    val items: List<T>,
)

@Serializable private data class Fault(
    val code: String,
    val message: String,
)

class ApiFailure(
    val status: Int,
    override val message: String,
) : Exception(message)

class Api {
    private val http = lazy { networkClient() }

    fun close() {
        if (http.isInitialized()) http.value.close()
    }

    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun request(
        path: String,
        token: String?,
        fields: Map<String, String> = emptyMap(),
        parameters: Map<String, String> = emptyMap(),
        verb: HttpMethod = HttpMethod.Get,
    ): String =
        withContext(Dispatchers.IO) {
            val response =
                http.value.request("http://127.0.0.1:8084/api/v1/$path") {
                    method = verb
                    parameters.forEach { (key, value) -> if (value.isNotBlank()) parameter(key, value.trim()) }
                    if (token != null) bearerAuth(token)
                    if (fields.isNotEmpty()) {
                        contentType(ContentType.Application.Json)
                        setBody(json.encodeToString(fields))
                    }
                    timeout {
                        connectTimeoutMillis = 5000
                        requestTimeoutMillis = if (path.endsWith("/return")) 38000 else 15000
                    }
                }
            val text = response.bodyAsText()
            if (!response.status.isSuccess()) {
                val fault = runCatching { json.decodeFromString<Fault>(text) }.getOrNull()
                val message =
                    when {
                        response.status.value == 401 && token != null -> "Сессия истекла. Войдите снова."
                        response.status.value == 401 -> "Проверьте почту и пароль."
                        fault?.code == "EMAIL_EXISTS" -> "Эта почта уже зарегистрирована. Войдите в аккаунт."
                        response.status.value == 403 -> "Это действие доступно только участнику заявки или автору."
                        response.status.value == 404 -> "Запись не найдена. Обновите список."
                        response.status.value >= 500 -> "Сервис временно недоступен. Проверьте соединение."
                        else -> fault?.message ?: "Не удалось выполнить запрос. Проверьте данные."
                    }
                throw ApiFailure(response.status.value, message)
            }
            text
        }

    suspend fun signIn(
        register: Boolean,
        credentials: Map<String, String>,
    ): Session {
        val path = if (register) "auth/register" else "auth/login"
        return json.decodeFromString(request(path, null, credentials, verb = HttpMethod.Post))
    }

    suspend fun account(token: String): Account = json.decodeFromString(request("me", token))

    suspend fun posts(
        token: String?,
        filters: Map<String, String>,
    ): List<Post> =
        json
            .decodeFromString<Page<Post>>(
                request(if (token == null) "posts" else "me/posts", token, parameters = filters),
            ).items

    suspend fun returns(
        token: String,
        offset: Int,
        postId: String? = null,
    ): List<Post> {
        val params = mapOf("limit" to "100", "offset" to offset.toString(), "postId" to postId.orEmpty())
        return json.decodeFromString<Page<Post>>(request("me/returns", token, parameters = params)).items
    }

    suspend fun post(id: String): Post = json.decodeFromString(request("posts/$id", null))

    suspend fun claims(
        token: String,
        postId: String?,
        offset: Int,
    ): List<Claim> =
        json
            .decodeFromString<Page<Claim>>(
                request(
                    postId?.let { "posts/$it/claims" } ?: "me/claims",
                    token,
                    parameters = mapOf("limit" to "100", "offset" to offset.toString()),
                ),
            ).items

    suspend fun save(
        token: String,
        id: String?,
        fields: Map<String, String>,
    ): Post =
        json.decodeFromString(
            request(
                id?.let { "posts/$it" } ?: "posts",
                token,
                fields,
                verb = if (id == null) HttpMethod.Post else HttpMethod.Put,
            ),
        )

    suspend fun change(
        token: String,
        path: String,
        fields: Map<String, String> = emptyMap(),
    ) {
        request(path, token, fields, verb = HttpMethod.Post)
    }
}

expect fun networkClient(): HttpClient
