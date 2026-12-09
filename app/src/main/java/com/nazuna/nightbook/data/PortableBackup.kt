package com.nazuna.nightbook.data

import android.database.Cursor
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Whitelisted user tables only. Photos, device-specific screenshot URIs and credentials are local. */
object PortableBackup {
    private val tables = listOf("notif_logs", "transactions", "todos", "daily_reviews",
        "chat_messages", "monthly_stats", "phased_reviews", "summary_windows", "dual_profile_entries",
        "night_bgm_logs")
    private const val FORMAT = "nightbook-backup"

    suspend fun export(database: NightbookDatabase, prefs: AppPrefs): String = database.withTransaction {
        val db = database.openHelper.writableDatabase
        val payload = JSONObject()
        for (table in tables) {
            val rows = JSONArray()
            db.query("SELECT * FROM $table").use { cursor ->
                while (cursor.moveToNext()) {
                    val row = JSONObject()
                    cursor.columnNames.forEachIndexed { index, name ->
                        val value: Any = when (cursor.getType(index)) {
                            Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
                            Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(index)
                            Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(index)
                            Cursor.FIELD_TYPE_STRING -> cursor.getString(index)
                            else -> error("Unexpected type for $table.$name")
                        }
                        // A screenshot URI is specific to the device and the current permission grant.
                        row.put(name, if (name == "sourceKey" && value is String &&
                            value.startsWith("screenshot:")) JSONObject.NULL else value)
                    }
                    rows.put(row)
                }
            }
            payload.put(table, rows)
        }
        JSONObject().put("format", FORMAT).put("version", 2).put("tables", payload)
            .put("summaryPlan", JSONObject(prefs.exportSummaryPlan()))
            .put("summaryCursor", prefs.summaryCursor)
            .put("summaryLastSuccess", prefs.lastAutoSummaryMillis)
            .put("settings", prefs.exportPortableSettings())
            .toString(2)
    }

    suspend fun restore(database: NightbookDatabase, prefs: AppPrefs, text: String) {
        val root = JSONObject(text)
        require(root.getString("format") == FORMAT)
        if (root.getInt("version") == 1) {
            database.dao().replaceSnapshot(NightbookBackup.decode(text))
            return
        }
        require(root.getInt("version") == 2)
        val payload = root.getJSONObject("tables")
        val plan = prefs.decodeSummaryPlan(root.getJSONObject("summaryPlan").toString())
        val now = System.currentTimeMillis()
        val cursor = root.getLong("summaryCursor").also { require(it in 1..(now + 86_400_000)) }
        val last = root.getLong("summaryLastSuccess").also { require(it in 0..(now + 86_400_000)) }
        database.withTransaction {
            val db = database.openHelper.writableDatabase
            // Older v2 exports do not contain profiles or BGM logs. Preserve local entries when restoring one.
            val optionalTables = setOf("dual_profile_entries", "night_bgm_logs")
            val restoreTables = tables.filter { it !in optionalTables || payload.has(it) }
            val decoded = restoreTables.associateWith { table -> decodeRows(db, table, payload.getJSONArray(table)) }
            db.execSQL("DELETE FROM screenshot_inbox WHERE state LIKE 'SAVED:%'")
            for (table in restoreTables.asReversed()) db.execSQL("DELETE FROM $table")
            for ((table, data) in decoded) {
                val placeholders = data.columns.joinToString(",") { "?" }
                val fields = data.columns.joinToString(",")
                for (args in data.rows) db.execSQL("INSERT INTO $table ($fields) VALUES ($placeholders)", args)
            }
            checkLinks(db)
        }
        prefs.summaryPlan = plan
        prefs.summaryCursor = cursor
        prefs.lastAutoSummaryMillis = last
        root.optJSONObject("settings")?.let(prefs::importPortableSettings)
    }

    private data class TableData(val columns: List<String>, val rows: List<Array<Any?>>)

    private fun decodeRows(db: SupportSQLiteDatabase, table: String, data: JSONArray): TableData {
        val types = linkedMapOf<String, Pair<String, Boolean>>()
        db.query("PRAGMA table_info($table)").use { cursor ->
            while (cursor.moveToNext()) types[cursor.getString(1)] = cursor.getString(2) to (cursor.getInt(3) == 1)
        }
        val rows = (0 until data.length()).map { rowIndex ->
            val row = data.getJSONObject(rowIndex)
            if (table == "phased_reviews") {
                require(ReviewMode.entries.any { it.name == valueForColumn(table, row, "reviewMode") })
            }
            if (table == "dual_profile_entries") {
                require(ProfileSide.entries.any { it.name == row.getString("profileSide") })
            }
            types.map { (name, type) ->
                val value = valueForColumn(table, row, name)
                when {
                    value === JSONObject.NULL && !type.second -> null
                    type.first == "INTEGER" && value is Number && value.toLong().toDouble() == value.toDouble() -> value.toLong()
                    type.first == "REAL" && value is Number && value.toDouble().isFinite() -> value.toDouble()
                    type.first == "TEXT" && value is String -> value
                    else -> error("Invalid value for $table.$name")
                }.also {
                    if (name == "id" && it is Long) require(it > 0)
                    if (table in setOf("daily_reviews", "todos") && name == "date" && it is String &&
                        (it.isNotEmpty() || table == "daily_reviews")
                    ) LocalDate.parse(it)
                    if (table == "transactions" && name == "amount") {
                        require(it is Double && it in 0.0..1_000_000_000.0)
                    }
                }
            }.toTypedArray<Any?>()
        }
        return TableData(types.keys.toList(), rows)
    }

    private fun valueForColumn(table: String, row: JSONObject, column: String): Any {
        if (row.has(column)) return row.get(column)
        return when {
            table == "transactions" && column == "itemTitle" -> ""
            table == "summary_windows" && column == "retryCount" -> 0L
            table == "todos" && column == "similarityNote" -> JSONObject.NULL
            table == "todos" && column == "deferCount" -> 0L
            table == "phased_reviews" && column == "tableName" -> JSONObject.NULL
            table == "phased_reviews" && column == "reviewMode" ->
                if ((row.opt("tableName") as? String)?.isNotBlank() == true) "WORKBOOK" else "PHASED"
            table in setOf("daily_reviews", "phased_reviews") && column in setOf("title", "userNote") -> ""
            table in setOf("daily_reviews", "phased_reviews") && column == "confirmedAt" -> JSONObject.NULL
            table == "daily_reviews" && column == "nightNumber" -> JSONObject.NULL
            table == "daily_reviews" && column in setOf("nextPreview", "bloodFlavor") -> ""
            else -> row.get(column)
        }
    }

    private fun checkLinks(db: SupportSQLiteDatabase) {
        val invalidLinks = listOf(
            "SELECT 1 FROM todos t LEFT JOIN todos p ON p.id=t.parentId WHERE t.parentId IS NOT NULL AND (p.id IS NULL OR p.id=t.id)",
            "SELECT 1 FROM todos t LEFT JOIN transactions p ON p.id=t.transactionId WHERE t.transactionId IS NOT NULL AND p.id IS NULL",
            "SELECT 1 FROM transactions t LEFT JOIN transactions p ON p.id=t.settlesId WHERE t.settlesId IS NOT NULL AND (p.id IS NULL OR p.type!='EXPENSE' OR t.type!='INCOME')",
        )
        for (sql in invalidLinks) db.query(sql).use { require(!it.moveToFirst()) { "Invalid business reference" } }
    }
}
