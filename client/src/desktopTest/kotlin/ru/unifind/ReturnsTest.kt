package ru.unifind

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReturnsTest {
    private val found = Post("A", "author", "FOUND", "KEYS", "Ключи", "Связка ключей", "А", "Вход", "2026-01-01", "RETURNED", "2026-01-02T10:00:00Z")
    private val lost = found.copy(id = "B", type = "LOST")
    private val claim = Claim("1", "B", "evidence", "contact", "COMPLETED", "t1", "t2")

    @Test
    fun pointsUseRussianPluralForms() {
        assertEquals("0 баллов", points(0))
        assertEquals("1 балл", points(1))
        assertEquals("2 балла", points(2))
        assertEquals("11 баллов", points(11))
        assertEquals("21 балл", points(21))
        assertEquals("114 баллов", points(114))
    }

    @Test
    fun bothRolesAreReversedForLostAndFound() {
        assertEquals(ReturnDirection.Received, lost.direction(isAuthor = true))
        assertEquals(ReturnDirection.Given, lost.direction(isAuthor = false))
        assertEquals(ReturnDirection.Given, found.direction(isAuthor = true))
        assertEquals(ReturnDirection.Received, found.direction(isAuthor = false))
        assertEquals("Вам вернули вещь", found.returnStatus(false).title)
        assertEquals("Вы вернули вещь владельцу", found.returnStatus(true).title)
    }

    @Test
    fun completedClaimIncludesPartnerWithoutDuplicateLookups() =
        runBlocking {
            val returned = lost.copy(partner = ReturnPartner("Маша", 5))
            val result =
                relatedPosts(
                    listOf(claim, claim.copy(id = "2", status = "WITHDRAWN")),
                    { listOf(returned, found) },
                    { error("Не нужен повторный запрос") },
                )
            assertEquals(mapOf("B" to returned), result)
            assertEquals(5L, result.getValue("B").partner?.rating)
        }

    @Test
    fun anotherApplicantsReturnDoesNotRequestAPartner() =
        runBlocking {
            val ignored = listOf("ACCEPTED", "PENDING", "WITHDRAWN", "CLOSED", "REJECTED")
            val result =
                relatedPosts(
                    ignored.map { claim.copy(status = it) },
                    { error("Нет завершённой заявки") },
                    { lost },
                )
            assertTrue(result.getValue("B").partner == null)
        }
}
