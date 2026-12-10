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
    val array = root.optJSONArray("assessments") ?: return emptyMap()
    return parseNotificationAssessmentArray(array, expected)
}

internal fun parseNotificationAssessmentsSalvage(rawContent: String, expected: Set<Long>): Map<Long, NotificationAssessment> {
    val arrKey = rawContent.indexOf("\"assessments\"")
    if (arrKey < 0) return emptyMap()
    val arrStart = rawContent.indexOf('[', arrKey)
    if (arrStart < 0) return emptyMap()
    val items = org.json.JSONArray()
    var i = arrStart + 1
    while (i < rawContent.length) {
        val objStart = rawContent.indexOf('{', i)
        if (objStart < 0) break
        var depth = 0
        var inString = false
        var escaped = false
        var objEnd = -1
        for (j in objStart until rawContent.length) {
            val ch = rawContent[j]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            objEnd = j
                            break
                        }
                    }
                }
            }
        }
        if (objEnd < 0) break
        runCatching { JSONObject(rawContent.substring(objStart, objEnd + 1)) }.getOrNull()?.let(items::put)
        i = objEnd + 1
    }
    return parseNotificationAssessmentArray(items, expected)
}

private fun parseNotificationAssessmentArray(
    array: org.json.JSONArray,
    expected: Set<Long>,
): Map<Long, NotificationAssessment> {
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
