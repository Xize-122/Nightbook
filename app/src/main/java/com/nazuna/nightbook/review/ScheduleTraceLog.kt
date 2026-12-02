package com.nazuna.nightbook.review

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

internal data class ScheduleTrace(
    val id: Long,
    val scheduledAt: Long,
    val receivedAt: Long,
    val outcome: String,
    val nextAlarmAt: Long,
)

internal class ScheduleTraceLog(context: Context) {
    private val store = context.getSharedPreferences("summary_schedule_trace", Context.MODE_PRIVATE)

    fun recent(): List<ScheduleTrace> = synchronized(store) {
        val array = JSONArray(store.getString("records", "[]"))
        List(array.length()) { index ->
            val row = array.getJSONObject(index)
            ScheduleTrace(row.getLong("id"), row.optLong("scheduledAt"), row.optLong("receivedAt"),
                row.optString("outcome"), row.optLong("nextAlarmAt"))
        }
    }

    fun broadcast(scheduledAt: Long, receivedAt: Long): Long = synchronized(store) {
        val records = recent()
        val id = maxOf(receivedAt, (records.firstOrNull()?.id ?: 0L) + 1)
        save(listOf(ScheduleTrace(id, scheduledAt, receivedAt, "", 0)) + records)
        id
    }

    fun outcome(id: Long?, text: String) {
        if (id == null) return
        update(id) { it.copy(outcome = (listOf(it.outcome, text).filter(String::isNotBlank).joinToString("\n")).takeLast(1500)) }
    }

    fun registered(id: Long?, nextAlarmAt: Long) {
        if (id != null) {
            update(id) { it.copy(nextAlarmAt = nextAlarmAt) }
            return
        }
        synchronized(store) {
            if (store.getLong("lastRegistration", 0) == nextAlarmAt) return
            store.edit().putLong("lastRegistration", nextAlarmAt).apply()
            val records = recent()
            val key = maxOf(System.currentTimeMillis(), (records.firstOrNull()?.id ?: 0L) + 1)
            save(listOf(ScheduleTrace(key, 0, 0, "REGISTERED", nextAlarmAt)) + records)
        }
    }

    private fun update(id: Long, change: (ScheduleTrace) -> ScheduleTrace) = synchronized(store) {
        save(recent().map { if (it.id == id) change(it) else it })
    }

    private fun save(records: List<ScheduleTrace>) {
        val array = JSONArray()
        records.take(10).forEach { item ->
            array.put(JSONObject().put("id", item.id).put("scheduledAt", item.scheduledAt)
                .put("receivedAt", item.receivedAt).put("outcome", item.outcome).put("nextAlarmAt", item.nextAlarmAt))
        }
        store.edit().putString("records", array.toString()).apply()
        changes.value++
    }

    companion object {
        private val changes = MutableStateFlow(0L)
        val updates = changes.asStateFlow()
    }
}
