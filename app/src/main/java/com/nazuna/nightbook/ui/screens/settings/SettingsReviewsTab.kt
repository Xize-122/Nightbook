package com.nazuna.nightbook.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.TomorrowOverride
import com.nazuna.nightbook.review.HolidayCalendar
import com.nazuna.nightbook.review.SummaryScheduler
import com.nazuna.nightbook.service.NightWatchService
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.MintStatus
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.VendingCyan
import com.nazuna.nightbook.ui.components.nightChipBorder
import com.nazuna.nightbook.ui.components.nightChipColors
import com.nazuna.nightbook.ui.rememberLocalDay
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun SettingsReviewsTab(
    permissionRefreshTick: Int,
    restoreRevision: Int,
    onNotify: (String) -> Unit,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val prefs = remember(appContext) { AppPrefs(appContext) }
    var plan by remember(prefs, restoreRevision) { mutableStateOf(prefs.summaryPlan) }
    var tomorrowOverride by remember(prefs, restoreRevision) { mutableStateOf(prefs.tomorrowOverride) }
    val tomorrow = rememberLocalDay().plusDays(1)
    val tomorrowWorkday = when (tomorrowOverride) {
        TomorrowOverride.FORCE_WORKDAY -> true
        TomorrowOverride.FORCE_RESTDAY -> false
        TomorrowOverride.AUTO -> HolidayCalendar.isWorkday(tomorrow)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "settings-schedule-health") {
            ScheduleHealthSettings(permissionsChanged = permissionRefreshTick, onNotify = onNotify)
        }
        item(key = "settings-auto-summary") {
            SummaryPlanEditor(
                plan = plan,
                last = prefs.lastAutoSummaryMillis,
                onSave = {
                    prefs.summaryPlan = it
                    plan = it
                    SummaryScheduler.scheduleNext(appContext)
                    onNotify("已保存总结计划")
                },
                onCatchUp = {
                    NightWatchService.startAutoSummary(appContext, manualCatchUp = true)
                    onNotify("正在手动补跑到期与失败窗口（结果见调度日志）")
                },
            )
        }
        item(key = "settings-schedule-trace") {
            ScheduleTraceCard()
        }
        item(key = "settings-review-sources") {
            NightCard(Modifier.fillMaxWidth()) {
                NightSectionHeader("复盘取数说明", accent = VendingCyan)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "工作表复盘独立分析文件内容。阶段与全天复盘会在发送前去除重复、系统和媒体类噪音。",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        item(key = "settings-workday") {
            NightCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NightSectionHeader(
                        title = stringResource(R.string.settings_tomorrow_override),
                        subtitle = stringResource(R.string.settings_override_hint),
                        accent = NazunaViolet,
                    )
                    Text(
                        text = "内置节假日表覆盖 ${HolidayCalendar.coverage}，其他年份按周一至周五判断。",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            TomorrowOverride.AUTO to stringResource(R.string.settings_override_auto),
                            TomorrowOverride.FORCE_WORKDAY to stringResource(R.string.settings_override_workday),
                            TomorrowOverride.FORCE_RESTDAY to stringResource(R.string.settings_override_restday),
                        ).forEach { (value, label) ->
                            FilterChip(
                                selected = tomorrowOverride == value,
                                onClick = {
                                    tomorrowOverride = value
                                    prefs.tomorrowOverride = value
                                    onNotify(context.getString(R.string.settings_override_saved))
                                },
                                label = { Text(label) },
                                shape = RoundedCornerShape(10.dp),
                                colors = nightChipColors(NazunaViolet),
                                border = nightChipBorder(tomorrowOverride == value, NazunaViolet),
                            )
                        }
                    }
                    NightBadge(
                        label = stringResource(
                            R.string.settings_tomorrow_result,
                            tomorrow.format(DateTimeFormatter.ofPattern("M月d日", Locale.SIMPLIFIED_CHINESE)),
                            if (tomorrowWorkday) stringResource(R.string.settings_workday)
                            else stringResource(R.string.settings_restday),
                        ),
                        accent = if (tomorrowWorkday) NazunaViolet else NeonRose,
                    )
                }
            }
        }
    }
}

@Composable
private fun ScheduleHealthSettings(permissionsChanged: Int, onNotify: (String) -> Unit) {
    val context = LocalContext.current
    val health = remember(context, permissionsChanged) { SummaryScheduler.diagnoseScheduleHealth(context) }
    NightCard(Modifier.fillMaxWidth()) {
        NightSectionHeader(
            title = "调度健康状态",
            accent = if (health.healthy) MintStatus else BeerGold,
            trailing = {
                NightBadge(
                    label = if (health.healthy) "正常" else "需检查",
                    accent = if (health.healthy) MintStatus else BeerGold,
                )
            },
        )
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = if (health.exactAlarmsAllowed) "精确闹钟 · 已允许" else "精确闹钟 · 待授权",
                color = if (health.exactAlarmsAllowed) MintStatus else BeerGold,
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = if (health.batteryOptimizationIgnored) "电池优化 · 已豁免" else "电池优化 · 可能延迟复盘",
                color = if (health.batteryOptimizationIgnored) MintStatus else BeerGold,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (!health.healthy) {
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!health.exactAlarmsAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    TextButton(onClick = {
                        val intent = Intent(
                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.fromParts("package", context.packageName, null),
                        )
                        if (!openSettingsIntent(context, intent)) onNotify("无法打开精确闹钟设置。")
                    }) { Text("精确闹钟设置", color = BeerGold) }
                }
                if (!health.batteryOptimizationIgnored) {
                    TextButton(onClick = {
                        if (!openBatterySettings(context)) onNotify("无法打开电池优化设置。")
                    }) { Text("电池优化设置", color = BeerGold) }
                }
            }
        }
    }
}
