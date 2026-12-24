package ru.campus.lostfound.storage

import ru.campus.lostfound.common.conflict
import ru.campus.lostfound.identity.*
import java.sql.Connection
import java.sql.ResultSet
import java.sql.SQLException
import java.util.UUID
import javax.sql.DataSource

class JdbcIdentityStore(
    private val dataSource: DataSource,
) : IdentityStore {
    override fun <T> transaction(block: IdentityRepository.() -> T): T = dataSource.inTransaction { JdbcIdentityRepository(it).block() }
}

private class JdbcIdentityRepository(
    private val db: Connection,
) : IdentityRepository {
    override fun findByEmail(email: String): User? = db.query("SELECT * FROM identity.users WHERE email = ?", listOf(email), ::user).singleOrNull()

    override fun findById(id: UUID): User? = db.query("SELECT * FROM identity.users WHERE id = ?", listOf(id), ::user).singleOrNull()

    override fun displayNames(ids: Set<UUID>): Map<UUID, String> {
        val params = ids.joinToString { "?" }
        return db
            .query("SELECT id, name FROM identity.users WHERE id IN ($params)", ids.toList()) {
                it.getObject("id", UUID::class.java) to it.getString("name")
            }.toMap()
    }

    override fun insert(user: User) {
        try {
            db.execute(
                "INSERT INTO identity.users(id, name, email, password_hash, created_at) VALUES (?, ?, ?, ?, ?)",
                user.id,
                user.name,
                user.email,
                user.passwordHash,
                user.createdAt,
            )
        } catch (error: SQLException) {
            if (error.sqlState == "23505") conflict("EMAIL_EXISTS", "Email уже зарегистрирован")
            throw error
        }
    }

    override fun insert(session: Session) {
        db.execute(
            "INSERT INTO identity.sessions(token_hash, user_id, expires_at) VALUES (?, ?, ?)",
            session.tokenHash,
            session.userId,
            session.expiresAt,
        )
    }

    override fun findSession(tokenHash: String): Session? =
        db
            .query("SELECT * FROM identity.sessions WHERE token_hash = ?", listOf(tokenHash)) {
                Session(it.getString("token_hash"), it.getObject("user_id", UUID::class.java), it.getTimestamp("expires_at").toInstant())
            }.singleOrNull()

    override fun deleteSession(tokenHash: String) {
        db.execute("DELETE FROM identity.sessions WHERE token_hash = ?", tokenHash)
    }

    private fun user(row: ResultSet) =
        User(
            row.getObject("id", UUID::class.java),
            row.getString("name"),
            row.getString("email"),
            row.getString("password_hash"),
            row.getTimestamp("created_at").toInstant(),
        )
}
