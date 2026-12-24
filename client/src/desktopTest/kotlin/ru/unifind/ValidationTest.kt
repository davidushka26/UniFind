package ru.unifind

import kotlin.test.*

class ValidationTest {
    @Test fun credentials() {
        assertNotNull(validate("email", "student@"))
        assertNull(validate("email", " student@uni.ru "))
        assertNotNull(validate("password", "         "))
        assertNotNull(validate("password", "123456789"))
        assertNull(validate("password", "1234567890"))
    }

    @Test fun postAndClaim() {
        assertNotNull(validate("title", "  АБ  "))
        assertNull(validate("title", "Ключ"))
        assertNotNull(validate("title", "А🎧"))
        assertNotNull(validate("description", "Синий рюкзак\u0000"))
        assertNotNull(validate("contact", " "))
        assertNotNull(validate("evidence", "Моё"))
        assertNull(validate("evidence", "В кармане три монеты"))
    }

    @Test fun campuses() {
        assertNotNull(validate("campus", ""))
        listOf("Кронва", "Ломо", "Вязьма").forEach { campus ->
            assertNull(validate("campus", campus))
            assertNull(validate("meetingCampus", campus))
        }
        assertNotNull(validate("meetingCampus", "Корпус Б"))
    }

    @Test fun eventDates() {
        assertNull(dateError(today()))
        assertNull(dateError("2024-02-29"))
        assertNotNull(dateError("2025-02-29"))
        assertNotNull(dateError("1999-12-31"))
        assertNotNull(dateError("2999-12-31"))
    }
}
