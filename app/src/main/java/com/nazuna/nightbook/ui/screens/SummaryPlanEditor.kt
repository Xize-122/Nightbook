package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.review.SummaryPlan
import com.nazuna.nightbook.ui.NightInk
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun SummaryPlanEditor(plan: SummaryPlan, last: Long, onSave: (SummaryPlan) -> Unit, onCatchUp: () -> Unit) {
    var stages by rememberSaveable(plan) { mutableStateOf(plan.stages) }
    var daily by rememberSaveable(plan) { mutableStateOf(plan.daily) }
    var fixed by rememberSaveable(plan) { mutableStateOf(plan.fixed.sorted().joinToString(" ")) }
    var interval by rememberSaveable(plan) { mutableStateOf(plan.intervalHours.toString()) }
    var days by rememberSaveable(plan) { mutableStateOf(plan.days.fold(0) { mask, day -> mask or (1 shl day.ordinal) }) }
    var from by rememberSaveable(plan) { mutableStateOf(plan.from.toString()) }
    var until by rememberSaveable(plan) { mutableStateOf(plan.until.toString()) }
    var dailyAt by rememberSaveable(plan) { mutableStateOf(if (plan.dailyAt == LocalTime.MIDNIGHT) "24:00" else plan.dailyAt.toString()) }
    val draft = runCatching {
        val times = fixed.trim().split(Regex("[ ,，]+")).filter { it.isNotBlank() }.map(LocalTime::parse).toSet()
        val hours = interval.toInt().also { require(it in 0..24) }
        val repeat = DayOfWeek.entries.filter { days and (1 shl it.ordinal) != 0 }.toSet()
        require(!stages || (repeat.isNotEmpty() && (times.isNotEmpty() || hours > 0)))
        SummaryPlan(stages, daily, times, hours, repeat, LocalTime.parse(from),
            LocalTime.parse(if (until == "24:00") "00:00" else until),
            LocalTime.parse(if (dailyAt == "24:00") "00:00" else dailyAt))
    }.getOrNull()
    val zone = ZoneId.systemDefault()
    val formatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PlanSwitch("阶段性总结", stages) { stages = it }
        PlanSwitch("全天总结", daily) { daily = it }
        if (stages) {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(onClick = {
                    fixed = "12:00"
                    interval = "0"
                    from = "00:00"
                    until = "18:00"
                    daily = true
                    dailyAt = "23:00"
                }) { Text("省流推荐（12/18点+23点全天）") }
                TextButton(onClick = {
                    fixed = "06:00 12:00 18:00"
                    interval = "0"
                    from = "00:00"
                    until = "00:00"
                }) { Text("06 / 12 / 18 点") }
                TextButton(onClick = { interval = "2" }) { Text("每 2 小时") }
            }
            PlanField(fixed, "固定时刻（空格分隔，可留空）") { fixed = it }
            PlanField(interval, "间隔小时（0 为关闭）") { interval = it }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                DayOfWeek.entries.forEach { day ->
                    val bit = 1 shl day.ordinal
                    FilterChip(days and bit != 0, { days = days xor bit }, { Text("一二三四五六日"[day.ordinal].toString()) })
                }
            }
            PlanField(from, "运行开始 HH:mm") { from = it }
            PlanField(until, "运行结束 HH:mm（可跨午夜）") { until = it }
            Text("开始与结束相同时运行 24 小时。跨午夜时按开始当天的星期计算。", color = NightInk.muted)
        }
        if (daily) PlanField(dailyAt, "全天总结时刻（23:00 为滚动24h，24:00 为自然日）") { dailyAt = it }
        Text("接下来三次", color = NightInk.text)
        draft?.next(Instant.now(), zone)?.forEach { group ->
            val kinds = group.joinToString("、") {
                when (it.kind) { "DAILY" -> "全天（${it.reportDate}）"; "FIXED" -> "固定阶段"; else -> "间隔阶段" }
            }
            Text("${group.first().end.atZone(zone).format(formatter)}  $kinds", color = NightInk.muted)
        }
        if (draft == null) Text("检查时刻、间隔和重复星期。", color = NightInk.rose)
        Text("上次成功 " + if (last > 0) Instant.ofEpochMilli(last).atZone(zone).format(formatter) else "暂无",
            color = NightInk.muted)
        Row {
            TextButton(enabled = draft != null && draft != plan, onClick = { draft?.let(onSave) }) { Text("保存计划") }
            TextButton(onClick = onCatchUp) { Text("补跑到期总结") }
        }
    }
}

@Composable
private fun PlanSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = NightInk.text)
        Switch(checked, onChange)
    }
}

@Composable
private fun PlanField(value: String, label: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
}
