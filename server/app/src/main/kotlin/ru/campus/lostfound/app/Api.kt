package ru.campus.lostfound.app

import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.plugins.*
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.callid.*
import io.ktor.server.plugins.calllogging.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.campus.lostfound.common.*
import ru.campus.lostfound.identity.IdentityService
import ru.campus.lostfound.lostfound.*
import org.slf4j.event.Level
import java.util.UUID

suspend fun <T> blocking(block: () -> T): T = withContext(Dispatchers.IO) { block() }

fun Application.apiModule(identity: IdentityService, posts: PostService, claims: ClaimService, healthy: () -> Boolean) {
    install(ContentNegotiation) { json() }
    install(CallId) {
        generate { UUID.randomUUID().toString() }
        replyToHeader("X-Request-ID")
    }
    install(CallLogging) {
        level = Level.INFO
        format { call -> "requestId=${call.callId} method=${call.request.httpMethod.value} path=${call.request.path()} status=${call.response.status()?.value}" }
    }
    install(StatusPages) {
        exception<BusinessException> { call, cause ->
            val status = when (cause.kind) {
                ErrorKind.VALIDATION -> HttpStatusCode.BadRequest
                ErrorKind.UNAUTHENTICATED -> HttpStatusCode.Unauthorized
                ErrorKind.FORBIDDEN -> HttpStatusCode.Forbidden
                ErrorKind.NOT_FOUND -> HttpStatusCode.NotFound
                ErrorKind.CONFLICT -> HttpStatusCode.Conflict
            }
            if (status == HttpStatusCode.Unauthorized) call.response.header(HttpHeaders.WWWAuthenticate, "Bearer realm=\"campus\"")
            call.error(status, cause.code, cause.message)
        }
        exception<UnsupportedMediaTypeException> { call, _ -> call.error(HttpStatusCode.UnsupportedMediaType, "UNSUPPORTED_MEDIA_TYPE", "Ожидается Content-Type: application/json") }
        exception<ContentTransformationException> { call, _ -> call.error(HttpStatusCode.BadRequest, "INVALID_BODY", "Некорректный JSON или тип поля") }
        exception<BadRequestException> { call, _ -> call.error(HttpStatusCode.BadRequest, "INVALID_REQUEST", "Некорректный запрос") }
        exception<SerializationException> { call, _ -> call.error(HttpStatusCode.BadRequest, "INVALID_BODY", "Некорректный JSON") }
        exception<Throwable> { call, cause ->
            if (cause is CancellationException) throw cause
            // Do not log request bodies, contacts, credentials or SQL parameter values.
            this@apiModule.log.error("Unhandled error requestId={} type={}", call.callId, cause.javaClass.name)
            call.error(HttpStatusCode.InternalServerError, "INTERNAL_ERROR", "Внутренняя ошибка сервера")
        }
        status(HttpStatusCode.Unauthorized, HttpStatusCode.NotFound, HttpStatusCode.MethodNotAllowed, HttpStatusCode.NotAcceptable, HttpStatusCode.UnsupportedMediaType) { call, status ->
            call.error(status, when (status) {
                HttpStatusCode.Unauthorized -> "UNAUTHENTICATED"
                HttpStatusCode.NotFound -> "NOT_FOUND"
                HttpStatusCode.MethodNotAllowed -> "METHOD_NOT_ALLOWED"
                HttpStatusCode.NotAcceptable -> "NOT_ACCEPTABLE"
                else -> "UNSUPPORTED_MEDIA_TYPE"
            }, status.description)
        }
    }
    install(Authentication) {
        bearer("session") {
            realm = "campus"
            authenticate { credential -> blocking { identity.authenticate(credential.token) }?.let { UserIdPrincipal(it.id.toString()) } }
        }
    }
    routing {
        get("/health") {
            val ok = blocking(healthy)
            call.respond(if (ok) HttpStatusCode.OK else HttpStatusCode.ServiceUnavailable, HealthResponse(if (ok) "UP" else "DOWN"))
        }
        route("/api/v1") {
            identityRoutes(identity)
            postRoutes(posts, claims)
        }
    }
}
private suspend fun ApplicationCall.error(status: HttpStatusCode, code: String, message: String) {
    // Error responses remain JSON even if the client requested an unsupported representation.
    respondText(Json.encodeToString(ApiError(code, message, callId ?: "unknown")), ContentType.Application.Json, status)
}

private fun Route.identityRoutes(identity: IdentityService) {
    route("/auth") {
        post("/register") {
            val body = call.receive<RegisterRequest>()
            val result = blocking { identity.register(body.name, body.email, body.password) }
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respond(HttpStatusCode.Created, result.response())
        }
        post("/login") {
            val body = call.receive<LoginRequest>()
            val result = blocking { identity.login(body.email, body.password) }
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respond(result.response())
        }
        authenticate("session") {
            post("/logout") {
                val token = call.request.headers[HttpHeaders.Authorization]!!.substringAfter(' ')
                blocking { identity.logout(token) }
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
    authenticate("session") {
        get("/me") {
            val token = call.request.headers[HttpHeaders.Authorization]!!.substringAfter(' ')
            val user = blocking { identity.authenticate(token) } ?: unauthenticated()
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respond(user.response())
        }
    }
}

private fun Route.postRoutes(posts: PostService, claims: ClaimService) {
    get("/posts") {
        val filter = call.filter()
        call.respond(PostPage(blocking { posts.search(filter) }.map { it.response() }, filter.page.limit, filter.page.offset))
    }
    get("/posts/{postId}") {
        val id = call.id("postId")
        call.respond(blocking { posts.get(id) }.response())
    }
    authenticate("session") {
        get("/me/posts") {
            val filter = call.filter(call.actor())
            call.respond(PostPage(blocking { posts.search(filter) }.map { it.response() }, filter.page.limit, filter.page.offset))
        }
        post("/posts") {
            val actor = call.actor()
            val details = call.receive<PostRequest>().domain()
            val result = blocking { posts.create(actor, details) }
            call.response.header(HttpHeaders.Location, "/api/v1/posts/${result.id}")
            call.respond(HttpStatusCode.Created, result.response())
        }
        put("/posts/{postId}") {
            val actor = call.actor()
            val id = call.id("postId")
            val details = call.receive<PostRequest>().domain()
            call.respond(blocking { posts.edit(actor, id, details) }.response())
        }
        post("/posts/{postId}/return") {
            val actor = call.actor()
            val id = call.id("postId")
            call.respond(blocking { posts.finish(actor, id, returned = true) }.response())
        }
        post("/posts/{postId}/close") {
            val actor = call.actor()
            val id = call.id("postId")
            call.respond(blocking { posts.finish(actor, id, returned = false) }.response())
        }
        post("/posts/{postId}/claims") {
            val actor = call.actor()
            val id = call.id("postId")
            val body = call.receive<ClaimRequest>()
            val claim = blocking { claims.submit(actor, id, body.evidence, body.contact) }
            call.response.header(HttpHeaders.Location, "/api/v1/claims/${claim.id}")
            call.respond(HttpStatusCode.Created, claim.response())
        }
        get("/posts/{postId}/claims") {
            val actor = call.actor()
            val id = call.id("postId")
            val page = call.page()
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respond(ClaimPage(blocking { claims.forPost(actor, id, page) }.map { it.response() }, page.limit, page.offset))
        }
        get("/me/claims") {
            val actor = call.actor()
            val page = call.page()
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respond(ClaimPage(blocking { claims.mine(actor, page) }.map { it.response() }, page.limit, page.offset))
        }
        get("/claims/{claimId}") {
            val actor = call.actor()
            val id = call.id("claimId")
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respond(blocking { claims.get(actor, id) }.response())
        }
        val actions = mapOf("accept" to ClaimAction.ACCEPT, "reject" to ClaimAction.REJECT,
            "cancel-acceptance" to ClaimAction.CANCEL_ACCEPTANCE, "withdraw" to ClaimAction.WITHDRAW)
        actions.forEach { (path, action) ->
            post("/claims/{claimId}/$path") {
                val actor = call.actor()
                val id = call.id("claimId")
                call.respond(blocking { claims.change(actor, id, action) }.response())
            }
        }
    }
}
