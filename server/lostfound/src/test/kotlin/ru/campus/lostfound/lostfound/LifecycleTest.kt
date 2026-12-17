package ru.campus.lostfound.lostfound

import org.junit.jupiter.api.Test
import ru.campus.lostfound.common.*
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlin.test.*

class LifecycleTest {
    private val owner = UUID.randomUUID()
    private val applicant = UUID.randomUUID()
    private val now = Instant.parse("2026-01-10T12:00:00Z")
    private val today = LocalDate.of(2026, 1, 10)
    private val details = PostDetails(PostType.FOUND, "Наушники", "Найдены в аудитории", Category.ELECTRONICS, "A", "101", today)
    private val post = Post(UUID.randomUUID(), owner, details, PostStatus.ACTIVE, now, now)
    private val claim =
        Claim(
            UUID.randomUUID(),
            post.id,
            applicant,
            "На чехле наклейка",
            "@student",
            ClaimStatus.PENDING,
            now,
            now,
        )

    @Test fun `only author can accept and only one acceptance is allowed`() {
        assertEquals(ErrorKind.FORBIDDEN, assertFailsWith<BusinessException> { claim.accept(post, applicant, false, now) }.kind)
        assertEquals("CLAIM_ALREADY_ACCEPTED", assertFailsWith<BusinessException> { claim.accept(post, owner, true, now) }.code)
        assertEquals(ClaimStatus.ACCEPTED, claim.accept(post, owner, false, now).status)
    }

    @Test fun `rejected and withdrawn claims cannot be accepted`() {
        for (status in listOf(ClaimStatus.REJECTED, ClaimStatus.WITHDRAWN, ClaimStatus.COMPLETED, ClaimStatus.CLOSED)) {
            assertEquals(
                "INVALID_CLAIM_STATUS",
                assertFailsWith<BusinessException> {
                    claim.copy(status = status).accept(post, owner, false, now)
                }.code,
            )
        }
    }

    @Test fun `return requires an accepted claim and close does not`() {
        assertEquals("NO_ACCEPTED_CLAIM", assertFailsWith<BusinessException> { post.finish(owner, true, false, now) }.code)
        assertEquals(PostStatus.RETURNED, post.finish(owner, true, true, now).status)
        assertEquals(PostStatus.CLOSED, post.finish(owner, false, false, now).status)
    }

    @Test fun `closed post prevents changes`() {
        val closed = post.copy(status = PostStatus.CLOSED)
        assertEquals("POST_INACTIVE", assertFailsWith<BusinessException> { claim.accept(closed, owner, false, now) }.code)
        assertFailsWith<BusinessException> { closed.edit(owner, details, now, today) }
        assertFailsWith<BusinessException> { closed.finish(owner, true, true, now) }
    }

    @Test fun `applicant may withdraw pending or accepted claim but another user may not`() {
        for (status in listOf(ClaimStatus.PENDING, ClaimStatus.ACCEPTED)) {
            assertEquals(ClaimStatus.WITHDRAWN, claim.copy(status = status).withdraw(post, applicant, now).status)
            assertEquals(
                ErrorKind.FORBIDDEN,
                assertFailsWith<BusinessException> {
                    claim.copy(status = status).withdraw(post, owner, now)
                }.kind,
            )
        }
    }

    @Test fun `cancel acceptance returns claim to review`() {
        val accepted = claim.accept(post, owner, false, now)
        assertEquals(ClaimStatus.PENDING, accepted.cancelAcceptance(post, owner, now).status)
        assertFailsWith<BusinessException> { claim.cancelAcceptance(post, owner, now) }
    }

    @Test fun `only pending claims can be rejected`() {
        assertEquals(ClaimStatus.REJECTED, claim.reject(post, owner, now).status)
        assertFailsWith<BusinessException> { claim.copy(status = ClaimStatus.ACCEPTED).reject(post, owner, now) }
    }

    @Test fun `details are trimmed and dates and lengths are validated`() {
        assertEquals("Ключи", details.copy(title = "  Ключи  ").validated(today).title)
        assertFailsWith<BusinessException> { details.copy(eventDate = today.plusDays(1)).validated(today) }
        assertFailsWith<BusinessException> { details.copy(description = "  ").validated(today) }
        assertFailsWith<BusinessException> { post.edit(owner, details.copy(type = PostType.LOST), now, today) }
        assertFailsWith<BusinessException> { post.edit(applicant, details, now, today) }
    }

    @Test fun `search validates date range and pagination`() {
        assertFailsWith<BusinessException> { PostFilter(dateFrom = today, dateTo = today.minusDays(1)) }
        assertFailsWith<BusinessException> { PageRequest(limit = 101) }
        assertFailsWith<BusinessException> { PageRequest(offset = -1) }
        assertFailsWith<BusinessException> { PostFilter(dateFrom = LocalDate.MAX) }
        assertFailsWith<BusinessException> { PostFilter(query = "text\u0000text") }
    }
}
