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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.slf4j.event.Level
import ru.campus.lostfound.common.*
import ru.campus.lostfound.lostfound.*
import java.util.UUID

fun Application.apiModule(
    identity: IdentityClient,
    posts: PostService,
    claims: ClaimService,
    healthy: () -> Boolean,
    returnItem: suspend (UUID, UUID) -> Post,
) {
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
            val status =
                when (cause.kind) {
                    ErrorKind.VALIDATION -> HttpStatusCode.BadRequest
                    ErrorKind.UNAUTHENTICATED -> HttpStatusCode.Unauthorized
                    ErrorKind.FORBIDDEN -> HttpStatusCode.Forbidden
                    ErrorKind.NOT_FOUND -> HttpStatusCode.NotFound
                    ErrorKind.CONFLICT -> HttpStatusCode.Conflict
                    ErrorKind.UNAVAILABLE -> HttpStatusCode.ServiceUnavailable
                    ErrorKind.TIMEOUT -> HttpStatusCode.GatewayTimeout
                    ErrorKind.UPSTREAM -> HttpStatusCode.BadGateway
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
            call.error(
                status,
                when (status) {
                    HttpStatusCode.Unauthorized -> "UNAUTHENTICATED"
                    HttpStatusCode.NotFound -> "NOT_FOUND"
                    HttpStatusCode.MethodNotAllowed -> "METHOD_NOT_ALLOWED"
                    HttpStatusCode.NotAcceptable -> "NOT_ACCEPTABLE"
                    else -> "UNSUPPORTED_MEDIA_TYPE"
                },
                status.description,
            )
        }
    }
    install(Authentication) {
        bearer("session") {
            realm = "campus"
            authenticate { credential -> identity.authenticate(credential.token) }
        }
    }
    routing {
        get("/health") {
            val ok = withContext(Dispatchers.IO) { healthy() }
            call.respond(if (ok) HttpStatusCode.OK else HttpStatusCode.ServiceUnavailable, HealthResponse(if (ok) "UP" else "DOWN"))
        }
        route("/api/v1") {
            identityRoutes(identity, posts)
            postRoutes(posts, claims, returnItem)
        }
    }
}

private suspend fun ApplicationCall.error(
    status: HttpStatusCode,
    code: String,
    message: String,
) {
    respondText(Json.encodeToString(ApiError(code, message, callId ?: "unknown")), ContentType.Application.Json, status)
}

private fun Route.identityRoutes(
    identity: IdentityClient,
    posts: PostService,
) {
    route("/auth") {
        post("/register") {
            val body = call.receive<RegisterRequest>()
            val result = identity.register(body)
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respond(HttpStatusCode.Created, result)
        }
        post("/login") {
            val body = call.receive<LoginRequest>()
            val result = identity.login(body)
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respond(result)
        }
        authenticate("session") {
            post("/logout") {
                val token = call.request.headers[HttpHeaders.Authorization]!!.substringAfter(' ')
                identity.logout(token)
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
    authenticate("session") {
        get("/me") {
            val user = call.principal<UserResponse>() ?: unauthenticated()
            call.response.header(HttpHeaders.CacheControl, "no-store")
            val actor = call.actor()
            val rating = withContext(Dispatchers.IO) { posts.rating(actor) }
            call.respond(ProfileResponse(user.id, user.name, user.email, rating))
        }
        get("/me/returns") {
            val actor = call.actor()
            val page = call.page()
            val postId = call.request.queryParameters["postId"]?.let { uuidValue(it, "postId") }
            call.response.header(HttpHeaders.CacheControl, "no-store")
            val history = withContext(Dispatchers.IO) { posts.returnsFor(actor, postId, page) }
            val names = identity.displayNames(history.map { it.partnerId.toString() }.toSet())
            val items =
                history.map { entry ->
                    val name = names[entry.partnerId.toString()] ?: "Пользователь"
                    entry.post.response().copy(partner = ReturnPartner(name, entry.partnerRating))
                }
            call.respond(PostPage(items, page.limit, page.offset))
        }
    }
}

private fun Route.postRoutes(
    posts: PostService,
    claims: ClaimService,
    returnItem: suspend (UUID, UUID) -> Post,
) {
    get("/posts") {
        val filter = call.filter()
        val results = withContext(Dispatchers.IO) { posts.search(filter) }
        call.respond(PostPage(results.map { it.response() }, filter.page.limit, filter.page.offset))
    }
    get("/posts/{postId}") {
        val id = call.id("postId")
        val post = withContext(Dispatchers.IO) { posts.get(id) }
        call.respond(post.response())
    }
    authenticate("session") {
        get("/me/posts") {
            val filter = call.filter(call.actor())
            val results = withContext(Dispatchers.IO) { posts.search(filter) }
            call.respond(PostPage(results.map { it.response() }, filter.page.limit, filter.page.offset))
        }
        post("/posts") {
            val actor = call.actor()
            val details = call.receive<PostRequest>().domain()
            val result = withContext(Dispatchers.IO) { posts.create(actor, details) }
            call.response.header(HttpHeaders.Location, "/api/v1/posts/${result.id}")
            call.respond(HttpStatusCode.Created, result.response())
        }
        put("/posts/{postId}") {
            val actor = call.actor()
            val id = call.id("postId")
            val details = call.receive<PostRequest>().domain()
            val post = withContext(Dispatchers.IO) { posts.edit(actor, id, details) }
            call.respond(post.response())
        }
        post("/posts/{postId}/return") {
            val actor = call.actor()
            val id = call.id("postId")
            call.respond(returnItem(actor, id).response())
        }
        post("/posts/{postId}/close") {
            val actor = call.actor()
            val id = call.id("postId")
            val post = withContext(Dispatchers.IO) { posts.finish(actor, id, returned = false) }
            call.respond(post.response())
        }
        post("/posts/{postId}/claims") {
            val actor = call.actor()
            val id = call.id("postId")
            val body = call.receive<ClaimRequest>()
            val claim = withContext(Dispatchers.IO) { claims.submit(actor, id, body.evidence, body.contact, body.meetingCampus) }
            call.response.header(HttpHeaders.Location, "/api/v1/claims/${claim.id}")
            call.respond(HttpStatusCode.Created, claim.response())
        }
        get("/posts/{postId}/claims") {
            val actor = call.actor()
            val id = call.id("postId")
            val page = call.page()
            call.response.header(HttpHeaders.CacheControl, "no-store")
            val results = withContext(Dispatchers.IO) { claims.forPost(actor, id, page) }
            call.respond(ClaimPage(results.map { it.response() }, page.limit, page.offset))
        }
        get("/me/claims") {
            val actor = call.actor()
            val page = call.page()
            call.response.header(HttpHeaders.CacheControl, "no-store")
            val results = withContext(Dispatchers.IO) { claims.mine(actor, page) }
            call.respond(ClaimPage(results.map { it.response() }, page.limit, page.offset))
        }
        get("/claims/{claimId}") {
            val actor = call.actor()
            val id = call.id("claimId")
            call.response.header(HttpHeaders.CacheControl, "no-store")
            val claim = withContext(Dispatchers.IO) { claims.get(actor, id) }
            call.respond(claim.response())
        }
        val actions =
            mapOf(
                "accept" to ClaimAction.ACCEPT,
                "reject" to ClaimAction.REJECT,
                "cancel-acceptance" to ClaimAction.CANCEL_ACCEPTANCE,
                "withdraw" to ClaimAction.WITHDRAW,
            )
        actions.forEach { (path, action) ->
            post("/claims/{claimId}/$path") {
                val actor = call.actor()
                val id = call.id("claimId")
                val claim = withContext(Dispatchers.IO) { claims.change(actor, id, action) }
                call.respond(claim.response())
            }
        }
    }
}
