package ru.campus.lostfound.identity

import ru.campus.lostfound.common.*
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Locale
import java.util.UUID

data class User(
    val id: UUID,
    val name: String,
    val email: String,
    val passwordHash: String,
    val createdAt: Instant,
)

data class Session(
    val tokenHash: String,
    val userId: UUID,
    val expiresAt: Instant,
)

data class LoginResult(
    val user: User,
    val token: String,
    val expiresAt: Instant,
)

interface IdentityStore {
    fun <T> transaction(block: IdentityRepository.() -> T): T
}

interface IdentityRepository {
    fun findByEmail(email: String): User?

    fun findById(id: UUID): User?

    fun displayNames(ids: Set<UUID>): Map<UUID, String>

    fun insert(user: User)

    fun insert(session: Session)

    fun findSession(tokenHash: String): Session?

    fun deleteSession(tokenHash: String)
}

interface PasswordHasher {
    fun hash(password: String): String

    fun verify(
        password: String,
        encoded: String,
    ): Boolean
}

interface SessionTokens {
    fun generate(): String

    fun digest(token: String): String
}

class IdentityService(
    private val store: IdentityStore,
    private val passwords: PasswordHasher,
    private val tokens: SessionTokens,
    private val clock: Clock,
    private val sessionLifetime: Duration,
) {
    init {
        require(!sessionLifetime.isNegative && !sessionLifetime.isZero)
    }

    private val dummyHash = passwords.hash(UUID.randomUUID().toString())

    fun register(
        name: String,
        email: String,
        password: String,
    ): LoginResult {
        val cleanName = checkedText(name, "name", 2, 80)
        val cleanEmail = normalizedEmail(email)
        validatePassword(password)
        val user = User(UUID.randomUUID(), cleanName, cleanEmail, passwords.hash(password), clock.instant())
        return store.transaction {
            if (findByEmail(cleanEmail) != null) conflict("EMAIL_EXISTS", "Email уже зарегистрирован")
            insert(user)
            issueSession(user)
        }
    }

    fun login(
        email: String,
        password: String,
    ): LoginResult {
        val cleanEmail = normalizedEmail(email)
        validatePassword(password)
        val user = store.transaction { findByEmail(cleanEmail) }
        val matches = passwords.verify(password, user?.passwordHash ?: dummyHash)
        if (user == null || !matches) unauthenticated()
        return store.transaction { issueSession(user) }
    }

    fun authenticate(token: String): User? {
        if (!token.matches(Regex("[A-Za-z0-9_-]{43}"))) return null
        return store.transaction {
            val session = findSession(tokens.digest(token)) ?: return@transaction null
            if (!session.expiresAt.isAfter(clock.instant())) return@transaction null
            findById(session.userId)
        }
    }

    fun displayNames(ids: Set<UUID>): Map<UUID, String> {
        if (ids.size > 100) invalid("Слишком много пользователей")
        if (ids.isEmpty()) return emptyMap()
        return store.transaction { displayNames(ids) }
    }

    fun logout(token: String) = store.transaction { deleteSession(tokens.digest(token)) }

    private fun IdentityRepository.issueSession(user: User): LoginResult {
        val token = tokens.generate()
        val expiresAt = clock.instant().plus(sessionLifetime)
        insert(Session(tokens.digest(token), user.id, expiresAt))
        return LoginResult(user, token, expiresAt)
    }
}

fun normalizedEmail(value: String): String {
    val email = checkedText(checkedText(value, "email", 3, 254).lowercase(Locale.ROOT), "email", 3, 254)
    if (!email.matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))) invalid("Некорректный email")
    return email
}

fun validatePassword(password: String) {
    requireValidText(password, "password")
    if (password.codePointCount(0, password.length) !in 10..128 || password.isBlank()) invalid("password: от 10 до 128 символов")
}
