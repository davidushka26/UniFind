package ru.campus.lostfound.lostfound

import ru.campus.lostfound.common.*
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

data class PostFilter(
    val query: String? = null, val type: PostType? = null, val category: Category? = null,
    val campus: String? = null, val dateFrom: LocalDate? = null, val dateTo: LocalDate? = null,
    val status: PostStatus = PostStatus.ACTIVE, val authorId: UUID? = null,
    val page: PageRequest = PageRequest(),
) {
    init {
        query?.let { checkedText(it, "q", 1, 120) }
        campus?.let { checkedText(it, "campus", 1, 80) }
        if (listOfNotNull(dateFrom, dateTo).any { it.year !in 1..9999 }) invalid("Год в фильтре должен быть от 0001 до 9999")
        if (dateFrom != null && dateTo != null && dateFrom > dateTo) invalid("dateFrom должна быть не позже dateTo")
    }
}

interface LostFoundStore {
    /** One atomic unit of work; any exception rolls back all writes. */
    fun <T> transaction(block: LostFoundRepository.() -> T): T
}

interface LostFoundRepository {
    fun findPost(id: UUID): Post?
    /** Serializes all changes to the post and its claims until transaction end. */
    fun lockPost(id: UUID): Post?
    fun insert(post: Post)
    fun update(post: Post)
    fun search(filter: PostFilter): List<Post>
    fun findClaim(id: UUID): Claim?
    fun insert(claim: Claim)
    fun update(claim: Claim)
    fun acceptedClaim(postId: UUID): Claim?
    fun hasOpenClaim(postId: UUID, applicantId: UUID): Boolean
    fun claimsForPost(postId: UUID, page: PageRequest): List<Claim>
    fun claimsForApplicant(applicantId: UUID, page: PageRequest): List<Claim>
    /** Completes the accepted claim on return; closes all remaining open claims. */
    fun finishClaims(postId: UUID, returned: Boolean, now: Instant)
}
