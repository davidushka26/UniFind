package ru.campus.lostfound.lostfound

import ru.campus.lostfound.common.*
import java.time.Clock
import java.util.UUID

enum class ClaimAction { ACCEPT, REJECT, CANCEL_ACCEPTANCE, WITHDRAW }

class ClaimService(
    private val store: LostFoundStore,
    private val clock: Clock,
) {
    fun submit(
        actor: UUID,
        postId: UUID,
        evidence: String,
        contact: String,
        meetingCampus: String? = null,
    ): Claim {
        val cleanEvidence = checkedText(evidence, "evidence", 10, 2000)
        val cleanContact = checkedText(contact, "contact", 3, 200)
        val campus = meetingCampus?.trim()
        if (campus != null && campus !in campuses) invalid("Выберите корпус из списка")
        return store.transaction {
            val post = lockPost(postId) ?: notFound("Объявление")
            post.requireActive()
            if (post.authorId == actor) conflict("OWN_POST", "Нельзя подать заявку на своё объявление")
            if (hasOpenClaim(postId, actor)) conflict("DUPLICATE_CLAIM", "У вас уже есть открытая заявка")
            val now = clock.instant()
            Claim(UUID.randomUUID(), postId, actor, cleanEvidence, cleanContact, ClaimStatus.PENDING, now, now, campus)
                .also { insert(it) }
        }
    }

    fun forPost(
        actor: UUID,
        postId: UUID,
        page: PageRequest,
    ): List<Claim> =
        store.transaction {
            val post = findPost(postId) ?: notFound("Объявление")
            post.requireAuthor(actor)
            claimsForPost(postId, page)
        }

    fun mine(
        actor: UUID,
        page: PageRequest,
    ): List<Claim> = store.transaction { claimsForApplicant(actor, page) }

    fun get(
        actor: UUID,
        id: UUID,
    ): Claim =
        store.transaction {
            val claim = findClaim(id) ?: notFound("Заявка")
            val post = findPost(claim.postId) ?: notFound("Объявление")
            if (actor != claim.applicantId && actor != post.authorId) forbidden()
            claim
        }

    fun change(
        actor: UUID,
        id: UUID,
        action: ClaimAction,
    ): Claim =
        store.transaction {
            val initial = findClaim(id) ?: notFound("Заявка")
            val post = lockPost(initial.postId) ?: notFound("Объявление")
            val claim = findClaim(id) ?: notFound("Заявка")
            val now = clock.instant()
            val changed =
                when (action) {
                    ClaimAction.ACCEPT -> claim.accept(post, actor, acceptedClaim(post.id) != null, now)
                    ClaimAction.REJECT -> claim.reject(post, actor, now)
                    ClaimAction.CANCEL_ACCEPTANCE -> claim.cancelAcceptance(post, actor, now)
                    ClaimAction.WITHDRAW -> claim.withdraw(post, actor, now)
                }
            update(changed)
            changed
        }
}
