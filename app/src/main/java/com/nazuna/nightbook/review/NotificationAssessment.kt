package com.nazuna.nightbook.review

import org.json.JSONObject

internal val exclusionCategories = setOf("CASUAL", "AD", "SPAM")
private val categories = exclusionCategories + setOf("WORK", "PAYMENT", "SECURITY", "ACTION", "INFO", "OTHER")

data class NotificationSegment(val id: Long, val app: String, val title: String, val body: String) {
    fun json(): JSONObject = JSONObject().put("id", id).put("app", app).put("title", title).put("body", body)
}

data class NotificationAssessment(val category: String, val exclude: Boolean, val confidence: Double, val reason: String,
    val facts: List<String>, val actions: List<String>) {
    val canExclude: Boolean get() = exclude && confidence >= 0.85 && category in exclusionCategories
}

internal fun parseNotificationAssessments(root: JSONObject, expected: Set<Long>): Map<Long, NotificationAssessment> {
    val array = root.getJSONArray("assessments")
    val rows = mutableMapOf<Long, NotificationAssessment>()
    val seen = mutableSetOf<Long>()
    for (index in 0 until array.length()) {
        val row = array.optJSONObject(index) ?: continue
        val rawId = row.opt("id") as? Number ?: continue
        val id = rawId.toLong()
        if (rawId.toDouble() != id.toDouble() || id !in expected) continue
        if (!seen.add(id)) {
            rows.remove(id)
            continue
        }
        val category = row.opt("category") as? String ?: continue
        val exclude = row.opt("delete") as? Boolean ?: continue
        val confidence = (row.opt("confidence") as? Number)?.toDouble() ?: continue
        val reason = (row.opt("reason") as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
        fun strings(name: String): List<String>? {
            val values = row.optJSONArray(name) ?: return null
            return (0 until values.length()).map { values.opt(it) as? String ?: return null }
        }
        val facts = strings("facts") ?: continue
        val actions = strings("actions") ?: continue
        if (category !in categories || confidence !in 0.0..1.0 ||
            (exclude && (category !in exclusionCategories || facts.isNotEmpty() || actions.isNotEmpty()))
        ) continue
        rows[id] = NotificationAssessment(category, exclude, confidence, reason, facts, actions)
    }
    return rows
}
