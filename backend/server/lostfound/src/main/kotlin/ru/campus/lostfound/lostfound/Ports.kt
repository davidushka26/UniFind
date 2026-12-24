package ru.campus.lostfound.lostfound

import ru.campus.lostfound.common.*
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

data class PostFilter(
    val query: String? = null,
    val type: PostType? = null,
    val category: Category? = null,
    val campus: String? = null,
    val dateFrom: LocalDate? = null,
    val dateTo: LocalDate? = null,
    val status: PostStatus = PostStatus.ACTIVE,
    val authorId: UUID? = null,
    val page: PageRequest = PageRequest(),
) {
    init {
        query?.let { checkedText(it, "q", 1, 120) }
        campus?.let { checkedText(it, "campus", 1, 80) }
        if (listOfNotNull(dateFrom, dateTo).any { it.year !in 1..9999 }) invalid("Год в фильтре должен быть от 0001 до 9999")
        if (dateFrom != null && dateTo != null && dateFrom > dateTo) invalid("dateFrom должна быть не позже dateTo")
    }
}

data class ConfirmedReturn(
    val post: Post,
    val partnerId: UUID,
    val partnerRating: Long,
)

interface LostFoundStore {
    fun <T> transaction(block: LostFoundRepository.() -> T): T
}

interface LostFoundRepository {
    fun findPost(id: UUID): Post?

    fun lockPost(id: UUID): Post?

    fun insert(post: Post)

    fun update(post: Post)

    fun search(filter: PostFilter): List<Post>

    fun rating(userId: UUID): Long

    fun returnsFor(
        actor: UUID,
        postId: UUID?,
        page: PageRequest,
    ): List<ConfirmedReturn>

    fun findClaim(id: UUID): Claim?

    fun insert(claim: Claim)

    fun update(claim: Claim)

    fun acceptedClaim(postId: UUID): Claim?

    fun hasOpenClaim(
        postId: UUID,
        applicantId: UUID,
    ): Boolean

    fun claimsForPost(
        postId: UUID,
        page: PageRequest,
    ): List<Claim>

    fun claimsForApplicant(
        applicantId: UUID,
        page: PageRequest,
    ): List<Claim>

    fun finishClaims(
        postId: UUID,
        returned: Boolean,
        now: Instant,
    )
}
