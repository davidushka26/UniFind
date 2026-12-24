package ru.campus.lostfound.lostfound

import ru.campus.lostfound.common.*
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

val campuses = listOf("Кронва", "Ломо", "Вязьма")

fun campusLabel(value: String): String = if (value.equals("Ломоносова", ignoreCase = true)) "Ломо" else campuses.firstOrNull { it.equals(value, ignoreCase = true) } ?: value

enum class PostType { LOST, FOUND }

enum class Category { ELECTRONICS, DOCUMENTS, KEYS, CLOTHING, BAGS, OTHER }

enum class PostStatus { ACTIVE, RETURNED, CLOSED }

enum class ClaimStatus { PENDING, ACCEPTED, REJECTED, WITHDRAWN, COMPLETED, CLOSED }

data class PostDetails(
    val type: PostType,
    val title: String,
    val description: String,
    val category: Category,
    val campus: String,
    val location: String,
    val eventDate: LocalDate,
) {
    fun validated(today: LocalDate): PostDetails {
        if (eventDate.isAfter(today)) invalid("eventDate не может быть в будущем")
        if (eventDate.isBefore(LocalDate.of(2000, 1, 1))) invalid("eventDate должна быть не раньше 2000-01-01")
        return copy(
            title = checkedText(title, "title", 3, 120),
            description = checkedText(description, "description", 10, 3000),
            campus = checkedText(campus, "campus", 1, 80),
            location = checkedText(location, "location", 1, 160),
        )
    }
}

data class Post(
    val id: UUID,
    val authorId: UUID,
    val details: PostDetails,
    val status: PostStatus,
    val createdAt: Instant,
    val updatedAt: Instant,
    val returnOperationId: UUID? = null,
) {
    fun requireAuthor(actor: UUID) {
        if (actor != authorId) forbidden()
    }

    fun requireActive() {
        if (status != PostStatus.ACTIVE) conflict("POST_INACTIVE", "Объявление уже завершено")
    }

    fun edit(
        actor: UUID,
        replacement: PostDetails,
        now: Instant,
        today: LocalDate,
    ): Post {
        requireAuthor(actor)
        requireActive()
        if (replacement.type != details.type) invalid("Тип опубликованного объявления менять нельзя")
        return copy(details = replacement.validated(today), updatedAt = now)
    }

    fun finish(
        actor: UUID,
        returned: Boolean,
        hasAcceptedClaim: Boolean,
        now: Instant,
    ): Post {
        requireAuthor(actor)
        requireActive()
        if (returned && !hasAcceptedClaim) conflict("NO_ACCEPTED_CLAIM", "Для возврата нужна принятая заявка")
        return copy(status = if (returned) PostStatus.RETURNED else PostStatus.CLOSED, updatedAt = now)
    }
}

data class Claim(
    val id: UUID,
    val postId: UUID,
    val applicantId: UUID,
    val evidence: String,
    val contact: String,
    val status: ClaimStatus,
    val createdAt: Instant,
    val updatedAt: Instant,
    val meetingCampus: String? = null,
) {
    fun accept(
        post: Post,
        actor: UUID,
        anotherAccepted: Boolean,
        now: Instant,
    ): Claim {
        post.requireAuthor(actor)
        post.requireActive()
        requireStatus(ClaimStatus.PENDING)
        if (anotherAccepted) conflict("CLAIM_ALREADY_ACCEPTED", "По объявлению уже принята другая заявка")
        return copy(status = ClaimStatus.ACCEPTED, updatedAt = now)
    }

    fun reject(
        post: Post,
        actor: UUID,
        now: Instant,
    ): Claim {
        post.requireAuthor(actor)
        post.requireActive()
        requireStatus(ClaimStatus.PENDING)
        return copy(status = ClaimStatus.REJECTED, updatedAt = now)
    }

    fun cancelAcceptance(
        post: Post,
        actor: UUID,
        now: Instant,
    ): Claim {
        post.requireAuthor(actor)
        post.requireActive()
        requireStatus(ClaimStatus.ACCEPTED)
        return copy(status = ClaimStatus.PENDING, updatedAt = now)
    }

    fun withdraw(
        post: Post,
        actor: UUID,
        now: Instant,
    ): Claim {
        if (actor != applicantId) forbidden()
        post.requireActive()
        if (status !in setOf(ClaimStatus.PENDING, ClaimStatus.ACCEPTED)) invalidTransition()
        return copy(status = ClaimStatus.WITHDRAWN, updatedAt = now)
    }

    private fun requireStatus(expected: ClaimStatus) {
        if (status != expected) invalidTransition()
    }

    private fun invalidTransition(): Nothing = conflict("INVALID_CLAIM_STATUS", "Действие недоступно для текущего статуса заявки")
}
