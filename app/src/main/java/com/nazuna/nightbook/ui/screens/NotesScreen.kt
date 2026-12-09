package com.nazuna.nightbook.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.DailyReviewEntity
import com.nazuna.nightbook.data.NightbookDao
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.ReviewMode
import com.nazuna.nightbook.data.TableFileParser
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.NightCounter
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.MintStatus
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NeonSkylineCard
import com.nazuna.nightbook.review.cleanReviewBody
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.NightTabs
import com.nazuna.nightbook.ui.SurfaceElevated
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.VendingCyan
import com.nazuna.nightbook.ui.rememberLocalClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun NotesScreen(
    manualReviewRunning: Boolean,
    onManualReview: (TableFileParser.ParsedTable?) -> Unit,
    onOpenPhaseReview: () -> Unit,
    onNotify: (String) -> Unit,
    reviewRequest: Int = 0,
    onReviewRequestHandled: () -> Unit = {},
) {
    val context = LocalContext.current
    val dao = remember(context) { NightbookDatabase.get(context.applicationContext).dao() }
    val pages = rememberSaveableStateHolder()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(reviewRequest) {
        if (reviewRequest > 0) {
            selected = 0
            onReviewRequestHandled()
        }
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp)) {
            NightTabs(listOf("复盘历史", "日历待办"), selected, { selected = it })
        }
        pages.SaveableStateProvider(selected) {
            if (selected == 0) {
                ReviewHistory(dao, manualReviewRunning, onManualReview, onOpenPhaseReview, onNotify)
            } else {
                TodoCalendar(dao, onNotify)
            }
        }
    }
}

private val historyModes = listOf(null, ReviewMode.WORKBOOK, ReviewMode.PHASED, ReviewMode.DAILY)
private val historyDateFormat = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.ROOT)
private val calendarDateFormat = DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.SIMPLIFIED_CHINESE)

private fun ReviewMode?.label(): String = when (this) {
    null -> "全部"
    ReviewMode.WORKBOOK -> "工作表"
    ReviewMode.PHASED -> "阶段"
    ReviewMode.DAILY -> "全天"
}

private fun ReviewMode.accent(): Color = when (this) {
    ReviewMode.WORKBOOK -> BeerGold
    ReviewMode.PHASED -> NazunaViolet
    ReviewMode.DAILY -> NeonRose
}

private data class ReviewHistoryItem(val id: String, val time: Long, val mode: ReviewMode, val trace: ReviewTrace)

@Composable
private fun ReviewHistory(
    dao: NightbookDao,
    manualReviewRunning: Boolean,
    onManualReview: (TableFileParser.ParsedTable?) -> Unit,
    onOpenPhaseReview: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) { AppPrefs(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val clock = rememberLocalClock()
    val zone = clock.zone
    val today = clock.toLocalDate()
    val recent30Daily by remember(dao) { dao.observeRecentDailyReviews(30) }.collectAsState(initial = emptyList())
    var nightAnchor by remember { mutableStateOf<LocalDate?>(null) }
    LaunchedEffect(dao, prefs.covenantStartDate) {
        nightAnchor = withContext(Dispatchers.IO) { LlmReviewClient.resolveNightAnchor(prefs, dao, zone) }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedMode by rememberSaveable { mutableIntStateOf(0) }
    val mode = historyModes[selectedMode]
    val phrase = query.trim()
    val daily by remember(dao, phrase, mode) {
        if (mode == null || mode == ReviewMode.DAILY) dao.observeFilteredDailyReviews(phrase, Int.MAX_VALUE)
        else flowOf(emptyList<DailyReviewEntity>())
    }.collectAsState(initial = emptyList())
    val phased by remember(dao, phrase, mode) {
        dao.observeFilteredPhasedReviews(mode?.name ?: "ALL", phrase, Int.MAX_VALUE)
    }.collectAsState(initial = emptyList())
    val history = remember(daily, phased, mode) {
        buildList {
            if (mode == null || mode == ReviewMode.DAILY) {
                daily.forEach { row ->
                    add(ReviewHistoryItem("day-${row.date}", row.coverageEnd ?: row.createdAt, ReviewMode.DAILY, row.toTrace()))
                }
            }
            phased.forEach { row ->
                val kind = ReviewMode.entries.find { it.name == row.reviewMode } ?: ReviewMode.PHASED
                if (mode == null || mode == kind) {
                    val time = if (kind == ReviewMode.WORKBOOK) row.createdAt else row.endMillis
                    add(ReviewHistoryItem("phase-${row.id}", time, kind, row.toTrace()))
                }
            }
        }.sortedWith(compareByDescending<ReviewHistoryItem> { it.time }.thenByDescending { it.id })
    }

    var viewing by remember { mutableStateOf<ReviewTrace?>(null) }
    var editing by remember { mutableStateOf<ReviewTrace?>(null) }
    var deleting by remember { mutableStateOf<ReviewTrace?>(null) }
    var linkedBill by remember { mutableStateOf<TransactionEntity?>(null) }
    var linkedTodo by remember { mutableStateOf<TodoEntity?>(null) }
    var parsingTable by remember { mutableStateOf(false) }
    var importNotice by rememberSaveable { mutableStateOf<String?>(null) }
    var importNoticeOpen by rememberSaveable { mutableStateOf(false) }
    val workbookPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !parsingTable && !manualReviewRunning) {
            parsingTable = true
            importNotice = null
            scope.launch {
                try {
                    val table = withContext(Dispatchers.IO) { TableFileParser.parse(context.applicationContext, uri) }
                    if (table.truncated) importNotice = table.importNotice("已读取 ${table.sourceName}。")
                    onManualReview(table)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    importNotice = error.message ?: "无法读取工作表。"
                    importNoticeOpen = true
                } finally {
                    parsingTable = false
                }
            }
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(156.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "review-skyline", span = { GridItemSpan(maxLineSpan) }) {
            NeonSkylineCard(
                reviews = recent30Daily,
                today = today,
                anchorDate = nightAnchor,
                onOpenReview = { viewing = it.toTrace() },
            )
        }
        item(key = "review-actions", span = { GridItemSpan(maxLineSpan) }) {
            NightCard(Modifier.fillMaxWidth(), accentStrip = NazunaViolet) {
                NightSectionHeader("生成复盘", kicker = "MIDNIGHT JOURNAL", accent = NazunaViolet)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onOpenPhaseReview, modifier = Modifier.weight(1f)) { Text("阶段") }
                    OutlinedButton(
                        onClick = { onManualReview(null) },
                        enabled = !manualReviewRunning && !parsingTable, modifier = Modifier.weight(1f),
                    ) { Text("全天") }
                    OutlinedButton(
                        onClick = {
                            workbookPicker.launch(arrayOf(
                                "text/csv", "text/tab-separated-values", "text/plain", "text/markdown",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/octet-stream",
                            ))
                        },
                        enabled = !manualReviewRunning && !parsingTable, modifier = Modifier.weight(1.1f),
                    ) { Text("工作表", color = if (manualReviewRunning || parsingTable) TextSecondary else BeerGold) }
                }
                if (parsingTable || manualReviewRunning) {
                    Text(if (parsingTable) "正在读取工作表…" else "正在生成复盘…",
                        color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                if (importNotice != null) {
                    TextButton(onClick = { importNoticeOpen = true }) { Text("查看工作表导入提示") }
                }
            }
        }
        item(key = "review-filters", span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    query, { query = it.take(120) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("搜索复盘") }, placeholder = { Text("标题、备注或正文") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    historyModes.forEachIndexed { index, filter ->
                        FilterChip(index == selectedMode, { selectedMode = index }, { Text(filter.label()) })
                    }
                }
            }
        }
        if (history.isEmpty()) {
            item(key = "empty-history", span = { GridItemSpan(maxLineSpan) }) {
                NightCard(Modifier.fillMaxWidth()) {
                    Text(if (phrase.isEmpty() && mode == null) "暂无复盘记录" else "没有符合条件的复盘",
                        color = TextSecondary)
                }
            }
        }
        items(history, key = { it.id }) { entry ->
            ReviewHistoryCard(entry, zone, onOpen = { viewing = entry.trace },
                onEdit = { editing = entry.trace }, onDelete = { deleting = entry.trace })
        }
    }

    viewing?.let { row ->
        ReviewTraceDialog(
            dao, row, close = { viewing = null },
            openBill = { viewing = null; linkedBill = it },
            openTodo = { viewing = null; linkedTodo = it },
            onNotify = onNotify,
        )
    }
    editing?.let { row ->
        ReviewMetaDialog(dao, row, onDismiss = { editing = null }) {
            editing = null
            onNotify("复盘已更新。")
        }
    }
    deleting?.let { row ->
        ReviewDeleteDialog(dao, row, onDismiss = { deleting = null }) {
            deleting = null
            onNotify("复盘已删除。")
        }
    }
    linkedBill?.let { TransactionEditorDialog("关联账单", it, { linkedBill = null }, onNotify) }
    linkedTodo?.let { TodoEditorDialog(it, it.date, it.domain, { linkedTodo = null }, onNotify) }
    if (importNoticeOpen) {
        AlertDialog(
            onDismissRequest = { importNoticeOpen = false },
            containerColor = SurfaceElevated,
            title = { Text("工作表导入提示") },
            text = { Text(importNotice.orEmpty(), modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { importNoticeOpen = false }) { Text("关闭") } },
        )
    }
}

@Composable
private fun ReviewHistoryCard(
    entry: ReviewHistoryItem, zone: ZoneId, onOpen: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit,
) {
    NightCard(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        accentStrip = entry.mode.accent(),
        contentPadding = PaddingValues(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                val badgeText = entry.trace.nightNumber?.let { NightCounter.formatEpisode(it) } ?: entry.mode.label()
                NightBadge(badgeText, accent = entry.mode.accent())
                if (entry.trace.confirmedAt != null) {
                    NightBadge("已确认", accent = com.nazuna.nightbook.ui.MintStatus)
                } else {
                    NightBadge("待确认", accent = BeerGold)
                }
            }
            Text(entry.trace.displayTitle, color = TextPrimary, style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(Instant.ofEpochMilli(entry.time).atZone(zone).format(historyDateFormat), color = TextSecondary,
                style = MaterialTheme.typography.labelSmall)
            if (entry.trace.bloodFlavor.isNotBlank()) {
                Text("血味 · ${entry.trace.bloodFlavor}", color = NeonRose, style = MaterialTheme.typography.labelSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val subtitle = cleanReviewBody(entry.trace.nextPreview.ifBlank { entry.trace.userNote.ifBlank { entry.trace.tableName.orEmpty() } })
            if (subtitle.isNotBlank()) {
                Text(
                    text = if (entry.trace.nextPreview.isNotBlank()) "预告 · $subtitle" else subtitle,
                    color = if (entry.trace.nextPreview.isNotBlank()) VendingCyan else TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            ReviewActionButtons(onEdit, onDelete)
        }
    }
}

@Composable
private fun TodoCalendar(dao: NightbookDao, onNotify: (String) -> Unit) {
    val today = rememberLocalClock().toLocalDate()
    val scope = rememberCoroutineScope()
    var selected by rememberSaveable { mutableStateOf(today.toString()) }
    val date = todoDateOr(selected, today)
    val allRows by remember(dao, selected) { dao.observeTodosByDate(selected) }.collectAsState(initial = emptyList())
    val rows = allRows.filter { it.date == selected && it.status != "IGNORED" }
    val pending = rows.filter { it.status == "PENDING" }
    val confirmed = rows.filter { it.status != "PENDING" }
    val roots = confirmed.filter { row -> row.parentId == null || confirmed.none { it.id == row.parentId } }
    var calendarOpen by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<TodoEntity?>(null) }
    var breakingDown by remember { mutableStateOf<TodoEntity?>(null) }

    fun toggle(row: TodoEntity, done: Boolean) {
        scope.launch {
            try {
                dao.setTodoStatus(row.id, if (done) "DONE" else "ACTIVE")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                onNotify("更新待办失败，请重试。")
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "todo-date") {
            NightCard(Modifier.fillMaxWidth()) {
                NightSectionHeader(date.format(calendarDateFormat), subtitle = date.toString(),
                    trailing = { NightBadge("${confirmed.count { it.status == "DONE" }} / ${confirmed.size} 完成", accent = MintStatus) })
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { selected = date.minusDays(1).toString() }) { Text("前一天") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { calendarOpen = true }) { Text("选日期") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { selected = date.plusDays(1).toString() }) { Text("后一天") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { selected = today.toString() }, modifier = Modifier.weight(1f)) { Text("回到今天") }
                    Button(onClick = { adding = true }, modifier = Modifier.weight(1.3f)) { Text("新增待办") }
                }
            }
        }
        if (rows.isEmpty()) item(key = "no-todos") {
            NightCard(Modifier.fillMaxWidth()) { Text("这天还没有待办", color = TextSecondary) }
        }
        items(roots, key = { "todo-${it.id}" }) { task ->
            val children = confirmed.filter { it.parentId == task.id }
            var expanded by rememberSaveable(task.id) { mutableStateOf(false) }
            TaskRow(task, { toggle(task, it) }, onNotify, onEdit = { editing = task },
                onBreakdown = { breakingDown = task })
            if (children.isNotEmpty()) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text("${if (expanded) "收起" else "展开"}步骤 ${children.count { it.status == "DONE" }}/${children.size}")
                }
                if (expanded) {
                    Column(Modifier.padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        children.forEach { child -> key(child.id) {
                            TaskRow(child, { toggle(child, it) }, onNotify, onEdit = { editing = child })
                        } }
                    }
                }
            }
        }
        if (pending.isNotEmpty()) item(key = "todo-pending-heading") {
            NightSectionHeader("待确认建议")
        }
        items(pending, key = { "draft-${it.id}" }) { todo ->
            PendingTodoCard(todo, today, dao, onEdit = { editing = todo }, onNotify = onNotify)
        }
    }
    if (calendarOpen) NightDatePicker(date, onDismiss = { calendarOpen = false }) {
        selected = it.toString()
        calendarOpen = false
    }
    if (adding) TodoEditorDialog(null, selected, "WORK", { adding = false }, onNotify)
    editing?.let { TodoEditorDialog(it, it.date, it.domain, { editing = null }, onNotify) }
    breakingDown?.let { TaskBreakdownDialog(it, { breakingDown = null }, onNotify) }
}
