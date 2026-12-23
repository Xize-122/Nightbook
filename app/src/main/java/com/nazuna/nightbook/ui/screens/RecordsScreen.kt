package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.Ledger
import com.nazuna.nightbook.data.MonthlyStatsEntity
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.data.displayTitle
import com.nazuna.nightbook.review.EmotionalSpendingInsight
import com.nazuna.nightbook.review.NightLedgerInsights
import com.nazuna.nightbook.review.OverdueReceivableSummary
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.BgNightDeep
import com.nazuna.nightbook.ui.BorderSubtle
import com.nazuna.nightbook.ui.MintStatus
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.NightTabs
import com.nazuna.nightbook.ui.TextMuted
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.VendingCyan
import com.nazuna.nightbook.ui.components.NightDivider
import com.nazuna.nightbook.ui.components.NightEmptyState
import com.nazuna.nightbook.ui.components.ScrapbookSectionBox
import com.nazuna.nightbook.ui.rememberLocalClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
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
    val prefs = remember(context) { AppPrefs(context.applicationContext) }
    val dao = remember(context) { NightbookDatabase.get(context.applicationContext).dao() }
    val scope = rememberCoroutineScope()
    val clock = rememberLocalClock()
    val zone = clock.zone
    val today = clock.toLocalDate()
    var beerUnitMode by remember { mutableStateOf(prefs.beerUnitMode) }
    val beerPrice = prefs.beerCanPriceYuan
    var emotionalInsight by remember { mutableStateOf<EmotionalSpendingInsight?>(null) }
    var overdueSummary by remember { mutableStateOf<OverdueReceivableSummary?>(null) }

    LaunchedEffect(dao, today, beerPrice) {
        val nowMillis = System.currentTimeMillis()
        val since28d = today.minusDays(28).atStartOfDay(zone).toInstant().toEpochMilli()
        val since90d = today.minusDays(90).atStartOfDay(zone).toInstant().toEpochMilli()
        withContext(Dispatchers.IO) {
            val recentNotifs = dao.notifLogsSince(since28d)
            val recentTxs = dao.confirmedTransactionsSince(since28d)
            val olderTxs = dao.confirmedTransactionsSince(since90d)
            emotionalInsight = NightLedgerInsights.detectEmotionalSpending(recentNotifs, recentTxs, zone)
            overdueSummary = NightLedgerInsights.overdueReceivables(olderTxs, nowMillis, beerPrice)
        }
    }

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

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "records-tabs") {
                NightTabs(listOf("月度账本", "时间线"), selectedTab, { selectedTab = it }, accent = BeerGold)
            }

            if (selectedTab == RECORD_TAB_BILLS) {
                // Box 1: Isolated Pending Inbox Box
                if (pending.isNotEmpty() || screenshots.isNotEmpty()) {
                    item(key = "records-inbox-box") {
                        ScrapbookSectionBox(
                            title = "待确认收件箱",
                            subtitle = "支付候选 ${pending.size} 笔 · 截图 ${screenshots.size} 张",
                            accent = NeonRose,
                            washiTape = NeonRose,
                            modifier = Modifier.padding(top = 4.dp),
                            trailing = {
                                NightBadge("${pending.size + screenshots.size}", accent = NeonRose, filled = true)
                            },
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                screenshots.forEach { row ->
                                    key("screenshot-${row.uri}") {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = BgNightDeep.copy(alpha = 0.85f),
                                            border = BorderStroke(0.9.dp, BorderSubtle),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(Modifier.padding(11.dp)) {
                                                Text(
                                                    text = "待识图截图 · ${formatShortDateTime(row.capturedAt)}",
                                                    color = TextPrimary,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                )
                                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    TextButton(
                                                        onClick = { onOpenScreenshot(android.net.Uri.parse(row.uri)) },
                                                        contentPadding = PaddingValues(horizontal = 6.dp),
                                                    ) { Text("预览并识图", color = VendingCyan) }
                                                    TextButton(
                                                        onClick = {
                                                            scope.launch {
                                                                runCatching { dao.setScreenshotState(row.uri, "IGNORED") }
                                                                    .onFailure { onNotify("无法忽略截图，请重试。") }
                                                            }
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 6.dp),
                                                    ) { Text("忽略", color = TextMuted) }
                                                }
                                            }
                                        }
                                    }
                                }
                                pending.forEach { row ->
                                    key("pending-${row.id}") {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = BgNightDeep.copy(alpha = 0.85f),
                                            border = BorderStroke(0.9.dp, BorderSubtle),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(Modifier.padding(11.dp)) {
                                                Text(
                                                    text = "${row.merchant} · ${row.channel} · ¥${formatRecordMoney(row.amount)}",
                                                    color = TextPrimary,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                )
                                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    TextButton(
                                                        onClick = { editingBill = row },
                                                        contentPadding = PaddingValues(horizontal = 6.dp),
                                                    ) { Text("核对", color = TextSecondary) }
                                                    TextButton(
                                                        onClick = {
                                                            scope.launch {
                                                                runCatching { dao.setTransactionStatus(row.id, "CONFIRMED") }
                                                                    .onFailure { onNotify("确认失败，请重试。") }
                                                            }
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 6.dp),
                                                    ) { Text("确认", color = MintStatus) }
                                                    TextButton(
                                                        onClick = {
                                                            scope.launch {
                                                                runCatching { dao.setTransactionStatus(row.id, "IGNORED") }
                                                                    .onFailure { onNotify("操作失败，请重试。") }
                                                            }
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 6.dp),
                                                    ) { Text("忽略", color = TextMuted) }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Box 2: Warm Cream Paper Monthly Receipt Stub
                item(key = "records-month") {
                    MonthOverview(
                        month = month,
                        transactions = transactions,
                        zone = zone,
                        beerUnitMode = beerUnitMode,
                        beerCanPrice = beerPrice,
                        onToggleBeerUnit = {
                            beerUnitMode = !beerUnitMode
                            prefs.beerUnitMode = beerUnitMode
                        },
                        overdue = overdueSummary,
                        canGoNext = month < currentMonth,
                        onPrevious = { monthOffset-- },
                        onNext = { if (month < currentMonth) monthOffset++ },
                    )
                }

                emotionalInsight?.let { insight ->
                    item(key = "records-emotional-insight") {
                        NightCard(Modifier.fillMaxWidth(), accentStrip = NeonRose) {
                            NightSectionHeader("跨周消费察觉", accent = NeonRose)
                            Spacer(Modifier.height(6.dp))
                            Text(insight.headline, color = TextPrimary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                // Box 3: Monthly Night Stats
                item(key = "records-month-stats") {
                    MonthlyStatsCard(
                        month = month,
                        transactions = transactions,
                        aggregate = monthlyAggregate,
                    )
                }

                val confirmed = transactions.filter { row ->
                    row.status == "CONFIRMED" &&
                        (row.merchant.contains(merchantSearch.trim(), ignoreCase = true) ||
                            row.itemTitle.contains(merchantSearch.trim(), ignoreCase = true)) &&
                        (filterCategory.isEmpty() || row.category == filterCategory) &&
                        (filterChannel.isEmpty() || row.channel == filterChannel)
                }

                // Box 4: Search & Filter Box
                item(key = "records-bill-filters") {
                    RecordsFilterCard(
                        merchantSearch = merchantSearch,
                        onMerchantSearchChange = { merchantSearch = it },
                        categories = transactions.map { it.category }.distinct().sorted(),
                        filterCategory = filterCategory,
                        onFilterCategory = { filterCategory = it },
                        channels = transactions.map { it.channel }.distinct().sorted(),
                        filterChannel = filterChannel,
                        onFilterChannel = { filterChannel = it },
                        confirmed = confirmed,
                    )
                }

                // Box 5+: Daily Isolated Bill Boxes (1 clean box per date!)
                if (confirmed.isEmpty()) {
                    item(key = "records-empty") {
                        NightEmptyState(
                            title = stringResource(R.string.records_empty),
                            subtitle = "确认的账单会按日期自动装订在独立票据方框中",
                            sketchRes = R.drawable.art_u06_sketch_shirt,
                            accent = BeerGold,
                        )
                    }
                } else {
                    val grouped = confirmed
                        .groupBy { Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate().toString() }
                        .toSortedMap(compareByDescending { it })
                    grouped.forEach { (date, rows) ->
                        item(key = "records-day-box-$date") {
                            val dayTotals = Ledger.totals(rows)
                            ScrapbookSectionBox(
                                title = formatRecordDayHeader(date),
                                subtitle = "共 ${rows.size} 笔 · 实付 ¥${formatRecordMoney(Ledger.yuan(dayTotals.expense))}",
                                accent = BeerGold,
                            ) {
                                Column {
                                    rows.forEachIndexed { idx, transaction ->
                                        key("record-${transaction.id}") {
                                            BillRow(
                                                transaction = transaction,
                                                zone = zone,
                                                beerUnitMode = beerUnitMode,
                                                beerCanPrice = beerPrice,
                                                onClick = { editingBill = transaction },
                                            )
                                            if (idx < rows.lastIndex) {
                                                NightDivider(modifier = Modifier.padding(vertical = 2.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                item(key = "timeline-date") {
                    ReviewDateSelector(
                        date = selectedReviewDate,
                        canGoNext = selectedReviewDate < today,
                        onPrevious = { selectedEpochDay-- },
                        onNext = { if (selectedReviewDate < today) selectedEpochDay++ },
                    )
                }
                val events = buildList {
                    timelineTransactions.filter { it.status == "CONFIRMED" }.forEach { tx ->
                        add(TimelineItem("bill-${tx.id}", tx.timestamp, "${tx.displayTitle()} · ¥${formatRecordMoney(tx.amount)}") { editingBill = tx })
                    }
                    completedTodos.forEach { task ->
                        val time = task.completedAt ?: return@forEach
                        add(TimelineItem("task-${task.id}", time, "完成 · ${task.title}") { editingTodo = task })
                    }
                    windows.forEach { window ->
                        val label = when (window.kind) {
                            "DAILY" -> "全天总结"
                            "FIXED" -> "固定阶段"
                            else -> "间隔阶段"
                        }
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
                                    ?: ReviewTrace(
                                        label,
                                        if (window.state == "SAVED") "该窗口的复盘已删除。" else state.trim(' ', '·'),
                                        null,
                                        window.startMillis,
                                        window.endMillis,
                                    )
                            }
                        })
                    }
                    val daily = review
                    if (daily != null && windows.none { it.kind == "DAILY" && it.state == "SAVED" }) {
                        add(TimelineItem("manual-daily", daily.coverageEnd ?: daily.createdAt, "日复盘") {
                            trace = daily.toTrace()
                        })
                    }
                }.sortedBy { it.time }

                item(key = "timeline-box") {
                    if (events.isEmpty()) {
                        NightEmptyState(
                            title = "这天暂无已记录事件",
                            subtitle = "账单、已完成待办与复盘窗口会沿时间轴串联呈现",
                            sketchRes = R.drawable.art_u07_sketch_breeze,
                            accent = BeerGold,
                        )
                    } else {
                        ScrapbookSectionBox(
                            title = "当日时间轴",
                            subtitle = "共 ${events.size} 个记录节点",
                            accent = VendingCyan,
                        ) {
                            Column {
                                events.forEachIndexed { idx, event ->
                                    key(event.id) {
                                        TimelineEventRow(
                                            event = event,
                                            selectedReviewDate = selectedReviewDate,
                                            zone = zone,
                                            isFirst = idx == 0,
                                            isLast = idx == events.lastIndex,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    trace?.let { row ->
        ReviewTraceDialog(
            dao,
            row,
            close = { trace = null },
            openBill = { trace = null; editingBill = it },
            openTodo = { trace = null; editingTodo = it },
            onNotify = onNotify,
        )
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

private fun formatRecordDayHeader(isoDate: String): String = try {
    LocalDate.parse(isoDate).format(
        DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.SIMPLIFIED_CHINESE),
    )
} catch (_: Exception) {
    isoDate
}
