package com.nazuna.nightbook.data

import java.text.Normalizer
import java.util.Locale

internal object ReviewTodoMatcher {
    data class Match(val existing: TodoEntity, val duplicate: Boolean)

    private val separators = Regex("[\\s\\p{P}]+")

    private fun key(title: String): String =
        Normalizer.normalize(title, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
            .replace(separators, "")

    fun find(draft: TodoEntity, existing: List<TodoEntity>): Match? {
        val title = key(draft.title)
        if (title.isBlank()) return null
        val candidates = existing.filter { it.status != "IGNORED" && (draft.id == 0L || it.id != draft.id) }
        candidates.firstOrNull { row ->
            draft.date.isNotBlank() && row.date == draft.date &&
                row.domain == draft.domain && key(row.title) == title
        }?.let { return Match(it, duplicate = true) }

        val nearest = candidates.asSequence()
            .map { it to similarity(title, key(it.title)) }
            .filter { it.second >= 0.68 }
            .maxByOrNull { it.second }
        return nearest?.let { Match(it.first, duplicate = false) }
    }

    private fun similarity(left: String, right: String): Double {
        if (left == right) return 1.0
        if (minOf(left.length, right.length) < 4) return 0.0
        if (left.contains(right) || right.contains(left)) {
            return minOf(left.length, right.length).toDouble() / maxOf(left.length, right.length)
        }
        val a = left.windowed(2).toSet()
        val b = right.windowed(2).toSet()
        return 2.0 * a.count { it in b } / (a.size + b.size)
    }

    fun note(row: TodoEntity): String =
        "可能与「${row.title}」重复（${row.date.ifBlank { "未设日期" }}），请确认是否为同一事项。"
}
