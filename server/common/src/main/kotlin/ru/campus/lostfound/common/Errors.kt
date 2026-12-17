package ru.campus.lostfound.common

enum class ErrorKind { VALIDATION, UNAUTHENTICATED, FORBIDDEN, NOT_FOUND, CONFLICT, UNAVAILABLE, TIMEOUT, UPSTREAM }

class BusinessException(
    val kind: ErrorKind,
    val code: String,
    override val message: String,
) : RuntimeException(message)

fun invalid(message: String): Nothing = throw BusinessException(ErrorKind.VALIDATION, "VALIDATION_ERROR", message)

fun conflict(
    code: String,
    message: String,
): Nothing = throw BusinessException(ErrorKind.CONFLICT, code, message)

fun forbidden(): Nothing = throw BusinessException(ErrorKind.FORBIDDEN, "FORBIDDEN", "Недостаточно прав")

fun notFound(entity: String): Nothing = throw BusinessException(ErrorKind.NOT_FOUND, "NOT_FOUND", "$entity не найдено")

fun unauthenticated(): Nothing = throw BusinessException(ErrorKind.UNAUTHENTICATED, "UNAUTHENTICATED", "Требуется действительная авторизация")

fun checkedText(
    value: String,
    field: String,
    min: Int,
    max: Int,
): String {
    requireValidText(value, field)
    val text = value.trim()
    if (text.codePointCount(0, text.length) !in min..max) invalid("$field: длина должна быть от $min до $max символов")
    return text
}

fun requireValidText(
    value: String,
    field: String,
) {
    value.codePoints().forEach { codePoint ->
        if (codePoint == 0) invalid("$field: нулевой символ недопустим")
        if (codePoint in Char.MIN_SURROGATE.code..Char.MAX_SURROGATE.code) {
            invalid("$field: некорректная последовательность Unicode")
        }
    }
}

data class PageRequest(
    val limit: Int = 20,
    val offset: Int = 0,
) {
    init {
        if (limit !in 1..100 || offset !in 0..100_000) invalid("limit: 1–100; offset: 0–100000")
    }
}
