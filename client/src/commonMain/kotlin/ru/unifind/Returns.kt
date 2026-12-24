@file:OptIn(kotlin.time.ExperimentalTime::class)

package ru.unifind

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

internal enum class ReturnDirection {
    Received,
    Given,
}

internal fun Post.direction(isAuthor: Boolean): ReturnDirection =
    when (type) {
        "LOST" -> if (isAuthor) ReturnDirection.Received else ReturnDirection.Given
        "FOUND" -> if (isAuthor) ReturnDirection.Given else ReturnDirection.Received
        else -> error("Unknown post type: $type")
    }

internal fun Post.returnDate(): String =
    Instant
        .parse(updatedAt)
        .toLocalDateTime(TimeZone.currentSystemDefault())
        .date
        .toString()

internal suspend fun relatedPosts(
    claims: List<Claim>,
    loadReturns: suspend () -> List<Post>,
    load: suspend (String) -> Post,
): Map<String, Post> {
    val completed = claims.filter { it.status == "COMPLETED" }.map { it.postId }.toSet()
    val returns = if (completed.isEmpty()) emptyMap() else loadReturns().filter { it.id in completed }.associateBy { it.id }
    val remaining = claims.map { it.postId }.distinct().filterNot { it in returns }
    val posts =
        remaining.chunked(5).flatMap { batch ->
            coroutineScope { batch.map { id -> async { load(id) } }.awaitAll() }
        }
    return returns + posts.associateBy { it.id }
}
