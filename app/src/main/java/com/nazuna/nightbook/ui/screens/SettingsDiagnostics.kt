package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.review.ApiUsageSource
import com.nazuna.nightbook.review.ApiUsageTotal
import com.nazuna.nightbook.review.ApiUsageTracker
import com.nazuna.nightbook.review.ScheduleTraceLog
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.BorderSubtle
import com.nazuna.nightbook.ui.DangerCrimson
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.TextMuted
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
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
    DiagnosticCard("今日 AI 调用台账", accent = VendingCyan) {
        ApiUsageSource.entries.forEach { source ->
            val totals = usage[source] ?: ApiUsageTotal()
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgObsidian.copy(alpha = 0.5f),
                border = BorderStroke(0.75.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = source.label,
                            color = TextPrimary,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "输入 ${totals.promptTokens} · 输出 ${totals.completionTokens} Token",
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    NightBadge(
                        label = "${totals.calls} 次" + if (totals.failures > 0) " / 失败 ${totals.failures}" else "",
                        accent = if (totals.failures > 0) DangerCrimson else VendingCyan,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ScheduleTraceCard() {
    val context = LocalContext.current
    val log = remember(context) { ScheduleTraceLog(context) }
    val update = ScheduleTraceLog.updates.collectAsState().value
    val records = remember(log, update) { log.recent() }
    DiagnosticCard("调度自检日志（近 10 条）", accent = NazunaViolet) {
        if (records.isEmpty()) {
            Text("暂无复盘调度记录", color = TextMuted, style = MaterialTheme.typography.bodySmall)
        }
        records.forEach { row ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgObsidian.copy(alpha = 0.5f),
                border = BorderStroke(0.75.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "预定 ${traceTime(row.scheduledAt)} · 唤醒 ${traceTime(row.receivedAt)}",
                        color = TextPrimary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(
                        text = "下一次 ${traceTime(row.nextAlarmAt)}",
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    if (row.outcome.isNotBlank()) {
                        Text(row.outcome, color = TextMuted, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticCard(title: String, accent: Color, content: @Composable () -> Unit) {
    NightCard(modifier = Modifier.fillMaxWidth()) {
        NightSectionHeader(title = title, accent = accent)
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            content()
        }
    }
}

private val traceFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")

private fun traceTime(millis: Long): String =
    if (millis <= 0) "—" else traceFormatter.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
