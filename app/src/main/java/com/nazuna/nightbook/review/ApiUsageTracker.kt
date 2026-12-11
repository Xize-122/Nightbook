package com.nazuna.nightbook.review

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class ApiUsageSource(val label: String) {
    AUTO_REVIEW("定时复盘"),
    MANUAL_REVIEW("手动复盘"),
    CHAT("对话与任务拆解"),
    BILL_OCR("截图识图与精算"),
}

internal data class ApiUsageTotal(
    val calls: Int = 0,
    val failures: Int = 0,
    val promptTokens: Long = 0,
    val completionTokens: Long = 0,
)

internal class ApiUsageTracker(context: Context) {
    private val store = context.applicationContext.getSharedPreferences("api_usage", Context.MODE_PRIVATE)

    fun record(
        source: ApiUsageSource,
        promptTokens: Long,
        completionTokens: Long,
        success: Boolean,
        timestamp: Long = System.currentTimeMillis(),
    ) = synchronized(store) {
        val day = Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDate().toString()
        val entries = runCatching { JSONArray(store.getString(day, "[]")) }.getOrElse { JSONArray() }
        entries.put(
            JSONObject()
                .put("source", source.name)
                .put("promptTokens", promptTokens.coerceAtLeast(0))
                .put("completionTokens", completionTokens.coerceAtLeast(0))
                .put("success", success)
                .put("timestamp", timestamp),
        )
        store.edit().putString(day, entries.toString()).apply()
        changes.value++
    }

    fun today(): Map<ApiUsageSource, ApiUsageTotal> = synchronized(store) {
        val entries = runCatching {
            JSONArray(store.getString(LocalDate.now().toString(), "[]"))
        }.getOrElse { JSONArray() }
        val grouped = mutableMapOf<ApiUsageSource, ApiUsageTotal>()
        for (index in 0 until entries.length()) {
            val entry = entries.optJSONObject(index) ?: continue
            val source = ApiUsageSource.entries.firstOrNull { it.name == entry.optString("source") } ?: continue
            val total = grouped[source] ?: ApiUsageTotal()
            grouped[source] = ApiUsageTotal(
                calls = total.calls + 1,
                failures = total.failures + if (entry.optBoolean("success")) 0 else 1,
                promptTokens = total.promptTokens + entry.optLong("promptTokens"),
                completionTokens = total.completionTokens + entry.optLong("completionTokens"),
            )
        }
        grouped
    }

    fun todayAutoCalls(): Int = today()[ApiUsageSource.AUTO_REVIEW]?.calls ?: 0

    fun todayAutoFailures(): Int = today()[ApiUsageSource.AUTO_REVIEW]?.failures ?: 0

    fun todayAutoSuccessfulCalls(): Int {
        val total = today()[ApiUsageSource.AUTO_REVIEW] ?: return 0
        return (total.calls - total.failures).coerceAtLeast(0)
    }

    companion object {
        private val changes = MutableStateFlow(0L)
        val updates = changes.asStateFlow()
    }
}
