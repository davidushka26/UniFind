package ru.campus.lostfound.identity

import org.junit.jupiter.api.Test
import ru.campus.lostfound.common.BusinessException
import kotlin.test.*

class IdentityValidationTest {
    @Test fun `normalization cannot expand email past the database limit`() {
        assertFailsWith<BusinessException> { normalizedEmail("İ".repeat(125) + "@a.io") }
    }

    @Test fun `credentials reject null and broken Unicode`() {
        assertFailsWith<BusinessException> { normalizedEmail("a\u0000b@example.org") }
        assertFailsWith<BusinessException> { normalizedEmail("a\ud800b@example.org") }
        assertFailsWith<BusinessException> { validatePassword("password\ud800123") }
        assertFailsWith<BusinessException> { validatePassword("🔑".repeat(5)) }
        validatePassword("🔑".repeat(10))
    }

    @Test fun `email normalization makes identity case insensitive`() {
        assertEquals("student@example.org", normalizedEmail("  Student@Example.ORG "))
    }

    @Test fun `invalid email and weak password are rejected`() {
        for (email in listOf("", "student", "a b@uni.ru", "a@")) {
            assertFailsWith<BusinessException> { normalizedEmail(email) }
        }
        for (password in listOf("short", " ".repeat(12), "x".repeat(129))) {
            assertFailsWith<BusinessException> { validatePassword(password) }
        }
        validatePassword("long password 42")
    }
}
