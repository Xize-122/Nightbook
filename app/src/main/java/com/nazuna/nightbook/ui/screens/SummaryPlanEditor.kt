package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.review.SummaryPlan
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.BorderHairline
import com.nazuna.nightbook.ui.BorderSubtle
import com.nazuna.nightbook.ui.DangerCrimson
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.TextMuted
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.VendingCyan
import com.nazuna.nightbook.ui.components.NightFieldLabel
import com.nazuna.nightbook.ui.components.NightInfoBanner
import com.nazuna.nightbook.ui.components.NightSettingToggleRow
import com.nazuna.nightbook.ui.components.nightChipBorder
import com.nazuna.nightbook.ui.components.nightChipColors
import com.nazuna.nightbook.ui.components.nightPrimaryButtonColors
import com.nazuna.nightbook.ui.components.nightTextFieldColors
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
        SummaryPlan(
            stages,
            daily,
            times,
            hours,
            repeat,
            LocalTime.parse(from),
            LocalTime.parse(if (until == "24:00") "00:00" else until),
            LocalTime.parse(if (dailyAt == "24:00") "00:00" else dailyAt),
        )
    }.getOrNull()
    val zone = ZoneId.systemDefault()
    val formatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")

    NightCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            NightSectionHeader(
                title = "自动复盘计划",
                subtitle = "上次成功：" + if (last > 0) Instant.ofEpochMilli(last).atZone(zone).format(formatter) else "暂无",
                accent = NazunaViolet,
            )
            NightSettingToggleRow(title = "阶段性总结", checked = stages, onCheckedChange = { stages = it })
            NightSettingToggleRow(title = "全天总结", checked = daily, onCheckedChange = { daily = it })
            if (stages) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TextButton(onClick = {
                        fixed = "12:00"
                        interval = "0"
                        from = "00:00"
                        until = "18:00"
                        daily = true
                        dailyAt = "23:00"
                    }) { Text("省流推荐（12/18点+23点全天）", color = VendingCyan) }
                    TextButton(onClick = {
                        fixed = "06:00 12:00 18:00"
                        interval = "0"
                        from = "00:00"
                        until = "00:00"
                    }) { Text("06 / 12 / 18 点", color = NazunaViolet) }
                    TextButton(onClick = { interval = "2" }) { Text("每 2 小时", color = NazunaViolet) }
                }
                PlanField(fixed, "固定时刻（空格分隔，可留空）") { fixed = it }
                PlanField(interval, "间隔小时（0 为关闭）") { interval = it }
                NightFieldLabel("重复星期")
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    DayOfWeek.entries.forEach { day ->
                        val bit = 1 shl day.ordinal
                        val active = days and bit != 0
                        FilterChip(
                            selected = active,
                            onClick = { days = days xor bit },
                            label = { Text("一二三四五六日"[day.ordinal].toString()) },
                            shape = RoundedCornerShape(10.dp),
                            colors = nightChipColors(NazunaViolet),
                            border = nightChipBorder(active, NazunaViolet),
                        )
                    }
                }
                PlanField(from, "运行开始 HH:mm") { from = it }
                PlanField(until, "运行结束 HH:mm（可跨午夜）") { until = it }
                Text(
                    text = "开始与结束相同时运行 24 小时。跨午夜时按开始当天的星期计算。",
                    color = TextMuted,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            if (daily) PlanField(dailyAt, "全天总结时刻（23:00 为滚动24h，24:00 为自然日）") { dailyAt = it }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgObsidian.copy(alpha = 0.52f),
                border = BorderStroke(0.75.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("接下来三次执行", color = TextPrimary, style = MaterialTheme.typography.labelMedium)
                    draft?.next(Instant.now(), zone)?.forEach { group ->
                        val kinds = group.joinToString("、") {
                            when (it.kind) {
                                "DAILY" -> "全天（${it.reportDate}）"
                                "FIXED" -> "固定阶段"
                                else -> "间隔阶段"
                            }
                        }
                        Text(
                            text = "${group.first().end.atZone(zone).format(formatter)} · $kinds",
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
            if (draft == null) {
                NightInfoBanner(text = "请检查时刻格式（HH:mm）、间隔范围（0-24）和重复星期。", accent = DangerCrimson)
            }
            Spacer(Modifier.height(2.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    enabled = draft != null && draft != plan,
                    onClick = { draft?.let(onSave) },
                    shape = RoundedCornerShape(12.dp),
                    colors = nightPrimaryButtonColors(NazunaViolet),
                    modifier = Modifier.weight(1f),
                ) { Text("保存计划") }
                OutlinedButton(
                    onClick = onCatchUp,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.85.dp, BorderHairline),
                    modifier = Modifier.weight(1f),
                ) { Text("补跑到期总结", color = TextPrimary) }
            }
        }
    }
}

@Composable
private fun PlanField(value: String, label: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        colors = nightTextFieldColors(NazunaViolet),
    )
}
