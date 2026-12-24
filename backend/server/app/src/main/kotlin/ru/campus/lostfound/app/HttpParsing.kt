package ru.campus.lostfound.app

import io.ktor.server.application.*
import io.ktor.server.auth.*
import ru.campus.lostfound.common.*
import ru.campus.lostfound.lostfound.*
import java.time.LocalDate
import java.util.UUID

fun uuidValue(
    value: String?,
    field: String,
): UUID {
    if (value == null || !value.matches(Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}"))) invalid("$field: некорректный UUID")
    return UUID.fromString(value)
}

fun dateValue(
    value: String,
    field: String,
): LocalDate {
    if (!value.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}"))) invalid("$field: ожидается дата YYYY-MM-DD")
    val date = runCatching { LocalDate.parse(value) }.getOrElse { invalid("$field: некорректная дата") }
    if (date.year !in 1..9999) invalid("$field: год должен быть от 0001 до 9999")
    return date
}

inline fun <reified T : Enum<T>> enumValue(
    value: String,
    field: String,
): T = enumValues<T>().firstOrNull { it.name == value } ?: invalid("$field: неизвестное значение")

fun ApplicationCall.actor(): UUID = UUID.fromString(principal<UserResponse>()?.id ?: unauthenticated())

fun ApplicationCall.id(name: String): UUID = uuidValue(parameters[name], name)

fun ApplicationCall.page(): PageRequest {
    fun number(
        key: String,
        default: Int,
    ): Int =
        request.queryParameters[key]?.let {
            it.toIntOrNull() ?: invalid("$key: ожидается целое число")
        } ?: default
    return PageRequest(number("limit", 20), number("offset", 0))
}

fun ApplicationCall.filter(authorId: UUID? = null): PostFilter {
    val q = request.queryParameters
    return PostFilter(
        query = q["q"]?.trim(),
        type = q["type"]?.let { enumValue<PostType>(it, "type") },
        category = q["category"]?.let { enumValue<Category>(it, "category") },
        campus = q["campus"]?.trim(),
        dateFrom = q["dateFrom"]?.let { dateValue(it, "dateFrom") },
        dateTo = q["dateTo"]?.let { dateValue(it, "dateTo") },
        status = q["status"]?.let { enumValue<PostStatus>(it, "status") } ?: PostStatus.ACTIVE,
        authorId = authorId,
        page = page(),
    )
}
