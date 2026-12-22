package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nazuna.nightbook.data.DailyReviewEntity
import com.nazuna.nightbook.data.NightBgmEntity
import com.nazuna.nightbook.data.NightbookDao
import com.nazuna.nightbook.data.NotifLogEntity
import com.nazuna.nightbook.data.NotificationParser
import com.nazuna.nightbook.data.PhasedReviewEntity
import com.nazuna.nightbook.data.ReviewMode
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.data.displayTitle
import com.nazuna.nightbook.review.NightCounter
import com.nazuna.nightbook.review.cleanReviewBody
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.BorderHairline
import com.nazuna.nightbook.ui.BorderSubtle
import com.nazuna.nightbook.ui.DangerCrimson
import com.nazuna.nightbook.ui.MintStatus
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.SurfaceElevated
import com.nazuna.nightbook.ui.TextMuted
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.ThoughtDisclosure
import com.nazuna.nightbook.ui.VendingCyan
import com.nazuna.nightbook.ui.components.NightDialog
import com.nazuna.nightbook.ui.components.NightFieldLabel
import com.nazuna.nightbook.ui.components.NightInfoBanner
import com.nazuna.nightbook.ui.components.NightModalSheet
import com.nazuna.nightbook.ui.components.nightChipBorder
import com.nazuna.nightbook.ui.components.nightChipColors
import com.nazuna.nightbook.ui.components.nightPrimaryButtonColors
import com.nazuna.nightbook.ui.components.nightTextFieldColors
import com.nazuna.nightbook.ui.components.nightTonalButtonColors
import com.nazuna.nightbook.ui.decodeTaskList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class TimelineItem(val id: String, val time: Long, val label: String, val open: () -> Unit)

internal sealed interface ReviewKey {
    data class Daily(val date: String) : ReviewKey
    data class Phased(val id: Long) : ReviewKey
}

internal data class ReviewTrace(
    val label: String,
    val summary: String,
    val references: String?,
    val start: Long?,
    val end: Long?,
    val reasoning: String = "",
    val metrics: String? = null,
    val taskGroups: List<Pair<String, List<String>>> = emptyList(),
    val key: ReviewKey? = null,
    val title: String = "",
    val userNote: String = "",
    val tableName: String? = null,
    val confirmedAt: Long? = null,
    val nightNumber: Int? = null,
    val nextPreview: String = "",
    val bloodFlavor: String = "",
) {
    val displayTitle: String get() = title.ifBlank { label }
}

internal fun DailyReviewEntity.toTrace(): ReviewTrace {
    val label = if (reviewType == "BIWEEKLY") "双周复盘" else "全天复盘"
    val expense = String.format(Locale.ROOT, "%.2f", totalExpense)
    return ReviewTrace(
        "$label · $date",
        summary,
        sources,
        coverageStart,
        coverageEnd,
        reasoningContent,
        metrics = "支出 ¥$expense · 亮屏 $screenMinutes 分钟 · 解锁 $unlockCount 次\n" +
            "首次亮屏 ${firstWakeTime.ifBlank { "—" }} · 凌晨亮屏 $lateNightMinutes 分钟",
        key = ReviewKey.Daily(date),
        title = title,
        userNote = userNote,
        confirmedAt = confirmedAt,
        nightNumber = nightNumber,
        nextPreview = nextPreview,
        bloodFlavor = bloodFlavor,
    )
}

internal fun PhasedReviewEntity.toTrace(): ReviewTrace {
    val workbook = reviewMode == ReviewMode.WORKBOOK.name || !tableName.isNullOrBlank()
    return ReviewTrace(
        label = tableName?.takeIf { it.isNotBlank() } ?: if (workbook) "工作表复盘" else "阶段复盘",
        summary = summary,
        references = sources,
        start = startMillis.takeUnless { workbook },
        end = endMillis.takeUnless { workbook },
        reasoning = reasoningContent,
        taskGroups = listOf(
            "优先处理" to decodeTaskList(immediateTasks),
            "稍后跟进" to decodeTaskList(laterTasks),
            "仅供参考" to decodeTaskList(infoOnly),
        ),
        key = ReviewKey.Phased(id),
        title = title,
        userNote = userNote,
        tableName = tableName,
        confirmedAt = confirmedAt,
    )
}

@Composable
internal fun BillFilter(label: String, options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        NightFieldLabel(label)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(
                selected = selected.isEmpty(),
                onClick = { onSelect("") },
                label = { Text("全部") },
                shape = RoundedCornerShape(10.dp),
                colors = nightChipColors(BeerGold),
                border = nightChipBorder(selected.isEmpty(), BeerGold),
            )
            options.forEach { option ->
                val active = selected == option
                FilterChip(
                    selected = active,
                    onClick = { onSelect(option) },
                    label = { Text(option) },
                    shape = RoundedCornerShape(10.dp),
                    colors = nightChipColors(BeerGold),
                    border = nightChipBorder(active, BeerGold),
                )
            }
        }
    }
}

@Composable
internal fun ReviewTraceDialog(
    dao: NightbookDao,
    initial: ReviewTrace,
    close: () -> Unit,
    openBill: (TransactionEntity) -> Unit,
    openTodo: (TodoEntity) -> Unit,
    onNotify: (String) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var row by remember(initial) { mutableStateOf(initial) }
    var editing by remember(initial.key) { mutableStateOf(false) }
    var deleting by remember(initial.key) { mutableStateOf(false) }
    val refs = remember(row.references) {
        row.references?.let { runCatching { JSONObject(it) }.getOrNull() }
    }
    fun ids(key: String): List<Long> = refs?.optJSONArray(key)?.let { array ->
        (0 until array.length()).mapNotNull { (array.opt(it) as? Number)?.toLong() }
    }.orEmpty()
    var selection by remember { mutableStateOf<NotifLogEntity?>(null) }
    var correction by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }
    var showSources by remember(initial.key) { mutableStateOf(false) }
    var sourceLabels by remember(initial.key) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var associatedCount by remember(initial.key, initial.start, initial.end) { mutableStateOf<Long?>(null) }
    var nightBgms by remember(initial.key) { mutableStateOf<List<NightBgmEntity>>(emptyList()) }
    var confirmDialogOpen by remember(initial.key) { mutableStateOf(false) }
    var confirming by remember(initial.key) { mutableStateOf(false) }

    LaunchedEffect(row.key, row.start, row.end, row.confirmedAt) {
        val s = row.start
        val e = row.end
        associatedCount = if (s != null && e != null && e > s) {
            withContext(Dispatchers.IO) { runCatching { dao.countAllNotifLogsInRange(s, e) }.getOrDefault(0L) }
        } else 0L
        nightBgms = withContext(Dispatchers.IO) {
            runCatching {
                when (val key = row.key) {
                    is ReviewKey.Daily -> {
                        if (s != null && e != null && e > s) {
                            dao.nightBgmsInRange(s, e).ifEmpty { dao.nightBgmsForDate(key.date) }
                        } else {
                            dao.nightBgmsForDate(key.date)
                        }
                    }
                    else -> emptyList()
                }.distinctBy { "${it.trackTitle}|${it.artist}" }.take(5)
            }.getOrDefault(emptyList())
        }
    }

    fun openSource(kind: String, id: Long) {
        scope.launch {
            when (kind) {
                "N" -> runCatching { dao.notifLog(id) }.onSuccess { log ->
                    selection = log?.takeIf { it.excludedUntil == null || it.excludedUntil > System.currentTimeMillis() }
                    correction = selection?.content.orEmpty()
                    feedback = if (selection == null) "该通知已清理或已过期" else null
                }.onFailure { feedback = "读取通知失败，请重试" }
                "T" -> runCatching { dao.transaction(id) }.onSuccess { bill ->
                    if (bill == null) feedback = "账单已撤除" else openBill(bill)
                }.onFailure { feedback = "读取账单失败，请重试" }
                "D" -> runCatching { dao.todo(id) }.onSuccess { task ->
                    if (task == null) feedback = "待办已撤除" else openTodo(task)
                }.onFailure { feedback = "读取待办失败，请重试" }
            }
        }
    }

    val date = DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault())
    val timeOnly = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
    val notifIds = remember(refs) { ids("notifications") }
    val txIds = remember(refs) { ids("transactions") }
    val todoIds = remember(refs) { ids("todos") }
    val totalSources = notifIds.size + txIds.size + todoIds.size
    val cleanedSummary = remember(row.summary) { cleanReviewBody(row.summary) }
    val cleanedNote = remember(row.userNote) { cleanReviewBody(row.userNote) }

    LaunchedEffect(showSources, row.references) {
        if (!showSources || totalSources == 0 || sourceLabels.isNotEmpty()) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            val map = LinkedHashMap<String, String>()
            txIds.forEach { id ->
                val bill = runCatching { dao.transaction(id) }.getOrNull()
                map["T:$id"] = if (bill != null) {
                    val sign = if (bill.type == "INCOME") "+" else "-"
                    val amt = String.format(Locale.US, "%.2f", bill.amount)
                    "账单 · ${timeOnly.format(Instant.ofEpochMilli(bill.timestamp))} ${bill.displayTitle()} $sign¥$amt"
                } else {
                    "账单 · 已删除"
                }
            }
            todoIds.forEach { id ->
                val task = runCatching { dao.todo(id) }.getOrNull()
                map["D:$id"] = if (task != null) "待办 · ${task.title}" else "待办 · 已删除"
            }
            notifIds.forEach { id ->
                val log = runCatching { dao.notifLog(id) }.getOrNull()
                    ?.takeIf { it.excludedUntil == null || it.excludedUntil > System.currentTimeMillis() }
                map["N:$id"] = if (log != null) {
                    val snippet = log.content.ifBlank { log.title }.replace(Regex("\\s+"), " ").trim().take(28)
                    "${timeOnly.format(Instant.ofEpochMilli(log.timestamp))} ${log.appName} · $snippet"
                } else {
                    "通知 · 已清理或已过期"
                }
            }
            map
        }
        sourceLabels = loaded
    }

    val start = row.start
    val end = row.end
    val subtitleText = when {
        start != null && end != null -> "覆盖 ${date.format(Instant.ofEpochMilli(start))} 至 ${date.format(Instant.ofEpochMilli(end))}"
        !row.tableName.isNullOrBlank() -> "工作表 · ${row.tableName}"
        else -> null
    }
    val count = associatedCount ?: 0L

    NightModalSheet(
        title = row.displayTitle,
        subtitle = subtitleText,
        onDismiss = close,
        headerActions = if (row.key != null) {
            { ReviewActionButtons(onEdit = { editing = true }, onDelete = { deleting = true }) }
        } else null,
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    row.key != null && row.confirmedAt == null -> {
                        Button(
                            enabled = !confirming,
                            onClick = { confirmDialogOpen = true },
                            shape = RoundedCornerShape(14.dp),
                            colors = nightTonalButtonColors(MintStatus),
                            modifier = Modifier.weight(1.25f),
                        ) {
                            Text("确认复盘")
                        }
                    }
                    row.key != null && count > 0L -> {
                        Button(
                            enabled = !confirming,
                            onClick = { confirmDialogOpen = true },
                            shape = RoundedCornerShape(14.dp),
                            colors = nightTonalButtonColors(BeerGold),
                            modifier = Modifier.weight(1.25f),
                        ) {
                            Text("清理时段通知 ($count)")
                        }
                    }
                }
                OutlinedButton(
                    onClick = close,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(0.85.dp, BorderHairline),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("关闭", color = TextSecondary)
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (row.key != null) {
                    val confirmedAt = row.confirmedAt
                    if (confirmedAt != null) {
                        NightBadge(
                            label = "✓ 已确认 · ${date.format(Instant.ofEpochMilli(confirmedAt))}",
                            accent = MintStatus,
                        )
                    } else {
                        NightBadge(label = "待手动确认", accent = BeerGold)
                    }
                }
                row.nightNumber?.let { NightBadge(NightCounter.formatEpisode(it), accent = NazunaViolet) }
                if (row.bloodFlavor.isNotBlank()) {
                    NightBadge("血味 · ${row.bloodFlavor}", accent = NeonRose)
                }
                if (count > 0L) {
                    NightBadge("关联通知 $count 条", accent = TextSecondary)
                }
            }

            if (cleanedNote.isNotBlank()) {
                NightInfoBanner(text = cleanedNote, accent = NazunaViolet)
            }

            row.metrics?.let { metricBlock ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BgObsidian.copy(alpha = 0.55f),
                    border = BorderStroke(0.75.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = metricBlock,
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                    )
                }
            }

            Text(
                text = cleanedSummary,
                color = TextPrimary,
                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
            )

            if (row.nextPreview.isNotBlank()) {
                NightInfoBanner(
                    text = "下集预告 · ${cleanReviewBody(row.nextPreview)}",
                    accent = VendingCyan,
                )
            }

            if (nightBgms.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceElevated.copy(alpha = 0.78f),
                    border = BorderStroke(0.75.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Outlined.MusicNote, contentDescription = null, tint = VendingCyan, modifier = Modifier.size(16.dp))
                            Text("今夜的歌", color = VendingCyan, style = MaterialTheme.typography.titleSmall)
                        }
                        nightBgms.forEach { bgm ->
                            val at = timeOnly.format(Instant.ofEpochMilli(bgm.timestamp))
                            val track = bgm.trackTitle + if (bgm.artist.isNotBlank()) " — ${bgm.artist}" else ""
                            Text(
                                text = "$at · $track（${bgm.appName}）",
                                color = TextSecondary,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }

            row.taskGroups.filter { it.second.isNotEmpty() }.forEach { (label, tasks) ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceElevated.copy(alpha = 0.72f),
                    border = BorderStroke(0.75.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(label, color = TextPrimary, style = MaterialTheme.typography.titleSmall)
                        tasks.forEach { task ->
                            val cleaned = cleanReviewBody(task)
                            if (cleaned.isNotBlank()) {
                                Text("• $cleaned", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            ThoughtDisclosure(row.reasoning)

            if (refs == null && row.tableName.isNullOrBlank()) {
                Text("该记录没有保存来源清单。", color = TextMuted, style = MaterialTheme.typography.bodySmall)
            }
            feedback?.let { NightInfoBanner(text = it, accent = DangerCrimson) }

            selection?.let { log ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(0.85.dp, BorderHairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${log.appName} · ${log.title}", color = TextPrimary, style = MaterialTheme.typography.titleSmall)
                        if (log.excludedUntil != null) {
                            Text("该来源已排除", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedTextField(
                            value = correction,
                            onValueChange = { correction = it },
                            label = { Text("脱敏内容") },
                            shape = RoundedCornerShape(12.dp),
                            colors = nightTextFieldColors(NazunaViolet),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(
                            onClick = {
                                scope.launch {
                                    val safe = NotificationParser.redactSensitive(correction, log.title).text
                                    runCatching {
                                        dao.updateNotifLog(
                                            log.copy(
                                                content = safe,
                                                excludedUntil = null,
                                                assessment = null,
                                                retryAt = null,
                                                aiScreened = true,
                                            ),
                                        )
                                    }.onSuccess {
                                        feedback = if (it == 1) "已纠正来源" else "通知来源已清理"
                                        selection = null
                                    }.onFailure { feedback = "保存失败，请重试" }
                                }
                            },
                            contentPadding = PaddingValues(0.dp),
                        ) { Text("保存更正", color = NazunaViolet) }
                    }
                }
            }

            if (totalSources > 0) {
                val summaryParts = buildList {
                    if (notifIds.isNotEmpty()) add("${notifIds.size} 条通知")
                    if (txIds.isNotEmpty()) add("${txIds.size} 笔账单")
                    if (todoIds.isNotEmpty()) add("${todoIds.size} 条待办")
                }.joinToString(" · ")
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceElevated.copy(alpha = 0.65f),
                    border = BorderStroke(0.75.dp, BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { showSources = !showSources },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (showSources) "收起来源明细（$summaryParts）" else "查看来源明细（$summaryParts）",
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Icon(
                            imageVector = if (showSources) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (showSources) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        txIds.forEach { id ->
                            SourceRowItem(sourceLabels["T:$id"] ?: "加载账单中…") { openSource("T", id) }
                        }
                        todoIds.forEach { id ->
                            SourceRowItem(sourceLabels["D:$id"] ?: "加载待办中…") { openSource("D", id) }
                        }
                        notifIds.forEach { id ->
                            SourceRowItem(sourceLabels["N:$id"] ?: "加载通知中…") { openSource("N", id) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }

    if (confirmDialogOpen && row.key != null) {
        val key = row.key!!
        fun executeConfirm(deleteAssociated: Boolean) {
            confirming = true
            scope.launch {
                try {
                    val now = System.currentTimeMillis()
                    val deleted = withContext(Dispatchers.IO) {
                        when (key) {
                            is ReviewKey.Daily -> dao.confirmDailyReviewAndClean(key.date, row.start, row.end, deleteAssociated, now)
                            is ReviewKey.Phased -> dao.confirmPhasedReviewAndClean(key.id, row.start, row.end, deleteAssociated, now)
                        }
                    }
                    row = row.copy(confirmedAt = row.confirmedAt ?: now)
                    if (deleteAssociated) {
                        associatedCount = 0L
                        sourceLabels = emptyMap()
                    }
                    confirmDialogOpen = false
                    onNotify(
                        if (deleteAssociated) "复盘已确认，并清理了该时段 $deleted 条关联通知。"
                        else "复盘已确认，时段原始通知已保留。",
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    feedback = "确认失败，请重试。"
                } finally {
                    confirming = false
                }
            }
        }
        NightDialog(
            title = if (row.confirmedAt == null) "确认复盘内容" else "清理时段关联信息",
            onDismiss = { if (!confirming) confirmDialogOpen = false },
            dismissButton = {
                Row {
                    TextButton(enabled = !confirming, onClick = { confirmDialogOpen = false }) {
                        Text("取消", color = TextSecondary)
                    }
                    if (row.confirmedAt == null && count > 0L) {
                        TextButton(enabled = !confirming, onClick = { executeConfirm(deleteAssociated = false) }) {
                            Text("仅确认保留", color = NazunaViolet)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !confirming,
                    onClick = { executeConfirm(deleteAssociated = count > 0L) },
                ) {
                    Text(
                        text = if (count > 0L) "确认并删除关联信息" else "确认复盘",
                        color = if (count > 0L) DangerCrimson else MintStatus,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
        ) {
            Text(
                if (count > 0L) {
                    "该复盘时段内共有 $count 条关联通知日志。删除后将不再占用空间或被重复读取；已保存的账单、待办与本条复盘正文不受任何影响。"
                } else {
                    "该时段内已无残留原始通知日志，确认后将标记此复盘为已确认。"
                },
                color = TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }

    if (editing) {
        ReviewMetaDialog(dao, row, onDismiss = { editing = false }) {
            row = it
            editing = false
            onNotify("复盘已更新。")
        }
    }
    if (deleting) {
        ReviewDeleteDialog(dao, row, onDismiss = { deleting = false }) {
            deleting = false
            close()
            onNotify("复盘已删除。")
        }
    }
}

@Composable
private fun SourceRowItem(label: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = BgObsidian.copy(alpha = 0.55f),
        border = BorderStroke(0.75.dp, BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = label,
                color = TextPrimary,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
internal fun ReviewActionButtons(onEdit: () -> Unit, onDelete: () -> Unit) {
    IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
        Icon(
            Icons.Outlined.Edit,
            contentDescription = "编辑复盘标题与备注",
            tint = NazunaViolet,
            modifier = Modifier.size(18.dp),
        )
    }
    IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
        Icon(
            Icons.Outlined.DeleteOutline,
            contentDescription = "删除复盘",
            tint = DangerCrimson.copy(alpha = 0.85f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
internal fun ReviewDeleteDialog(
    dao: NightbookDao,
    row: ReviewTrace,
    onDismiss: () -> Unit,
    onDeleted: () -> Unit,
) {
    val key = row.key ?: return
    DeleteConfirmationDialog(
        title = "删除复盘",
        message = "删除「${row.displayTitle}」？",
        onDismiss = onDismiss,
        delete = {
            when (key) {
                is ReviewKey.Daily -> dao.deleteDailyReview(key.date)
                is ReviewKey.Phased -> dao.deletePhasedReviewCleanly(key.id)
            }
        },
        onDeleted = onDeleted,
    )
}

@Composable
internal fun ReviewMetaDialog(
    dao: NightbookDao,
    row: ReviewTrace,
    onDismiss: () -> Unit,
    onSaved: (ReviewTrace) -> Unit,
) {
    val key = row.key ?: return
    val scope = rememberCoroutineScope()
    var title by rememberSaveable(key) { mutableStateOf(row.title) }
    var note by rememberSaveable(key) { mutableStateOf(row.userNote) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    NightDialog(
        title = "编辑复盘",
        onDismiss = { if (!saving) onDismiss() },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) {
                Text("取消", color = TextSecondary)
            }
        },
        confirmButton = {
            Button(
                enabled = !saving,
                shape = RoundedCornerShape(12.dp),
                colors = nightPrimaryButtonColors(NazunaViolet),
                onClick = {
                    saving = true
                    failed = false
                    val revised = row.copy(title = title.trim(), userNote = note.trim())
                    scope.launch {
                        try {
                            val changed = when (key) {
                                is ReviewKey.Daily -> dao.updateDailyReviewMeta(key.date, revised.title, revised.userNote)
                                is ReviewKey.Phased -> dao.updatePhasedReviewMeta(key.id, revised.title, revised.userNote)
                            }
                            if (changed == 1) onSaved(revised) else failed = true
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            failed = true
                        } finally {
                            saving = false
                        }
                    }
                },
            ) { Text(if (saving) "保存中…" else "保存") }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(100) },
                label = { Text("标题") },
                placeholder = { Text(row.label) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = nightTextFieldColors(NazunaViolet),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(240) },
                label = { Text("备注") },
                maxLines = 4,
                shape = RoundedCornerShape(12.dp),
                colors = nightTextFieldColors(NazunaViolet),
                modifier = Modifier.fillMaxWidth(),
            )
            if (failed) Text("保存失败，请重试。", color = DangerCrimson, style = MaterialTheme.typography.bodySmall)
        }
    }
}
