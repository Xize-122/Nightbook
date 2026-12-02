package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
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
import com.nazuna.nightbook.data.MonthlyStatsEntity
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.Ledger
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.ui.rememberLocalClock
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.data.displayTitle
import com.nazuna.nightbook.ui.NightInk
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.MintStatus
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.NightTabs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val RECORD_TAB_BILLS = 0

@Composable
internal fun RecordsScreen(
    onNotify: (String) -> Unit,
    inboxRequest: Int = 0,
    onInboxRequestHandled: () -> Unit = {},
    onOpenScreenshot: (android.net.Uri) -> Unit = {},
) {
    val context = LocalContext.current
    val dao = remember(context) { NightbookDatabase.get(context.applicationContext).dao() }
    val scope = rememberCoroutineScope()
    val clock = rememberLocalClock()
    val zone = clock.zone
    val today = clock.toLocalDate()

    var selectedTab by rememberSaveable { mutableIntStateOf(RECORD_TAB_BILLS) }
    val listState = rememberLazyListState()
    LaunchedEffect(inboxRequest) {
        if (inboxRequest > 0) {
            selectedTab = RECORD_TAB_BILLS
            listState.scrollToItem(0)
            onInboxRequestHandled()
        }
    }
    val currentMonth = YearMonth.from(today)
    var monthOffset by rememberSaveable { mutableIntStateOf(0) }
    val month = currentMonth.plusMonths(monthOffset.toLong())
    val monthStart = remember(month, zone) {
        month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    }
    val monthEnd = remember(month, zone) {
        month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    }
    val transactions by remember(dao, monthStart, monthEnd) {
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
    LaunchedEffect(dao, month, zone) {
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

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "records-tabs") {
                NightTabs(listOf("月度账本", "时间线"), selectedTab, { selectedTab = it }, accent = BeerGold)
            }

            if (selectedTab == RECORD_TAB_BILLS) {
                item(key = "records-inbox") {
                    NightCard(Modifier.fillMaxWidth()) {
                        NightSectionHeader(
                            title = "待确认收件箱",
                            subtitle = if (pending.isEmpty() && screenshots.isEmpty()) "暂无待确认项"
                            else "支付候选 ${pending.size} 笔 · 截图 ${screenshots.size} 张",
                        )
                    }
                }
                if (pending.isNotEmpty() || screenshots.isNotEmpty()) {
                    items(screenshots, key = { "screenshot-${it.uri}" }) { row ->
                        NightCard {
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
                        NightCard {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                BillDescription(row, Modifier.weight(1f))
                                Text("¥${money(row.amount)}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                    color = NightInk.text)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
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
                item(key = "records-month") {
                    MonthOverview(
                        month = month,
                        transactions = transactions,
                        canGoNext = month < currentMonth,
                        onPrevious = { monthOffset-- },
                        onNext = { monthOffset++ },
                    )
                }
                item(key = "records-month-stats") {
                    MonthlyStatsCard(
                        month = month,
                        transactions = transactions,
                        aggregate = monthlyAggregate,
                    )
                }
                val confirmed = transactions.filter { row ->
                    row.status == "CONFIRMED" && row.merchant.contains(merchantSearch.trim(), ignoreCase = true) &&
                        (filterCategory.isEmpty() || row.category == filterCategory) &&
                        (filterChannel.isEmpty() || row.channel == filterChannel)
                }
                item(key = "records-bill-filters") {
                    NightCard {
                        OutlinedTextField(merchantSearch, { merchantSearch = it }, label = { Text("搜索商户") },
                            singleLine = true, modifier = Modifier.fillMaxWidth())
                        BillFilter("类别", transactions.map { it.category }.distinct().sorted(), filterCategory) { filterCategory = it }
                        BillFilter("渠道", transactions.map { it.channel }.distinct().sorted(), filterChannel) { filterChannel = it }
                        val sum = Ledger.totals(confirmed)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            ReviewMetric("筛选实付", "¥${money(Ledger.yuan(sum.expense))}", Modifier.weight(1f))
                            ReviewMetric("个人承担", "¥${money(Ledger.yuan(sum.personal))}", Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            ReviewMetric("普通收入", "¥${money(Ledger.yuan(sum.income))}", Modifier.weight(1f))
                            ReviewMetric("核销入账", "¥${money(Ledger.yuan(sum.recovered))}", Modifier.weight(1f))
                        }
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
            } else {
                item(key = "timeline-date") {
                    ReviewDateSelector(selectedReviewDate, selectedReviewDate < today,
                        onPrevious = { selectedEpochDay-- }, onNext = { if (selectedReviewDate < today) selectedEpochDay++ })
                }
                val events = buildList {
                    timelineTransactions.filter { it.status == "CONFIRMED" }.forEach { tx ->
                        add(TimelineItem("bill-${tx.id}", tx.timestamp, "${tx.displayTitle()} · ¥${money(tx.amount)}") { editingBill = tx })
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
                            "FAILED_STOPPED" -> " · 失败，已停止重试"
                            "EXPIRED" -> " · 输入已过期"
                            else -> " · 待重试"
                        }
                        add(TimelineItem("window-${window.id}", window.endMillis, label + state) {
                            scope.launch {
                                val phase = window.reviewId?.let { dao.phasedReview(it) }
                                trace = (if (window.kind == "DAILY") review?.toTrace() else phase?.toTrace())
                                    ?: ReviewTrace(label,
                                        if (window.state == "SAVED") "该窗口的复盘已删除。" else state.trim(' ', '·'),
                                        null, window.startMillis, window.endMillis)
                            }
                        })
                    }
                    val daily = review
                    if (daily != null && windows.none { it.kind == "DAILY" && it.state == "SAVED" }) {
                        add(TimelineItem("manual-daily", daily.coverageEnd ?: daily.createdAt, "日复盘") {
                            trace = daily.toTrace()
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
            }
        }
    }

    trace?.let { row ->
        ReviewTraceDialog(dao, row, { trace = null },
            { trace = null; editingBill = it }, { trace = null; editingTodo = it }, onNotify)
    }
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

@Composable
private fun ReviewMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(NightInk.midnight.copy(alpha = 0.42f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Text(label, color = NightInk.muted, style = MaterialTheme.typography.labelSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(3.dp))
        Text(value, color = NightInk.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"))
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
    NightCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.records_monthly_stats),
                    color = NightInk.text,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.records_monthly_stats_hint, month.monthValue),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = NightInk.muted,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            Text(
                text = "¥" + money(liveExpense),
                color = NightInk.rose,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Light, fontFeatureSettings = "tnum"),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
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
private fun MonthOverview(
    month: YearMonth,
    transactions: List<TransactionEntity>,
    canGoNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val confirmed = transactions.filter { it.status == "CONFIRMED" }
    val totals = Ledger.totals(confirmed)
    NightCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onPrevious) { Text("‹", style = MaterialTheme.typography.headlineSmall) }
            Text(
                text = stringResource(R.string.records_month_label, month.year, month.monthValue),
                color = NightInk.text,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onNext, enabled = canGoNext) { Text("›", style = MaterialTheme.typography.headlineSmall) }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ReviewMetric("总支出", "¥${money(Ledger.yuan(totals.expense))}", Modifier.weight(1f))
            ReviewMetric("净支出", "¥${money(Ledger.yuan(totals.expense - totals.recovered))}", Modifier.weight(1f))
            ReviewMetric("已确认笔数", confirmed.size.toString(), Modifier.weight(1f))
        }
    }
}

@Composable
private fun BillDescription(transaction: TransactionEntity, modifier: Modifier) {
    Column(modifier) {
        Text(
            text = transaction.displayTitle().ifBlank { stringResource(R.string.unknown_merchant) },
            color = NightInk.text,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = "${transaction.merchant} · ${transaction.category} · ${transaction.channel}",
            color = NightInk.muted,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BillRow(transaction: TransactionEntity, onClick: () -> Unit) {
    val income = transaction.type == "INCOME"
    val accent = if (income) MintStatus else BeerGold
    NightCard(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(accent, CircleShape),
            )
            Spacer(Modifier.width(11.dp))
            BillDescription(transaction, Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Text(
                text = (if (income) "+" else "-") + "¥" + money(transaction.amount),
                color = accent,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
            )
        }
    }
}

@Composable
private fun EmptyRecordsCard(text: String) {
    NightCard {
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
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onPrevious) {
            Text("‹", color = NightInk.text, style = MaterialTheme.typography.headlineSmall)
        }
        Text(
            text = date.format(DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE", Locale.SIMPLIFIED_CHINESE)),
            color = NightInk.text,
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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
