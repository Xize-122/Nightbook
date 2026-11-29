package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.DailyReviewEntity
import com.nazuna.nightbook.data.MonthlyStatsEntity
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.Ledger
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.ui.rememberLocalClock
import com.nazuna.nightbook.data.PhasedReviewEntity
import com.nazuna.nightbook.data.TableFileParser
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.ui.NightInk
import com.nazuna.nightbook.ui.NightbookCard
import com.nazuna.nightbook.ui.decodeTaskList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val RECORD_TAB_BILLS = 0
private const val RECORD_TAB_REVIEWS = 1
private const val RECORD_TAB_TIMELINE = 2

@Composable
internal fun RecordsScreen(
    onNotify: (String) -> Unit,
    manualReviewRunning: Boolean,
    onManualReview: (TableFileParser.ParsedTable?) -> Unit,
    reviewTabRequestToken: Int = 0,
    onReviewTabRequestHandled: () -> Unit = {},
    onOpenPhaseReview: () -> Unit = {},
    onOpenScreenshot: (android.net.Uri) -> Unit = {},
) {
    val context = LocalContext.current
    val dao = remember(context) { NightbookDatabase.get(context.applicationContext).dao() }
    val scope = rememberCoroutineScope()
    val clock = rememberLocalClock()
    val zone = clock.zone
    val today = clock.toLocalDate()

    var selectedTab by rememberSaveable { mutableIntStateOf(RECORD_TAB_BILLS) }
    LaunchedEffect(reviewTabRequestToken) {
        if (reviewTabRequestToken > 0) {
            selectedTab = RECORD_TAB_REVIEWS
            onReviewTabRequestHandled()
        }
    }
    val month = YearMonth.from(today)
    val monthStart = remember(month, zone) {
        month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    }
    val monthEnd = remember(month, zone) {
        month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    }
    val transactions by remember(dao, month) {
        dao.observeTransactions(monthStart, monthEnd)
    }.collectAsState(initial = emptyList())

    var editingBill by remember { mutableStateOf<TransactionEntity?>(null) }
    var editingTodo by remember { mutableStateOf<TodoEntity?>(null) }
    var trace by remember { mutableStateOf<ReviewTrace?>(null) }
    var merchantSearch by rememberSaveable { mutableStateOf("") }
    var filterCategory by rememberSaveable { mutableStateOf("") }
    var filterChannel by rememberSaveable { mutableStateOf("") }
    val pending by remember(dao) { dao.observePendingTransactions() }.collectAsState(initial = emptyList())
    val screenshots by remember(dao) { dao.observeScreenshots() }.collectAsState(initial = emptyList())
    var monthlyAggregate by remember(month, zone) { mutableStateOf<MonthlyStatsEntity?>(null) }
    var reviewTableBusy by remember { mutableStateOf(false) }
    var tableImportNote by rememberSaveable { mutableStateOf<String?>(null) }
    var tableImportNoteOpen by rememberSaveable { mutableStateOf(false) }
    val phasedReviews by remember(dao) {
        dao.observePhaseHistory()
    }.collectAsState(initial = emptyList())
    val dailyReviews by remember(dao) { dao.observeReviewHistory() }.collectAsState(initial = emptyList())

    LaunchedEffect(dao, month) {
        monthlyAggregate = withContext(Dispatchers.IO) {
            dao.monthlyStats(month.toString()) ?: run {
                val first = month.atDay(1)
                val next = month.plusMonths(1).atDay(1)
                val reviews = dao.dailyReviewsInRange(first.toString(), next.toString())
                val todos = dao.todosInRange(first.toString(), next.toString())
                val relevant = todos.filter { it.status != "IGNORED" }
                val done = relevant.count { it.status == "DONE" }
                MonthlyStatsEntity(
                    month = month.toString(),
                    totalExpense = 0.0,
                    avgScreenMinutes = if (reviews.isEmpty()) 0 else {
                        (reviews.sumOf { it.screenMinutes }.toDouble() / reviews.size).toInt()
                    },
                    lateNightDays = reviews.count { it.lateNightMinutes > 0 },
                    todoCompletionRate = if (relevant.isEmpty()) 0f else done.toFloat() / relevant.size,
                    updatedAt = System.currentTimeMillis(),
                )
            }
        }
    }

    var selectedEpochDay by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    val selectedReviewDate = remember(selectedEpochDay) { LocalDate.ofEpochDay(selectedEpochDay) }
    val dayStart = selectedReviewDate.atStartOfDay(zone).toInstant().toEpochMilli()
    val dayEnd = selectedReviewDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val timelineTransactions by remember(dao, dayStart, dayEnd) {
        dao.observeTransactions(dayStart, dayEnd)
    }.collectAsState(initial = emptyList())
    val completedTodos by remember(dao, dayStart, dayEnd) {
        dao.observeCompletedTodos(dayStart, dayEnd)
    }.collectAsState(initial = emptyList())
    val windows by remember(dao, selectedReviewDate) {
        dao.observeSummaryWindows(selectedReviewDate.toString())
    }.collectAsState(initial = emptyList())
    val review by remember(dao, selectedEpochDay) {
        dao.observeDailyReview(selectedReviewDate.toString())
    }.collectAsState(initial = null)

    val reviewTablePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null && !reviewTableBusy && !manualReviewRunning) {
            reviewTableBusy = true
            tableImportNote = null
            scope.launch {
                val parsed = runCatching {
                    withContext(Dispatchers.IO) {
                        TableFileParser.parse(context.applicationContext, uri)
                    }
                }
                reviewTableBusy = false
                parsed.onSuccess { table ->
                    val message = context.getString(R.string.records_table_attached, table.sourceName)
                    onNotify(if (table.truncated) "$message 有部分内容未完整纳入。" else message)
                    if (table.truncated) tableImportNote = table.importNotice(message)
                    onManualReview(table)
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                    val message = context.getString(R.string.records_table_failed)
                    tableImportNote = listOfNotNull(message, error.message).joinToString(" ")
                    onNotify(message)
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 132.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "records-header") {
                Text(
                    text = stringResource(R.string.tab_records),
                    color = NightInk.text,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Light,
                        letterSpacing = 2.sp,
                    ),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.records_kicker),
                    color = NightInk.muted,
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.8.sp),
                )
            }

            item(key = "records-tabs") {
                SegmentedTabs(
                    selected = selectedTab,
                    onSelect = { selectedTab = it },
                )
            }

            if (selectedTab == RECORD_TAB_BILLS) {
                item(key = "records-month-stats") {
                    MonthlyStatsCard(
                        month = month,
                        transactions = transactions,
                        aggregate = monthlyAggregate,
                    )
                }
                item(key = "records-month") {
                    MonthOverview(
                        month = month,
                        transactions = transactions,
                    )
                }
                if (pending.isNotEmpty() || screenshots.isNotEmpty()) {
                    item(key = "records-inbox") {
                        NightbookCard {
                            Text("待确认收件箱", color = NightInk.text)
                            Text("支付候选 ${pending.size} 笔 · 截图 ${screenshots.size} 张", color = NightInk.muted)
                        }
                    }
                    items(screenshots, key = { "screenshot-${it.uri}" }) { row ->
                        NightbookCard {
                            Text("截图 · ${Instant.ofEpochMilli(row.capturedAt).atZone(zone).toLocalDateTime()}", color = NightInk.text)
                            Row {
                                TextButton(onClick = { onOpenScreenshot(android.net.Uri.parse(row.uri)) }) { Text("预览并识图") }
                                TextButton(onClick = {
                                    scope.launch { runCatching { dao.setScreenshotState(row.uri, "IGNORED") }
                                        .onFailure { onNotify("无法忽略截图，请重试。") } }
                                }) { Text("忽略") }
                            }
                        }
                    }
                    items(pending, key = { "pending-${it.id}" }) { row ->
                        NightbookCard {
                            Text("${row.merchant} · ${row.channel} · ¥${money(row.amount)}", color = NightInk.text)
                            Row {
                                TextButton(onClick = { editingBill = row }) { Text("核对") }
                                TextButton(onClick = {
                                    scope.launch { runCatching { dao.setTransactionStatus(row.id, "CONFIRMED") }
                                        .onFailure { onNotify("确认失败，请重试。") } }
                                }) { Text("确认") }
                                TextButton(onClick = {
                                    scope.launch { runCatching { dao.setTransactionStatus(row.id, "IGNORED") }
                                        .onFailure { onNotify("操作失败，请重试。") } }
                                }) { Text("忽略") }
                            }
                        }
                    }
                }
                val confirmed = transactions.filter { row ->
                    row.status == "CONFIRMED" && row.merchant.contains(merchantSearch.trim(), ignoreCase = true) &&
                        (filterCategory.isEmpty() || row.category == filterCategory) &&
                        (filterChannel.isEmpty() || row.channel == filterChannel)
                }
                item(key = "records-bill-filters") {
                    NightbookCard {
                        OutlinedTextField(merchantSearch, { merchantSearch = it }, label = { Text("搜索商户") },
                            singleLine = true, modifier = Modifier.fillMaxWidth())
                        BillFilter("类别", transactions.map { it.category }.distinct().sorted(), filterCategory) { filterCategory = it }
                        BillFilter("渠道", transactions.map { it.channel }.distinct().sorted(), filterChannel) { filterChannel = it }
                        val sum = Ledger.totals(confirmed)
                        Text("筛选小计 · 实付 ¥${money(Ledger.yuan(sum.expense))} · 个人承担 ¥${money(Ledger.yuan(sum.personal))}", color = NightInk.text)
                        Text("普通收入 ¥${money(Ledger.yuan(sum.income))} · 核销入账 ¥${money(Ledger.yuan(sum.recovered))}", color = NightInk.muted)
                    }
                }
                item(key = "records-confirmed-title") {
                    Text(
                        text = stringResource(R.string.records_confirmed_title),
                        color = NightInk.text,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    )
                }

                if (confirmed.isEmpty()) {
                    item(key = "records-empty") {
                        EmptyRecordsCard(stringResource(R.string.records_empty))
                    }
                } else {
                    val grouped = confirmed
                        .groupBy { Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate().toString() }
                        .toSortedMap(compareByDescending { it })
                    grouped.forEach { (date, rows) ->
                        item(key = "records-date-$date") {
                            Text(
                                text = formatDayHeader(date),
                                color = NightInk.muted,
                                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.8.sp),
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        items(rows, key = { "record-${it.id}" }) { transaction ->
                            BillRow(
                                transaction = transaction,
                                onClick = { editingBill = transaction },
                            )
                        }
                    }
                }
            } else if (selectedTab == RECORD_TAB_TIMELINE) {
                item(key = "timeline-date") {
                    ReviewDateSelector(selectedReviewDate, selectedReviewDate < today,
                        onPrevious = { selectedEpochDay-- }, onNext = { if (selectedReviewDate < today) selectedEpochDay++ })
                }
                val events = buildList {
                    timelineTransactions.filter { it.status == "CONFIRMED" }.forEach { tx ->
                        add(TimelineItem("bill-${tx.id}", tx.timestamp, "${tx.merchant} · ¥${money(tx.amount)}") { editingBill = tx })
                    }
                    completedTodos.forEach { task ->
                        val time = task.completedAt ?: return@forEach
                        add(TimelineItem("task-${task.id}", time, "完成 · ${task.title}") { editingTodo = task })
                    }
                    windows.forEach { window ->
                        val label = when (window.kind) { "DAILY" -> "全天总结"; "FIXED" -> "固定阶段"; else -> "间隔阶段" }
                        val state = when (window.state) {
                            "SAVED" -> ""
                            "EMPTY" -> " · 无新增来源"
                            "NO_CAPTURE" -> " · 无采集记录"
                            "EXPIRED" -> " · 输入已过期"
                            else -> " · 待重试"
                        }
                        add(TimelineItem("window-${window.id}", window.endMillis, label + state) {
                            scope.launch {
                                val phase = window.reviewId?.let { dao.phasedReview(it) }
                                trace = if (window.kind == "DAILY" && review != null) {
                                    ReviewTrace(label, review!!.summary, review!!.sources, window.startMillis, window.endMillis)
                                } else ReviewTrace(label, phase?.summary ?: state.trim(' ', '·'), phase?.sources,
                                    window.startMillis, window.endMillis)
                            }
                        })
                    }
                    val daily = review
                    if (daily != null && windows.none { it.kind == "DAILY" && it.state == "SAVED" }) {
                        add(TimelineItem("manual-daily", daily.coverageEnd ?: daily.createdAt, "日复盘") {
                            trace = ReviewTrace("日复盘", daily.summary, daily.sources, daily.coverageStart, daily.coverageEnd)
                        })
                    }
                }
                if (events.isEmpty()) item(key = "timeline-empty") { EmptyRecordsCard("这天暂无已记录事件") }
                items(events.sortedBy { it.time }, key = { it.id }) { event ->
                    val at = Instant.ofEpochMilli(event.time).atZone(zone)
                    val stamp = if (at.toLocalDate() > selectedReviewDate && at.toLocalTime() == java.time.LocalTime.MIDNIGHT)
                        "24:00" else at.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))
                    TextButton(onClick = event.open) { Text("$stamp  ${event.label}") }
                }
            } else {
                item(key = "records-review-actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onOpenPhaseReview,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Text(stringResource(R.string.records_phase_entry))
                        }
                        Button(
                            onClick = {
                                if (!manualReviewRunning && !reviewTableBusy) {
                                    reviewTablePicker.launch(
                                        arrayOf(
                                            "text/csv",
                                            "text/tab-separated-values",
                                            "text/plain",
                                            "text/markdown",
                                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                            "application/octet-stream",
                                        ),
                                    )
                                }
                            },
                            enabled = !manualReviewRunning && !reviewTableBusy,
                            modifier = Modifier.weight(1.35f),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Text(
                                text = if (reviewTableBusy) {
                                    stringResource(R.string.records_table_parsing)
                                } else {
                                    stringResource(R.string.records_table_review)
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                item(key = "records-review-run") {
                    TextButton(
                        onClick = { onManualReview(null) },
                        enabled = !manualReviewRunning && !reviewTableBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (manualReviewRunning) {
                                stringResource(R.string.records_review_running)
                            } else {
                                stringResource(R.string.records_review_manual)
                            },
                            color = if (manualReviewRunning) NightInk.muted else NightInk.rose,
                        )
                    }
                }
                if (tableImportNote != null) {
                    item(key = "records-table-import-note") {
                        TextButton(onClick = { tableImportNoteOpen = true }) { Text("查看工作表导入提示") }
                    }
                }

                val history = buildList {
                    dailyReviews.forEach { row ->
                        val label = if (row.reviewType == "BIWEEKLY") "双周复盘" else "日复盘"
                        add(ReviewHistoryEntry("daily-${row.date}", row.coverageEnd ?: row.createdAt,
                            row.date, label, row.toTrace(label)))
                    }
                    phasedReviews.forEach { row ->
                        val start = Instant.ofEpochMilli(row.startMillis).atZone(zone)
                        val end = Instant.ofEpochMilli(row.endMillis).atZone(zone)
                        val day = DateTimeFormatter.ofPattern("M月d日")
                        val hour = DateTimeFormatter.ofPattern("HH:mm")
                        val midnight = end.toLocalTime() == java.time.LocalTime.MIDNIGHT &&
                            end.toLocalDate() == start.toLocalDate().plusDays(1)
                        val periodEnd = when {
                            midnight -> "24:00"
                            start.toLocalDate() == end.toLocalDate() -> end.format(hour)
                            else -> end.format(day) + " " + end.format(hour)
                        }
                        val window = "${start.format(hour)}–$periodEnd"
                        val created = Instant.ofEpochMilli(row.createdAt).atZone(zone)
                        val title = if (row.tableName == null) window else created.format(hour)
                        val label = row.tableName ?: "阶段复盘"
                        val cardDate = if (row.tableName == null) start else created
                        val sortTime = if (row.tableName == null) row.endMillis else row.createdAt
                        add(ReviewHistoryEntry("phase-${row.id}", sortTime, title,
                            "${cardDate.format(day)} · $label", row.toTrace(label)))
                    }
                }.sortedByDescending { it.time }

                if (history.isEmpty()) {
                    item(key = "records-review-empty") {
                        EmptyRecordsCard(stringResource(R.string.records_review_empty))
                    }
                } else {
                    items(history.chunked(2), key = { it.first().id }) { entries ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            entries.forEach { entry ->
                                ReviewHistoryCard(entry, Modifier.weight(1f)) { trace = entry.trace }
                            }
                            if (entries.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

    }

    if (tableImportNoteOpen) {
        AlertDialog(
            onDismissRequest = { tableImportNoteOpen = false },
            title = { Text("工作表导入提示") },
            text = {
                Text(
                    tableImportNote.orEmpty(),
                    modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = { TextButton(onClick = { tableImportNoteOpen = false }) { Text("关闭") } },
        )
    }
    trace?.let { row -> ReviewTraceDialog(dao, row, { trace = null }, { trace = null; editingBill = it }, { trace = null; editingTodo = it }) }
    editingTodo?.let { task -> TodoEditorDialog(task, task.date, task.domain, { editingTodo = null }, onNotify) }
    editingBill?.let { bill ->
        TransactionEditorDialog(
            title = stringResource(R.string.tx_edit_title),
            existing = bill,
            onDismiss = { editingBill = null },
            onNotify = onNotify,
        )
    }
}

private data class ReviewHistoryEntry(
    val id: String, val time: Long, val title: String, val subtitle: String, val trace: ReviewTrace,
)

@Composable
private fun ReviewHistoryCard(entry: ReviewHistoryEntry, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(14.dp), color = NightInk.card) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(entry.title, color = NightInk.text, style = MaterialTheme.typography.labelLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(entry.subtitle, color = NightInk.muted, style = MaterialTheme.typography.labelSmall,
                maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ReviewMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(NightInk.midnight.copy(alpha = 0.42f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(label, color = NightInk.muted, style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(3.dp))
        Text(value, color = NightInk.text, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
    }
}

private fun DailyReviewEntity.toTrace(label: String): ReviewTrace = ReviewTrace(
    "$label · $date", summary, sources, coverageStart, coverageEnd, reasoningContent,
    metrics = "支出 ¥${money(totalExpense)} · 亮屏 $screenMinutes 分钟 · 解锁 $unlockCount 次\n" +
        "首次亮屏 ${firstWakeTime.ifBlank { "—" }} · 凌晨亮屏 $lateNightMinutes 分钟",
)

private fun PhasedReviewEntity.toTrace(label: String): ReviewTrace = ReviewTrace(
    label, summary, sources, startMillis, endMillis, reasoningContent,
    taskGroups = listOf(
        (if (tableName == null) "立刻处理" else "当日待办") to decodeTaskList(immediateTasks),
        (if (tableName == null) "稍后跟进" else "其他待办") to decodeTaskList(laterTasks),
        "仅供参考" to decodeTaskList(infoOnly),
    ),
)

@Composable
private fun SegmentedTabs(selected: Int, onSelect: (Int) -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(NightInk.card.copy(alpha = 0.8f))
            .padding(4.dp),
    ) {
        RecordTab(
            label = stringResource(R.string.records_tab_bills),
            selected = selected == RECORD_TAB_BILLS,
            onClick = { onSelect(RECORD_TAB_BILLS) },
            modifier = Modifier.weight(1f),
        )
        RecordTab(
            label = "时间线",
            selected = selected == RECORD_TAB_TIMELINE,
            onClick = { onSelect(RECORD_TAB_TIMELINE) },
            modifier = Modifier.weight(1f),
        )
        RecordTab(
            label = stringResource(R.string.records_tab_reviews),
            selected = selected == RECORD_TAB_REVIEWS,
            onClick = { onSelect(RECORD_TAB_REVIEWS) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun RecordTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) NightInk.rose.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) NightInk.rose else NightInk.muted,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            ),
        )
    }
}

@Composable
private fun MonthlyStatsCard(
    month: YearMonth,
    transactions: List<TransactionEntity>,
    aggregate: MonthlyStatsEntity?,
) {
    val liveExpense = Ledger.yuan(Ledger.totals(transactions).expense)
    val completion = aggregate?.todoCompletionRate ?: 0f
    NightbookCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.records_monthly_stats),
                    color = NightInk.text,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                )
                Text(
                    text = stringResource(R.string.records_monthly_stats_hint, month.monthValue),
                    color = NightInk.muted,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            Text(
                text = "¥" + money(liveExpense),
                color = NightInk.rose,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Light),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReviewMetric(
                label = stringResource(R.string.records_metric_late_days),
                value = (aggregate?.lateNightDays ?: 0).toString(),
                modifier = Modifier.weight(1f),
            )
            ReviewMetric(
                label = stringResource(R.string.records_metric_avg_screen),
                value = stringResource(
                    R.string.home_minutes_format,
                    aggregate?.avgScreenMinutes ?: 0,
                ),
                modifier = Modifier.weight(1f),
            )
            ReviewMetric(
                label = stringResource(R.string.records_metric_completion),
                value = "${(completion.coerceIn(0f, 1f) * 100).toInt()}%",
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.records_monthly_live_hint),
            color = NightInk.muted,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
private fun MonthOverview(month: YearMonth, transactions: List<TransactionEntity>) {
    val confirmed = transactions.filter { it.status == "CONFIRMED" }
    val totals = Ledger.totals(confirmed)
    val expense = Ledger.yuan(totals.expense)
    val income = Ledger.yuan(totals.income)
    NightbookCard {
        Text(
            text = stringResource(
                R.string.records_month_label,
                month.year,
                month.monthValue,
            ),
            color = NightInk.muted,
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.8.sp),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.records_month_expense),
            color = NightInk.muted,
            style = MaterialTheme.typography.labelSmall,
        )
        Text(
            text = "¥" + money(expense),
            color = NightInk.rose,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Light),
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Text(
                text = stringResource(R.string.records_month_income) + "  ¥" + money(income),
                color = NightInk.healthy,
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = stringResource(R.string.records_confirmed_count, confirmed.size),
                color = NightInk.muted,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun BillRow(transaction: TransactionEntity, onClick: () -> Unit) {
    val income = transaction.type == "INCOME"
    val accent = if (income) NightInk.work else NightInk.rose
    val shape = RoundedCornerShape(20.dp)
    Surface(
        color = NightInk.card.copy(alpha = 0.78f),
        shape = shape,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 15.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(accent, CircleShape),
            )
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = transaction.merchant.ifBlank { stringResource(R.string.unknown_merchant) },
                    color = NightInk.text,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "${transaction.category} · " +
                        Instant.ofEpochMilli(transaction.timestamp)
                            .atZone(ZoneId.systemDefault())
                            .format(DateTimeFormatter.ofPattern("HH:mm", Locale.SIMPLIFIED_CHINESE)) +
                        " · ${transaction.channel}",
                    color = NightInk.muted,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = (if (income) "+" else "-") + "¥" + money(transaction.amount),
                color = accent,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
            )
        }
    }
}

@Composable
private fun EmptyRecordsCard(text: String) {
    NightbookCard {
        Text(
            text = text,
            color = NightInk.muted,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun ReviewDateSelector(
    date: LocalDate,
    canGoNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(NightInk.card.copy(alpha = 0.78f))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onPrevious) {
            Text("‹", color = NightInk.text, style = MaterialTheme.typography.headlineSmall)
        }
        Text(
            text = date.format(DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE", Locale.SIMPLIFIED_CHINESE)),
            color = NightInk.text,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        TextButton(onClick = onNext, enabled = canGoNext) {
            Text(
                "›",
                color = if (canGoNext) NightInk.text else NightInk.muted.copy(alpha = 0.4f),
                style = MaterialTheme.typography.headlineSmall,
            )
        }
    }
}

private fun money(value: Double): String {
    val safe = if (value.isFinite() && value >= 0.0) value else 0.0
    return String.format(Locale.US, "%.2f", safe)
}

private fun formatDayHeader(isoDate: String): String = try {
    LocalDate.parse(isoDate).format(
        DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.SIMPLIFIED_CHINESE),
    )
} catch (_: Exception) {
    isoDate
}
