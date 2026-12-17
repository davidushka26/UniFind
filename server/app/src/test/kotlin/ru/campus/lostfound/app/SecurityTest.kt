package ru.campus.lostfound.app

import org.junit.jupiter.api.Test
import ru.campus.lostfound.identity.runtime.Pbkdf2Passwords
import ru.campus.lostfound.identity.runtime.SecureSessionTokens
import kotlin.test.*

class SecurityTest {
    @Test fun `passwords are salted and verified`() {
        val passwords = Pbkdf2Passwords()
        val first = passwords.hash("some long password")
        val second = passwords.hash("some long password")
        assertNotEquals(first, second)
        assertTrue(passwords.verify("some long password", first))
        assertFalse(passwords.verify("wrong password", first))
        assertFalse(passwords.verify("anything", "invalid"))
        assertFalse(first.contains("some long password"))
    }

    @Test fun `session tokens are random and only their digest is stored`() {
        val tokens = SecureSessionTokens()
        val token = tokens.generate()
        assertEquals(43, token.length)
        assertNotEquals(token, tokens.generate())
        assertEquals(64, tokens.digest(token).length)
        assertNotEquals(token, tokens.digest(token))
        assertEquals(tokens.digest(token), tokens.digest(token))
    }

    @Test fun `configuration fails early without secrets or with invalid numbers`() {
        assertFailsWith<IllegalStateException> { AppConfig.fromEnvironment(emptyMap()) }
        assertFailsWith<IllegalArgumentException> {
            AppConfig.fromEnvironment(
                mapOf(
                    "DB_URL" to "jdbc:postgresql://localhost/campus",
                    "DB_USER" to "campus",
                    "DB_PASSWORD" to "test-only",
                    "PORT" to "0",
                ),
            )
        }
    }
}
