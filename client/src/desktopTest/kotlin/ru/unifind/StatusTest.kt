package ru.unifind

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StatusTest {
    private val request = Claim("id", "post", "evidence", "contact", "PENDING", "t1", "t1")

    @Test
    fun onlyFinishedPostsHaveAnOutcome() {
        assertNull(postStatus("ACTIVE", true))
        assertEquals("Вы закрыли объявление", postStatus("CLOSED", true)?.title)
        assertEquals("Автор закрыл объявление", postStatus("CLOSED", false)?.title)
        assertEquals("Вы подтвердили возврат", postStatus("RETURNED", true)?.title)
    }

    @Test
    fun claimsNameTheActorForBothReaders() {
        fun check(
            status: String,
            owner: String,
            sender: String,
        ) {
            val claim = request.copy(status = status)
            assertEquals(owner, claimStatus(claim, true, "ACTIVE").title)
            assertEquals(sender, claimStatus(claim, false, "ACTIVE").title)
        }
        check("PENDING", "Ждёт вашего решения", "На рассмотрении у автора")
        check("WITHDRAWN", "Отправитель отозвал заявку", "Вы отозвали заявку")
        check("REJECTED", "Вы отклонили заявку", "Автор отклонил вашу заявку")
        check("ACCEPTED", "Вы приняли заявку", "Автор принял вашу заявку")
        check("COMPLETED", "Вы подтвердили возврат", "Автор подтвердил возврат")
    }

    @Test
    fun cancellationIsDistinctFromNewRequest() {
        val reopened = request.copy(updatedAt = "t2")
        assertEquals("Вы отменили принятие", claimStatus(reopened, true, "ACTIVE").title)
        assertEquals("Автор отменил принятие", claimStatus(reopened, false, "ACTIVE").title)
    }

    @Test
    fun automaticClosureExplainsTheReason() {
        val closed = request.copy(status = "CLOSED")
        assertEquals("Автор закрыл объявление без возврата.", claimStatus(closed, false, "CLOSED").explanation)
        assertEquals("Вы закрыли объявление без возврата.", claimStatus(closed, true, "CLOSED").explanation)
        assertEquals("Вещь вернули по другой заявке.", claimStatus(closed, false, "RETURNED").explanation)
        assertEquals("", claimStatus(closed, false, null).explanation)
    }
}
