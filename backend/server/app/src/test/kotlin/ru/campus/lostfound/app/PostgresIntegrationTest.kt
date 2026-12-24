package ru.campus.lostfound.app

import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder
import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.jupiter.api.*
import org.junit.jupiter.api.Test
import ru.campus.lostfound.common.*
import ru.campus.lostfound.identity.*
import ru.campus.lostfound.identity.runtime.*
import ru.campus.lostfound.lostfound.*
import ru.campus.lostfound.storage.*
import java.time.*
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.*

@Tag("integration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PostgresIntegrationTest {
    private val clock = Clock.fixed(Instant.parse("2026-01-10T12:00:00Z"), ZoneOffset.UTC)
    private val passwords = Pbkdf2Passwords()
    private val tokens = SecureSessionTokens()
    private val config by lazy {
        fun required(key: String) =
            System.getenv(key)?.takeIf { it.isNotBlank() }
                ?: error("$key is required. Run integrationTest with a dedicated PostgreSQL database; see README.")
        val url = required("TEST_DB_URL")
        require(url.substringBefore('?').substringAfterLast('/').endsWith("_test")) {
            "Integration tests delete test data: database name MUST end with _test."
        }
        DatabaseConfig(url, required("TEST_DB_USER"), required("TEST_DB_PASSWORD"), 6)
    }
    private val database = lazy { Database(config) }
    private val db by database
    private val store by lazy { JdbcLostFoundStore(db.dataSource) }
    private val posts by lazy { PostService(store, clock) }
    private val claims by lazy { ClaimService(store, clock) }
    private val identity by lazy {
        IdentityService(JdbcIdentityStore(db.dataSource), passwords, tokens, clock, Duration.ofHours(1))
    }
    private val grpcServer =
        lazy {
            NettyServerBuilder
                .forPort(0)
                .addService(IdentityGrpcService(identity))
                .build()
                .start()
        }
    private val rpcClient = lazy { IdentityClient("127.0.0.1:${grpcServer.value.port}", 3000) }
    private val rpc by rpcClient
    private val password = "test password 123!"
    private val details =
        PostDetails(
            PostType.FOUND,
            "Наушники",
            "Найдены возле аудитории 101",
            Category.ELECTRONICS,
            "A",
            "101",
            LocalDate.of(2026, 1, 9),
        )

    @BeforeAll fun migrate() {
        db.migrate("identity")
        db.migrate("lost_found")
        db.migrate("lost_found")
    }

    @BeforeEach fun clearTestData() {
        db.dataSource.connection.use { connection ->
            connection.createStatement().use { it.execute("TRUNCATE identity.users, lost_found.posts CASCADE") }
        }
    }

    @AfterAll
    fun disconnect() {
        try {
            if (rpcClient.isInitialized()) rpc.close()
        } finally {
            try {
                if (grpcServer.isInitialized()) grpcServer.value.shutdownNow().awaitTermination(5, TimeUnit.SECONDS)
            } finally {
                if (database.isInitialized()) db.close()
            }
        }
    }

    private fun user(name: String) = identity.register(name, "$name@example.org", password)

    private fun TestApplicationBuilder.mount() {
        application {
            apiModule(rpc, posts, claims, db::isHealthy) { actor, id ->
                withContext(Dispatchers.IO) { posts.finish(actor, id, true) }
            }
        }
    }

    private suspend fun HttpClient.jsonRequest(
        method: HttpMethod,
        path: String,
        body: String? = null,
        token: String? = null,
    ): HttpResponse =
        request("/api/v1$path") {
            this.method = method
            if (token != null) bearerAuth(token)
            if (body != null) {
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        }

    private suspend fun HttpResponse.json() = Json.parseToJsonElement(bodyAsText()).jsonObject

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    private suspend fun HttpResponse.expect(status: HttpStatusCode): JsonObject {
        assertEquals(status, this.status, bodyAsText())
        return json()
    }

    private fun postBody(type: String = "FOUND") = """{"type":"$type","title":"Наушники","description":"Найдены возле аудитории 101","category":"ELECTRONICS","campus":"A","location":"101","eventDate":"2026-01-09"}"""

    private val claimBody = """{"evidence":"Внутри чехла наклейка с котом","contact":"@owner_private"}"""

    @Test fun `campus filter includes legacy names and meeting campus stays private`() =
        testApplication {
            mount()
            val author = user("Author")
            val student = user("Student")
            val old = posts.create(author.user.id, details.copy(campus = "Ломоносова"))
            val current = posts.create(author.user.id, details.copy(campus = "Ломо"))
            val kronva = posts.create(author.user.id, details.copy(campus = "Кронва"))

            suspend fun search(campus: String) =
                client
                    .jsonRequest(HttpMethod.Get, "/posts?campus=$campus")
                    .expect(HttpStatusCode.OK)
                    .getValue("items")
                    .jsonArray

            val lomo = search("Ломо")
            assertEquals(setOf(old.id.toString(), current.id.toString()), lomo.map { it.jsonObject.text("id") }.toSet())
            assertTrue(lomo.all { it.jsonObject.text("campus") == "Ломо" })
            assertEquals(kronva.id.toString(), search("Кронва").single().jsonObject.text("id"))

            val path = "/posts/${old.id}/claims"
            val body = """{"evidence":"Наклейка внутри чехла","contact":"@student","meetingCampus":"Вязьма"}"""
            client.jsonRequest(HttpMethod.Post, path, body.replace("Вязьма", "Другое"), student.token).expect(HttpStatusCode.BadRequest)
            client.jsonRequest(HttpMethod.Post, path, body, student.token).expect(HttpStatusCode.Created)
            for ((route, token) in listOf(path to author.token, "/me/claims" to student.token)) {
                val list =
                    client
                        .jsonRequest(HttpMethod.Get, route, token = token)
                        .expect(HttpStatusCode.OK)
                        .getValue("items")
                        .jsonArray
                assertEquals("Вязьма", list.single().jsonObject.text("meetingCampus"))
            }
            assertTrue(search("Вязьма").isEmpty())
            val publicPost = client.jsonRequest(HttpMethod.Get, "/posts/${old.id}").expect(HttpStatusCode.OK)
            assertFalse(publicPost.containsKey("meetingCampus"))
        }

    @Test fun `complete HTTP journey returns item and closes competing claim`() =
        testApplication {
            mount()
            val owner =
                client
                    .jsonRequest(
                        HttpMethod.Post,
                        "/auth/register",
                        """{"name":"Finder","email":"finder@example.org","password":"$password"}""",
                    ).expect(HttpStatusCode.Created)
                    .text("token")
            val claimant =
                client
                    .jsonRequest(
                        HttpMethod.Post,
                        "/auth/register",
                        """{"name":"Student","email":"student@example.org","password":"$password"}""",
                    ).expect(HttpStatusCode.Created)
                    .text("token")
            val other = user("Other")
            val postResponse = client.jsonRequest(HttpMethod.Post, "/posts", postBody(), owner)
            val id = postResponse.expect(HttpStatusCode.Created).text("id")
            assertEquals("/api/v1/posts/$id", postResponse.headers[HttpHeaders.Location])
            assertNotNull(postResponse.headers["X-Request-ID"])
            val claim =
                client
                    .jsonRequest(HttpMethod.Post, "/posts/$id/claims", claimBody, claimant)
                    .expect(HttpStatusCode.Created)
                    .text("id")
            val competing =
                client
                    .jsonRequest(HttpMethod.Post, "/posts/$id/claims", claimBody, other.token)
                    .expect(HttpStatusCode.Created)
                    .text("id")
            client
                .jsonRequest(HttpMethod.Post, "/claims/$claim/accept", token = owner)
                .expect(HttpStatusCode.OK)
                .also { assertEquals("ACCEPTED", it.text("status")) }
            client
                .jsonRequest(HttpMethod.Post, "/posts/$id/return", token = owner)
                .expect(HttpStatusCode.OK)
                .also { assertEquals("RETURNED", it.text("status")) }
            client
                .jsonRequest(HttpMethod.Get, "/claims/$claim", token = claimant)
                .expect(HttpStatusCode.OK)
                .also { assertEquals("COMPLETED", it.text("status")) }
            client
                .jsonRequest(HttpMethod.Get, "/claims/$competing", token = other.token)
                .expect(HttpStatusCode.OK)
                .also { assertEquals("CLOSED", it.text("status")) }
            val active = client.jsonRequest(HttpMethod.Get, "/posts").expect(HttpStatusCode.OK)
            assertTrue(active.getValue("items").jsonArray.isEmpty())
            client
                .jsonRequest(HttpMethod.Post, "/posts/$id/claims", claimBody, other.token)
                .expect(HttpStatusCode.Conflict)
            client.jsonRequest(HttpMethod.Post, "/posts/$id/return", token = owner).expect(HttpStatusCode.Conflict)
        }

    @Test fun `return partners are private and only the finder earns a point for either post type`() =
        testApplication {
            mount()
            val finder = user("Finder")
            val owner = user("Owner")
            val other = user("Other")

            suspend fun rating(token: String) =
                client
                    .jsonRequest(HttpMethod.Get, "/me", token = token)
                    .expect(HttpStatusCode.OK)
                    .text("rating")
                    .toLong()

            suspend fun history(
                token: String,
                query: String = "",
            ) = client
                .jsonRequest(HttpMethod.Get, "/me/returns$query", token = token)
                .expect(HttpStatusCode.OK)
                .getValue("items")
                .jsonArray
            assertEquals(HttpStatusCode.Unauthorized, client.jsonRequest(HttpMethod.Get, "/me/returns").status)
            val closed = posts.create(finder.user.id, details)
            posts.finish(finder.user.id, closed.id, false)
            assertEquals(0L, rating(finder.token))
            assertTrue(history(finder.token).isEmpty())
            for ((index, type) in listOf(PostType.FOUND, PostType.LOST).withIndex()) {
                val (author, applicant) = if (type == PostType.FOUND) finder to owner else owner to finder
                val post = posts.create(author.user.id, details.copy(type = type))
                claims.submit(other.user.id, post.id, "Someone else's claim", "@other")
                val claim = claims.submit(applicant.user.id, post.id, "Blue sticker inside", "@applicant")
                claims.change(author.user.id, claim.id, ClaimAction.ACCEPT)
                assertEquals(index.toLong(), rating(finder.token))
                posts.finish(author.user.id, post.id, true)
                val query = "?postId=${post.id}"
                val item = history(owner.token, query).single().jsonObject
                assertEquals("Finder", item.getValue("partner").jsonObject.text("name"))
                assertEquals((index + 1).toString(), item.getValue("partner").jsonObject.text("rating"))
                assertEquals(
                    "Owner",
                    history(finder.token, query)
                        .single()
                        .jsonObject
                        .getValue("partner")
                        .jsonObject
                        .text("name"),
                )
                assertFalse(item.toString().contains("@"))
                assertTrue(history(other.token, query).isEmpty())
                assertFalse(client.jsonRequest(HttpMethod.Get, "/posts/${post.id}").json().containsKey("partner"))
            }
            assertEquals(2L, rating(finder.token))
            assertEquals(0L, rating(owner.token))
            assertEquals(0L, rating(other.token))
            assertEquals(2, history(owner.token).size)
            assertEquals(1, history(finder.token, "?limit=1&offset=1").size)
        }

    @Test fun `authentication has real sessions logout expiry and password verification`() =
        testApplication {
            mount()
            val user = user("Student")
            assertFalse(user.user.passwordHash.contains(password))
            assertNull(identity.authenticate("not-a-token"))
            client
                .jsonRequest(
                    HttpMethod.Post,
                    "/auth/login",
                    """{"email":"student@example.org","password":"incorrect password"}""",
                ).expect(HttpStatusCode.Unauthorized)
            client
                .jsonRequest(
                    HttpMethod.Post,
                    "/auth/register",
                    """{"name":"Duplicate","email":" STUDENT@EXAMPLE.ORG ","password":"$password"}""",
                ).expect(HttpStatusCode.Conflict)
            val login =
                client
                    .jsonRequest(
                        HttpMethod.Post,
                        "/auth/login",
                        """{"email":" STUDENT@EXAMPLE.ORG ","password":"$password"}""",
                    ).expect(HttpStatusCode.OK)
            val token = login.text("token")
            assertFalse(login.toString().contains("passwordHash"))
            client.jsonRequest(HttpMethod.Get, "/me", token = token).expect(HttpStatusCode.OK)
            assertEquals(HttpStatusCode.NoContent, client.jsonRequest(HttpMethod.Post, "/auth/logout", token = token).status)
            client.jsonRequest(HttpMethod.Get, "/me", token = token).expect(HttpStatusCode.Unauthorized)
            val later =
                IdentityService(
                    JdbcIdentityStore(db.dataSource),
                    passwords,
                    tokens,
                    Clock.offset(clock, Duration.ofHours(1)),
                    Duration.ofHours(1),
                )
            assertNull(later.authenticate(user.token))
            db.dataSource.connection.use { connection ->
                connection.createStatement().use { statement ->
                    statement.executeQuery("SELECT token_hash FROM identity.sessions").use { rows ->
                        while (rows.next()) {
                            assertEquals(64, rows.getString(1).length)
                            assertNotEquals(user.token, rows.getString(1))
                        }
                    }
                }
            }
        }

    @Test fun `HTTP rejects malformed inputs and reports meaningful status and error body`() =
        testApplication {
            mount()
            val token = user("Owner").token
            val cases =
                listOf(
                    "/posts/not-a-uuid" to HttpStatusCode.BadRequest,
                    "/posts/${UUID.randomUUID()}" to HttpStatusCode.NotFound,
                    "/posts?limit=101" to HttpStatusCode.BadRequest,
                    "/posts?offset=-1" to HttpStatusCode.BadRequest,
                    "/posts?limit=abc" to HttpStatusCode.BadRequest,
                    "/posts?type=bad" to HttpStatusCode.BadRequest,
                    "/posts?dateFrom=2026-02-30" to HttpStatusCode.BadRequest,
                    "/posts?dateFrom=2026-01-10&dateTo=2026-01-01" to HttpStatusCode.BadRequest,
                    "/absent" to HttpStatusCode.NotFound,
                )
            for ((path, status) in cases) {
                val error = client.jsonRequest(HttpMethod.Get, path).expect(status)
                assertTrue(error.text("code").isNotBlank())
                assertTrue(error.text("requestId").isNotBlank())
            }
            client.jsonRequest(HttpMethod.Post, "/posts", postBody()).expect(HttpStatusCode.Unauthorized)
            for (body in listOf(
                "{broken",
                "{}",
                postBody().replace("2026-01-09", "2099-01-01"),
                postBody().replace("ELECTRONICS", "INVALID"),
                postBody().replace("Наушники", "x"),
            )) {
                client.jsonRequest(HttpMethod.Post, "/posts", body, token).expect(HttpStatusCode.BadRequest)
            }
            val wrongType =
                client.post("/api/v1/posts") {
                    bearerAuth(token)
                    contentType(ContentType.Text.Plain)
                    setBody(postBody())
                }
            wrongType.expect(HttpStatusCode.UnsupportedMediaType)
            client.get("/health").expect(HttpStatusCode.OK).also { assertEquals("UP", it.text("status")) }
        }

    @Test fun `ownership and privacy are enforced and duplicate claims are rejected`() =
        testApplication {
            mount()
            val owner = user("Owner")
            val student = user("Student")
            val outsider = user("Outsider")
            val post = posts.create(owner.user.id, details)
            client.jsonRequest(HttpMethod.Post, "/posts/${post.id}/claims", claimBody, owner.token).expect(HttpStatusCode.Conflict)
            val claim =
                client
                    .jsonRequest(HttpMethod.Post, "/posts/${post.id}/claims", claimBody, student.token)
                    .expect(HttpStatusCode.Created)
                    .text("id")
            client.jsonRequest(HttpMethod.Post, "/posts/${post.id}/claims", claimBody, student.token).expect(HttpStatusCode.Conflict)
            client.jsonRequest(HttpMethod.Get, "/claims/$claim", token = outsider.token).expect(HttpStatusCode.Forbidden)
            client.jsonRequest(HttpMethod.Get, "/posts/${post.id}/claims", token = student.token).expect(HttpStatusCode.Forbidden)
            client.jsonRequest(HttpMethod.Post, "/claims/$claim/accept", token = student.token).expect(HttpStatusCode.Forbidden)
            client.jsonRequest(HttpMethod.Post, "/claims/$claim/withdraw", token = owner.token).expect(HttpStatusCode.Forbidden)
            client.jsonRequest(HttpMethod.Put, "/posts/${post.id}", postBody(), outsider.token).expect(HttpStatusCode.Forbidden)
            client.jsonRequest(HttpMethod.Post, "/posts/${post.id}/close", token = outsider.token).expect(HttpStatusCode.Forbidden)
            val public = client.jsonRequest(HttpMethod.Get, "/posts").bodyAsText()
            assertFalse(public.contains("@owner_private"))
            assertFalse(public.contains("Внутри чехла"))
            val mine = client.jsonRequest(HttpMethod.Get, "/me/claims", token = student.token).expect(HttpStatusCode.OK)
            assertEquals(1, mine.getValue("items").jsonArray.size)
            val ownerList = client.jsonRequest(HttpMethod.Get, "/posts/${post.id}/claims", token = owner.token).expect(HttpStatusCode.OK)
            assertEquals(1, ownerList.getValue("items").jsonArray.size)
        }

    @Test fun `cancel withdraw reject resubmit and close form a complete alternate workflow`() =
        testApplication {
            mount()
            val owner = user("Owner")
            val student = user("Student")
            val post = posts.create(owner.user.id, details.copy(type = PostType.LOST))
            val first = claims.submit(student.user.id, post.id, "Нашёл рядом с аудиторией", "@student")
            client.jsonRequest(HttpMethod.Post, "/posts/${post.id}/return", token = owner.token).expect(HttpStatusCode.Conflict)
            for ((action, status) in listOf("accept" to "ACCEPTED", "cancel-acceptance" to "PENDING", "reject" to "REJECTED")) {
                client
                    .jsonRequest(HttpMethod.Post, "/claims/${first.id}/$action", token = owner.token)
                    .expect(HttpStatusCode.OK)
                    .also { assertEquals(status, it.text("status")) }
            }
            client.jsonRequest(HttpMethod.Post, "/claims/${first.id}/accept", token = owner.token).expect(HttpStatusCode.Conflict)
            val second = claims.submit(student.user.id, post.id, "Проверил отличительные признаки", "@student")
            claims.change(owner.user.id, second.id, ClaimAction.ACCEPT)
            client
                .jsonRequest(HttpMethod.Post, "/claims/${second.id}/withdraw", token = student.token)
                .expect(HttpStatusCode.OK)
                .also { assertEquals("WITHDRAWN", it.text("status")) }
            val third = claims.submit(student.user.id, post.id, "Теперь точно моя вещь", "@student")
            claims.change(owner.user.id, third.id, ClaimAction.ACCEPT)
            client.jsonRequest(HttpMethod.Post, "/posts/${post.id}/close", token = owner.token).expect(HttpStatusCode.OK)
            assertEquals(ClaimStatus.CLOSED, claims.get(student.user.id, third.id).status)
            assertEquals(PostStatus.CLOSED, posts.get(post.id).status)
        }

    @Test fun `search edit and pagination work on stored data`() =
        testApplication {
            mount()
            val owner = user("Owner")
            val found = posts.create(owner.user.id, details.copy(campus = "Главный"))
            posts.create(owner.user.id, details.copy(type = PostType.LOST, category = Category.KEYS, campus = "B", title = "Ключи 100%"))
            val filtered =
                client
                    .jsonRequest(
                        HttpMethod.Get,
                        "/posts?type=FOUND&category=ELECTRONICS&campus=главный&dateFrom=2026-01-09&dateTo=2026-01-09&q=науш",
                    ).expect(HttpStatusCode.OK)
                    .getValue("items")
                    .jsonArray
            assertEquals(1, filtered.size)
            assertEquals(found.id.toString(), filtered[0].jsonObject.text("id"))
            assertEquals(
                1,
                client
                    .jsonRequest(HttpMethod.Get, "/posts?q=100%25")
                    .expect(HttpStatusCode.OK)
                    .getValue("items")
                    .jsonArray.size,
            )
            assertEquals(
                1,
                client
                    .jsonRequest(HttpMethod.Get, "/posts?limit=1&offset=1")
                    .expect(HttpStatusCode.OK)
                    .getValue("items")
                    .jsonArray.size,
            )
            assertEquals(
                0,
                client
                    .jsonRequest(HttpMethod.Get, "/posts?offset=2")
                    .expect(HttpStatusCode.OK)
                    .getValue("items")
                    .jsonArray.size,
            )
            client
                .jsonRequest(HttpMethod.Put, "/posts/${found.id}", postBody().replace("Наушники", "Белые наушники"), owner.token)
                .expect(HttpStatusCode.OK)
                .also { assertEquals("Белые наушники", it.text("title")) }
            assertEquals("Белые наушники", posts.get(found.id).details.title)
            val mine = client.jsonRequest(HttpMethod.Get, "/me/posts", token = owner.token).expect(HttpStatusCode.OK)
            assertEquals(2, mine.getValue("items").jsonArray.size)
        }

    @Test fun `simultaneous HTTP accept requests produce one success and one conflict`() =
        testApplication {
            mount()
            val owner = user("Owner")
            val student = user("Student")
            val other = user("Other")
            val post = posts.create(owner.user.id, details)
            val first = claims.submit(student.user.id, post.id, "Чехол с наклейкой кота", "@student")
            val second = claims.submit(other.user.id, post.id, "Чехол с наклейкой кота", "@other")
            startApplication()
            val results =
                coroutineScope {
                    listOf(first, second)
                        .map { claim ->
                            async(Dispatchers.IO) {
                                client.jsonRequest(HttpMethod.Post, "/claims/${claim.id}/accept", token = owner.token).status.value
                            }
                        }.awaitAll()
                }
            assertEquals(listOf(200, 409), results.sorted())
            assertEquals(1, claims.forPost(owner.user.id, post.id, PageRequest()).count { it.status == ClaimStatus.ACCEPTED })
        }

    @Test fun `simultaneous duplicate submissions are serialized`() {
        val owner = user("Owner")
        val student = user("Student")
        val post = posts.create(owner.user.id, details)
        val outcomes =
            race(
                { claims.submit(student.user.id, post.id, "Чехол с наклейкой кота", "@student") },
                { claims.submit(student.user.id, post.id, "Чехол с наклейкой кота", "@student") },
            )
        assertEquals(1, outcomes.count { it.isSuccess })
        assertEquals("DUPLICATE_CLAIM", (outcomes.single { it.isFailure }.exceptionOrNull() as BusinessException).code)
    }

    @Test fun `return racing withdrawal cannot create inconsistent state`() {
        val owner = user("Owner")
        val student = user("Student")
        val post = posts.create(owner.user.id, details)
        val claim = claims.submit(student.user.id, post.id, "На чехле наклейка кота", "@student")
        claims.change(owner.user.id, claim.id, ClaimAction.ACCEPT)
        val results =
            race(
                { posts.finish(owner.user.id, post.id, true) },
                { claims.change(student.user.id, claim.id, ClaimAction.WITHDRAW) },
            )
        assertEquals(1, results.count { it.isSuccess })
        val afterPost = posts.get(post.id)
        val afterClaim = claims.get(student.user.id, claim.id)
        if (afterPost.status == PostStatus.RETURNED) {
            assertEquals(ClaimStatus.COMPLETED, afterClaim.status)
        } else {
            assertEquals(PostStatus.ACTIVE, afterPost.status)
            assertEquals(ClaimStatus.WITHDRAWN, afterClaim.status)
        }
    }

    @Test fun `exception rolls back post and claims together`() {
        val owner = user("Owner")
        val student = user("Student")
        val post = posts.create(owner.user.id, details)
        val claim = claims.submit(student.user.id, post.id, "На чехле наклейка кота", "@student")
        claims.change(owner.user.id, claim.id, ClaimAction.ACCEPT)
        assertFailsWith<IllegalStateException> {
            store.transaction {
                lockPost(post.id)
                update(post.copy(status = PostStatus.RETURNED))
                finishClaims(post.id, true, clock.instant())
                error("Simulated failure between writes and commit")
            }
        }
        assertEquals(PostStatus.ACTIVE, posts.get(post.id).status)
        assertEquals(ClaimStatus.ACCEPTED, claims.get(student.user.id, claim.id).status)
    }

    @Test fun `database unique index protects accepted claim invariant independently of service`() {
        val owner = user("Owner")
        val student = user("Student")
        val other = user("Other")
        val post = posts.create(owner.user.id, details)
        val a = claims.submit(student.user.id, post.id, "На чехле наклейка кота", "@student")
        val b = claims.submit(other.user.id, post.id, "На чехле наклейка кота", "@other")
        claims.change(owner.user.id, a.id, ClaimAction.ACCEPT)
        assertFailsWith<BusinessException> {
            store.transaction { update(b.copy(status = ClaimStatus.ACCEPTED)) }
        }
        assertEquals(ClaimStatus.PENDING, claims.get(other.user.id, b.id).status)
    }

    @Test fun `data and session survive a new application and database pool`() {
        val owner = user("Owner")
        val post = posts.create(owner.user.id, details)
        Database(config).use { reopened ->
            reopened.migrate("lost_found")
            reopened.migrate("identity")
            val newIdentity = IdentityService(JdbcIdentityStore(reopened.dataSource), passwords, tokens, clock, Duration.ofHours(1))
            val newStore = JdbcLostFoundStore(reopened.dataSource)
            val newServer =
                NettyServerBuilder
                    .forPort(0)
                    .addService(IdentityGrpcService(newIdentity))
                    .build()
                    .start()
            try {
                IdentityClient("127.0.0.1:${newServer.port}", 3000).use { newClient ->
                    val newPosts = PostService(newStore, clock)
                    testApplication {
                        application {
                            apiModule(newClient, newPosts, ClaimService(newStore, clock), reopened::isHealthy) { actor, id ->
                                withContext(Dispatchers.IO) { newPosts.finish(actor, id, true) }
                            }
                        }
                        client.jsonRequest(HttpMethod.Get, "/me", token = owner.token).expect(HttpStatusCode.OK)
                        client
                            .jsonRequest(HttpMethod.Get, "/posts/${post.id}")
                            .expect(HttpStatusCode.OK)
                            .also { assertEquals(post.id.toString(), it.text("id")) }
                    }
                }
            } finally {
                newServer.shutdownNow().awaitTermination(5, TimeUnit.SECONDS)
            }
        }
    }

    @Test fun `invalid Unicode is rejected and text lengths match PostgreSQL characters`() =
        testApplication {
            mount()
            val owner = user("Owner")
            val student = user("Student")
            for (title in listOf("Head\\u0000phones", "Head\\ud800phones", "Head\\udc00phones", "🔑a")) {
                client
                    .jsonRequest(HttpMethod.Post, "/posts", postBody().replace("Наушники", title), owner.token)
                    .expect(HttpStatusCode.BadRequest)
            }
            val title = "🔑".repeat(120)
            val created =
                client
                    .jsonRequest(HttpMethod.Post, "/posts", postBody().replace("Наушники", title), owner.token)
                    .expect(HttpStatusCode.Created)
            assertEquals(title, created.text("title"))
            val id = created.text("id")
            client
                .jsonRequest(HttpMethod.Post, "/posts", postBody().replace("Наушники", title + "🔑"), owner.token)
                .expect(HttpStatusCode.BadRequest)
            client
                .jsonRequest(HttpMethod.Post, "/posts/$id/claims", claimBody.replace("@owner_private", "@own\\u0000er"), student.token)
                .expect(HttpStatusCode.BadRequest)
            for (query in listOf("q=abc%00def", "campus=A%00B", "q=%20%20")) {
                client.jsonRequest(HttpMethod.Get, "/posts?$query").expect(HttpStatusCode.BadRequest)
            }
            client
                .jsonRequest(
                    HttpMethod.Post,
                    "/auth/register",
                    """{"name":"🔑","email":"emoji@example.org","password":"$password"}""",
                ).expect(HttpStatusCode.BadRequest)
        }

    @Test fun `date filters reject expanded and zero years before reaching the database`() =
        testApplication {
            mount()
            for (date in listOf("%2B999999999-01-01", "%2B10000-01-01", "0000-01-01", "-0001-01-01")) {
                client.jsonRequest(HttpMethod.Get, "/posts?dateFrom=$date").expect(HttpStatusCode.BadRequest)
            }
            client.jsonRequest(HttpMethod.Get, "/posts?dateFrom=0001-01-01&dateTo=9999-12-31").expect(HttpStatusCode.OK)
        }

    @Test fun `HTTP negotiation and method errors keep the JSON error contract`() =
        testApplication {
            mount()
            val unsupported = client.get("/api/v1/posts") { accept(ContentType.Application.Xml) }
            val error = unsupported.expect(HttpStatusCode.NotAcceptable)
            assertEquals("NOT_ACCEPTABLE", error.text("code"))
            assertEquals(unsupported.headers["X-Request-ID"], error.text("requestId"))
            assertEquals(ContentType.Application.Json, unsupported.contentType()?.withoutParameters())
            client
                .jsonRequest(HttpMethod.Delete, "/posts")
                .expect(HttpStatusCode.MethodNotAllowed)
                .also { assertEquals("METHOD_NOT_ALLOWED", it.text("code")) }
            val unauthenticated = client.jsonRequest(HttpMethod.Get, "/me")
            unauthenticated.expect(HttpStatusCode.Unauthorized)
            assertTrue(unauthenticated.headers[HttpHeaders.WWWAuthenticate]?.startsWith("Bearer") == true)
        }

    @Test fun `simultaneous registrations cannot create duplicate identities`() {
        val results =
            race(
                { identity.register("First", "same@example.org", password) },
                { identity.register("Second", "SAME@EXAMPLE.ORG", password) },
            )
        assertEquals(1, results.count { it.isSuccess })
        assertEquals("EMAIL_EXISTS", (results.single { it.isFailure }.exceptionOrNull() as BusinessException).code)
        assertNotNull(identity.login("same@example.org", password))
    }

    @Test fun `closing a post while submitting cannot leave an open claim`() {
        val owner = user("Owner")
        val student = user("Student")
        val post = posts.create(owner.user.id, details)
        val results =
            race(
                { posts.finish(owner.user.id, post.id, false) },
                { claims.submit(student.user.id, post.id, "На чехле наклейка кота", "@student") },
            )
        assertTrue(results.first().isSuccess)
        assertEquals(PostStatus.CLOSED, posts.get(post.id).status)
        val stored = claims.forPost(owner.user.id, post.id, PageRequest())
        assertTrue(stored.all { it.status == ClaimStatus.CLOSED })
        if (results.last().isFailure) {
            assertEquals("POST_INACTIVE", (results.last().exceptionOrNull() as BusinessException).code)
            assertTrue(stored.isEmpty())
        }
    }

    @Test
    fun `a repeated activity returns the previously committed result`() {
        val finder = user("Finder")
        val owner = user("Owner")
        val post = posts.create(finder.user.id, details)
        val claim = claims.submit(owner.user.id, post.id, "There is a sticker inside", "@owner")
        claims.change(finder.user.id, claim.id, ClaimAction.ACCEPT)
        val operationId = UUID.randomUUID()
        val completed = posts.finish(finder.user.id, post.id, true, operationId)
        val repeated = posts.finish(finder.user.id, post.id, true, operationId)
        assertEquals(completed, repeated)
        assertEquals(1L, posts.rating(finder.user.id))
        assertEquals(0L, posts.rating(owner.user.id))
        assertEquals(ClaimStatus.COMPLETED, claims.get(owner.user.id, claim.id).status)
        val secondOperation =
            assertFailsWith<BusinessException> {
                posts.finish(finder.user.id, post.id, true, UUID.randomUUID())
            }
        assertEquals("POST_INACTIVE", secondOperation.code)
    }

    private fun race(
        first: () -> Any,
        second: () -> Any,
    ): List<Result<Any>> {
        val executor = Executors.newFixedThreadPool(2)
        val ready = CountDownLatch(2)
        val start = CountDownLatch(1)
        try {
            val futures =
                listOf(first, second).map { action ->
                    executor.submit<Result<Any>> {
                        ready.countDown()
                        check(start.await(10, TimeUnit.SECONDS))
                        runCatching(action)
                    }
                }
            check(ready.await(10, TimeUnit.SECONDS))
            start.countDown()
            return futures.map { it.get(20, TimeUnit.SECONDS) }
        } finally {
            executor.shutdownNow()
        }
    }
}
