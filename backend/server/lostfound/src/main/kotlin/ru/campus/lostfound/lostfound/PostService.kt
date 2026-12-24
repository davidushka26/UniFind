package ru.campus.lostfound.lostfound

import ru.campus.lostfound.common.*
import java.time.Clock
import java.time.LocalDate
import java.util.UUID

class PostService(
    private val store: LostFoundStore,
    private val clock: Clock,
) {
    fun create(
        actor: UUID,
        details: PostDetails,
    ): Post {
        val validated = details.validated(LocalDate.now(clock))
        val now = clock.instant()
        return Post(UUID.randomUUID(), actor, validated, PostStatus.ACTIVE, now, now).also { post ->
            store.transaction { insert(post) }
        }
    }

    fun get(id: UUID): Post = store.transaction { findPost(id) ?: notFound("Объявление") }

    fun search(filter: PostFilter): List<Post> = store.transaction { search(filter) }

    fun rating(actor: UUID): Long = store.transaction { rating(actor) }

    fun returnsFor(
        actor: UUID,
        postId: UUID?,
        page: PageRequest,
    ): List<ConfirmedReturn> = store.transaction { returnsFor(actor, postId, page) }

    fun edit(
        actor: UUID,
        id: UUID,
        details: PostDetails,
    ): Post =
        store.transaction {
            val current = lockPost(id) ?: notFound("Объявление")
            val changed = current.edit(actor, details, clock.instant(), LocalDate.now(clock))
            update(changed)
            changed
        }

    fun finish(
        actor: UUID,
        id: UUID,
        returned: Boolean,
        operationId: UUID? = null,
    ): Post =
        store.transaction {
            require(returned || operationId == null)
            val current = lockPost(id) ?: notFound("Объявление")
            current.requireAuthor(actor)
            // The workflow may repeat the activity after PostgreSQL committed but the worker lost the reply.
            if (operationId != null && current.returnOperationId == operationId && current.status == PostStatus.RETURNED) {
                return@transaction current
            }
            val now = clock.instant()
            val changed = current.finish(actor, returned, acceptedClaim(id) != null, now).copy(returnOperationId = operationId)
            update(changed)
            finishClaims(id, returned, now)
            changed
        }
}
