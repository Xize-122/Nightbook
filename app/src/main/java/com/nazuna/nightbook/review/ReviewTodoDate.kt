package com.nazuna.nightbook.review

import java.time.LocalDate
import java.time.format.DateTimeParseException

internal fun resolveReviewTodoDate(
    absolute: String,
    relative: String,
    sourceDate: LocalDate?,
    sourceText: String? = null,
): String {
    if (relative.isNotBlank()) {
        val (offset, terms) = when (relative.trim().uppercase(java.util.Locale.ROOT)) {
            "TODAY" -> 0L to listOf("今天", "今日", "今晚", "今早", "today", "tonight")
            "TOMORROW" -> 1L to listOf("明天", "明日", "明早", "明晚", "tomorrow")
            "DAY_AFTER_TOMORROW" -> 2L to listOf("后天", "後天", "day after tomorrow")
            else -> return ""
        }
        val text = sourceText?.replace("day after tomorrow", "后天", ignoreCase = true) ?: return ""
        if (terms.none { text.contains(it, ignoreCase = true) }) return ""
        return sourceDate?.plusDays(offset)?.toString().orEmpty()
    }
    return try {
        LocalDate.parse(absolute.trim()).toString()
    } catch (_: DateTimeParseException) {
        ""
    }
}
