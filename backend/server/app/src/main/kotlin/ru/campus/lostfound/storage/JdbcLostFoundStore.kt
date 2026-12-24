package ru.campus.lostfound.storage

import ru.campus.lostfound.common.PageRequest
import ru.campus.lostfound.lostfound.*
import java.sql.Connection
import java.sql.ResultSet
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import javax.sql.DataSource

class JdbcLostFoundStore(
    private val dataSource: DataSource,
) : LostFoundStore {
    override fun <T> transaction(block: LostFoundRepository.() -> T): T = dataSource.inTransaction { JdbcLostFoundRepository(it).block() }
}

private class JdbcLostFoundRepository(
    private val db: Connection,
) : LostFoundRepository {
    override fun findPost(id: UUID): Post? = db.query("SELECT * FROM lost_found.posts WHERE id = ?", listOf(id), ::post).singleOrNull()

    override fun lockPost(id: UUID): Post? = db.query("SELECT * FROM lost_found.posts WHERE id = ? FOR UPDATE", listOf(id), ::post).singleOrNull()

    override fun insert(post: Post) {
        val d = post.details
        db.execute(
            """INSERT INTO lost_found.posts
            (id, author_id, type, title, description, category, campus, location, event_date, status, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            post.id,
            post.authorId,
            d.type,
            d.title,
            d.description,
            d.category,
            d.campus,
            d.location,
            d.eventDate,
            post.status,
            post.createdAt,
            post.updatedAt,
        )
    }

    override fun update(post: Post) {
        val d = post.details
        db.execute(
            """UPDATE lost_found.posts SET title = ?, description = ?, category = ?, campus = ?,
            location = ?, event_date = ?, status = ?, updated_at = ?, return_operation_id = ? WHERE id = ?""",
            d.title,
            d.description,
            d.category,
            d.campus,
            d.location,
            d.eventDate,
            post.status,
            post.updatedAt,
            post.returnOperationId,
            post.id,
        )
    }

    override fun search(filter: PostFilter): List<Post> {
        val where = mutableListOf("status = ?")
        val args = mutableListOf<Any?>(filter.status)

        fun condition(
            sql: String,
            value: Any?,
        ) {
            if (value != null) {
                where += sql
                args += value
            }
        }
        condition("type = ?", filter.type)
        condition("category = ?", filter.category)
        if (filter.campus?.let(::campusLabel) == "Ломо") {
            where += "lower(campus COLLATE pg_catalog.pg_unicode_fast) IN ('ломо', 'ломоносова')"
        } else {
            condition("lower(campus COLLATE pg_catalog.pg_unicode_fast) = lower(? COLLATE pg_catalog.pg_unicode_fast)", filter.campus)
        }
        condition("event_date >= ?", filter.dateFrom)
        condition("event_date <= ?", filter.dateTo)
        condition("author_id = ?", filter.authorId)
        condition("strpos(lower((title || ' ' || description) COLLATE pg_catalog.pg_unicode_fast), lower(? COLLATE pg_catalog.pg_unicode_fast)) > 0", filter.query)
        args += filter.page.limit
        args += filter.page.offset
        return db.query("SELECT * FROM lost_found.posts WHERE ${where.joinToString(" AND ")} ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?", args, ::post)
    }

    override fun rating(userId: UUID): Long = db.query("SELECT points FROM lost_found.ratings WHERE user_id = ?", listOf(userId)) { it.getLong(1) }.singleOrNull() ?: 0L

    override fun returnsFor(
        actor: UUID,
        postId: UUID?,
        page: PageRequest,
    ): List<ConfirmedReturn> {
        val args = mutableListOf<Any?>(actor, actor, actor)
        val filter = if (postId == null) "" else "AND post_id = ?"
        if (postId != null) args += postId
        args += page.limit
        args += page.offset
        return db.query(
            """SELECT p.*, mine.partner_id, COALESCE(r.points, 0) AS partner_rating
            FROM (
                SELECT post_id, CASE WHEN giver_id = ? THEN receiver_id ELSE giver_id END AS partner_id
                FROM lost_found.confirmed_returns
                WHERE (giver_id = ? OR receiver_id = ?) $filter
            ) mine
            JOIN lost_found.posts p ON p.id = mine.post_id
            LEFT JOIN lost_found.ratings r ON r.user_id = mine.partner_id
            ORDER BY p.updated_at DESC, p.id DESC LIMIT ? OFFSET ?""",
            args,
        ) { row ->
            ConfirmedReturn(post(row), row.getObject("partner_id", UUID::class.java), row.getLong("partner_rating"))
        }
    }

    override fun findClaim(id: UUID): Claim? = db.query("SELECT * FROM lost_found.claims WHERE id = ?", listOf(id), ::claim).singleOrNull()

    override fun insert(claim: Claim) {
        db.execute(
            """INSERT INTO lost_found.claims
            (id, post_id, applicant_id, evidence, contact, status, created_at, updated_at, meeting_campus) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            claim.id,
            claim.postId,
            claim.applicantId,
            claim.evidence,
            claim.contact,
            claim.status,
            claim.createdAt,
            claim.updatedAt,
            claim.meetingCampus,
        )
    }

    override fun update(claim: Claim) {
        db.execute("UPDATE lost_found.claims SET status = ?, updated_at = ? WHERE id = ?", claim.status, claim.updatedAt, claim.id)
    }

    override fun acceptedClaim(postId: UUID): Claim? = db.query("SELECT * FROM lost_found.claims WHERE post_id = ? AND status = 'ACCEPTED'", listOf(postId), ::claim).singleOrNull()

    override fun hasOpenClaim(
        postId: UUID,
        applicantId: UUID,
    ): Boolean =
        db
            .query(
                """SELECT EXISTS(SELECT 1 FROM lost_found.claims
            WHERE post_id = ? AND applicant_id = ? AND status IN ('PENDING', 'ACCEPTED'))""",
                listOf(postId, applicantId),
            ) { it.getBoolean(1) }
            .single()

    override fun claimsForPost(
        postId: UUID,
        page: PageRequest,
    ): List<Claim> =
        db.query(
            "SELECT * FROM lost_found.claims WHERE post_id = ? ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?",
            listOf(postId, page.limit, page.offset),
            ::claim,
        )

    override fun claimsForApplicant(
        applicantId: UUID,
        page: PageRequest,
    ): List<Claim> =
        db.query(
            "SELECT * FROM lost_found.claims WHERE applicant_id = ? ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?",
            listOf(applicantId, page.limit, page.offset),
            ::claim,
        )

    override fun finishClaims(
        postId: UUID,
        returned: Boolean,
        now: Instant,
    ) {
        db.execute(
            """UPDATE lost_found.claims
            SET status = CASE WHEN status = 'ACCEPTED' AND ? THEN 'COMPLETED' ELSE 'CLOSED' END, updated_at = ?
            WHERE post_id = ? AND status IN ('PENDING', 'ACCEPTED')""",
            returned,
            now,
            postId,
        )
    }

    private fun post(row: ResultSet) =
        Post(
            row.getObject("id", UUID::class.java),
            row.getObject("author_id", UUID::class.java),
            PostDetails(
                PostType.valueOf(row.getString("type")),
                row.getString("title"),
                row.getString("description"),
                Category.valueOf(row.getString("category")),
                row.getString("campus"),
                row.getString("location"),
                row.getObject("event_date", LocalDate::class.java),
            ),
            PostStatus.valueOf(row.getString("status")),
            row.getTimestamp("created_at").toInstant(),
            row.getTimestamp("updated_at").toInstant(),
            row.getObject("return_operation_id", UUID::class.java),
        )

    private fun claim(row: ResultSet) =
        Claim(
            row.getObject("id", UUID::class.java),
            row.getObject("post_id", UUID::class.java),
            row.getObject("applicant_id", UUID::class.java),
            row.getString("evidence"),
            row.getString("contact"),
            ClaimStatus.valueOf(row.getString("status")),
            row.getTimestamp("created_at").toInstant(),
            row.getTimestamp("updated_at").toInstant(),
            row.getString("meeting_campus"),
        )
}
