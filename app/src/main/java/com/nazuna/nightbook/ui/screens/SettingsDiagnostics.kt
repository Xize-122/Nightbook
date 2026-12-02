package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.review.ApiUsageSource
import com.nazuna.nightbook.review.ApiUsageTotal
import com.nazuna.nightbook.review.ApiUsageTracker
import com.nazuna.nightbook.review.ScheduleTraceLog
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightInk
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.VendingCyan
import com.nazuna.nightbook.ui.rememberLocalDay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun ApiUsageCard() {
    val context = LocalContext.current
    val tracker = remember(context) { ApiUsageTracker(context) }
    val update = ApiUsageTracker.updates.collectAsState().value
    val day = rememberLocalDay()
    val usage = remember(tracker, update, day) { tracker.today() }
    DiagnosticCard("今日 AI 调用台账", kicker = "TOKEN TELEMETRY", accent = VendingCyan) {
        ApiUsageSource.entries.forEach { source ->
            val totals = usage[source] ?: ApiUsageTotal()
            Text(
                "${source.label} · ${totals.calls} 次（失败 ${totals.failures}）",
                color = NightInk.text,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "输入 ${totals.promptTokens} · 输出 ${totals.completionTokens} Token",
                color = NightInk.muted,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
internal fun ScheduleTraceCard() {
    val context = LocalContext.current
    val log = remember(context) { ScheduleTraceLog(context) }
    val update = ScheduleTraceLog.updates.collectAsState().value
    val records = remember(log, update) { log.recent() }
    DiagnosticCard("调度自检日志（近 10 条）", kicker = "ALARM TRACE", accent = NazunaViolet) {
        if (records.isEmpty()) Text("暂无复盘调度记录", color = NightInk.muted, style = MaterialTheme.typography.bodySmall)
        records.forEach { row ->
            Text(
                "预定 ${traceTime(row.scheduledAt)} · 唤醒 ${traceTime(row.receivedAt)}",
                color = NightInk.text,
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "下一次 ${traceTime(row.nextAlarmAt)}",
                color = NightInk.muted,
                style = MaterialTheme.typography.bodySmall,
            )
            if (row.outcome.isNotBlank()) {
                Text(row.outcome, color = NightInk.muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun DiagnosticCard(title: String, kicker: String, accent: Color, content: @Composable () -> Unit) {
    NightCard(modifier = Modifier.fillMaxWidth(), accentStrip = accent) {
        NightSectionHeader(title = title, kicker = kicker, accent = accent)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            content()
        }
    }
}

private val traceFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")

private fun traceTime(millis: Long): String =
    if (millis <= 0) "—" else traceFormatter.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
