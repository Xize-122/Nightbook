package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.MonthlyStatsEntity
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.Ledger
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.ui.rememberLocalClock
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.data.displayTitle
import com.nazuna.nightbook.review.EmotionalSpendingInsight
import com.nazuna.nightbook.review.NightLedgerInsights
import com.nazuna.nightbook.review.OverdueReceivableSummary
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.MintStatus
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightInk
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.NightTabs
import com.nazuna.nightbook.ui.VendingCyan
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
                            NightSectionHeader("跨周消费察觉", kicker = "NIGHT INSIGHT", accent = NeonRose)
                            Spacer(Modifier.height(6.dp))
                            Text(insight.headline, color = NightInk.text, style = MaterialTheme.typography.bodySmall)
                        }
                    }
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
                                zone = zone,
                                beerUnitMode = beerUnitMode,
                                beerCanPrice = beerPrice,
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
                    val nodeAccent = when {
                        event.id.startsWith("bill-") -> BeerGold
                        event.id.startsWith("task-") -> MintStatus
                        else -> NazunaViolet
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.width(46.dp),
                        ) {
                            Text(
                                text = stamp,
                                color = nodeAccent,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .background(nodeAccent, CircleShape),
                            )
                        }
                        NightCard(
                            modifier = Modifier.weight(1f).clickable(onClick = event.open),
                            accentStrip = nodeAccent,
                            contentPadding = PaddingValues(horizontal = 13.dp, vertical = 11.dp),
                        ) {
                            Text(
                                text = event.label,
                                color = NightInk.text,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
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
    ) {
        Text(label, color = NightInk.muted, style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(3.dp))
        Text(value, color = NightInk.text, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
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
private fun MonthOverview(
    month: YearMonth,
    transactions: List<TransactionEntity>,
    zone: ZoneId,
    beerUnitMode: Boolean,
    beerCanPrice: Double,
    onToggleBeerUnit: () -> Unit,
    overdue: OverdueReceivableSummary?,
    canGoNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val confirmed = transactions.filter { it.status == "CONFIRMED" }
    val totals = Ledger.totals(confirmed)
    val expense = Ledger.yuan(totals.expense)
    val personal = Ledger.yuan(totals.personal)
    val unrecovered = Ledger.yuan((totals.receivable - totals.recovered).coerceAtLeast(0L))
    val recovered = Ledger.yuan(totals.recovered)
    val income = Ledger.yuan(totals.income)
    val nightBills = confirmed.filter { it.type == "EXPENSE" && NightLedgerInsights.isNightTransaction(it.timestamp, zone) }
    val nightSpend = nightBills.sumOf { it.amount }
    fun fmt(yuan: Double): String = if (beerUnitMode) {
        "≈ " + NightLedgerInsights.formatBeerCans(yuan, beerCanPrice)
    } else {
        "¥" + money(yuan)
    }
    val portraitRes = if (totals.expense > 0L) R.drawable.nazuna_face_smug else R.drawable.nazuna_face_blush
    NightCard(accentStrip = BeerGold) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onPrevious) {
                Text("‹", color = BeerGold, style = MaterialTheme.typography.headlineSmall)
            }
            Text(
                text = stringResource(R.string.records_month_label, month.year, month.monthValue) + " · 深夜售货机",
                color = BeerGold,
                style = MaterialTheme.typography.titleSmall.copy(
                    letterSpacing = 0.6.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onNext, enabled = canGoNext) {
                Text(
                    "›",
                    color = if (canGoNext) BeerGold else NightInk.muted.copy(alpha = 0.35f),
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.records_month_expense),
                        color = NightInk.muted,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    NightBadge(
                        label = if (beerUnitMode) "🍺 罐数 · 切回¥" else "¥ 金额 · 换算罐",
                        accent = BeerGold,
                        modifier = Modifier.clickable(onClick = onToggleBeerUnit),
                    )
                }
                Text(
                    text = fmt(expense),
                    color = NeonRose,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
            Image(
                painter = painterResource(portraitRes),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(NightInk.midnight)
                    .border(1.5.dp, BeerGold.copy(alpha = 0.65f), CircleShape),
            )
        }
        Spacer(Modifier.height(10.dp))
        // Proportional neon bar: Personal vs Receivable vs Recovered
        val barTotal = (totals.personal + (totals.receivable - totals.recovered).coerceAtLeast(0L) + totals.recovered)
            .coerceAtLeast(1L)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50))
                .background(NightInk.midnight.copy(alpha = 0.7f)),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (totals.personal > 0L) {
                Box(
                    Modifier
                        .weight(totals.personal.toFloat() / barTotal)
                        .height(8.dp)
                        .background(NeonRose),
                )
            }
            val openRec = (totals.receivable - totals.recovered).coerceAtLeast(0L)
            if (openRec > 0L) {
                Box(
                    Modifier
                        .weight(openRec.toFloat() / barTotal)
                        .height(8.dp)
                        .background(VendingCyan),
                )
            }
            if (totals.recovered > 0L) {
                Box(
                    Modifier
                        .weight(totals.recovered.toFloat() / barTotal)
                        .height(8.dp)
                        .background(MintStatus),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReviewMetric(label = "个人净承担", value = fmt(personal), modifier = Modifier.weight(1f))
            ReviewMetric(label = "待收垫付", value = fmt(unrecovered), modifier = Modifier.weight(1f))
            ReviewMetric(label = "已核销回款", value = fmt(recovered), modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.records_month_income) + "  " + fmt(income),
                color = NightInk.healthy,
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = stringResource(R.string.records_confirmed_count, confirmed.size),
                color = NightInk.muted,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (nightBills.isNotEmpty() || overdue != null) {
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (nightBills.isNotEmpty()) {
                    Text(
                        text = "☽ 夜行账（22:00–05:00）：${nightBills.size} 笔 · ${fmt(nightSpend)}",
                        color = NazunaViolet,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                if (overdue != null) {
                    Text(
                        text = "待收提醒：${overdue.count} 笔垫付已超 ${overdue.maxDays} 天未回款（¥${money(overdue.yuan)} / 约 ${NightLedgerInsights.formatBeerCans(overdue.yuan, beerCanPrice)}）",
                        color = BeerGold,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun BillRow(
    transaction: TransactionEntity,
    zone: ZoneId,
    beerUnitMode: Boolean,
    beerCanPrice: Double,
    onClick: () -> Unit,
) {
    val income = transaction.type == "INCOME"
    val isNight = !income && NightLedgerInsights.isNightTransaction(transaction.timestamp, zone)
    val accent = when {
        transaction.settlesId != null -> VendingCyan
        income -> MintStatus
        isNight -> NazunaViolet
        else -> BeerGold
    }
    val purposeTag = when {
        transaction.settlesId != null -> "核销回款"
        transaction.type == "EXPENSE" && transaction.purpose == "SPLIT" -> "AA 垫付"
        transaction.type == "EXPENSE" && transaction.purpose == "REIMBURSEMENT" -> "待报销"
        transaction.type == "EXPENSE" && transaction.purpose == "REFUND" -> "退款跟进"
        else -> null
    }
    NightCard(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        accentStrip = accent,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = transaction.displayTitle().ifBlank { stringResource(R.string.unknown_merchant) },
                        color = NightInk.text,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (purposeTag != null) {
                        NightBadge(label = purposeTag, accent = VendingCyan)
                    }
                    if (isNight) {
                        NightBadge(label = "夜行账", accent = NazunaViolet)
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "${transaction.merchant} · ${transaction.category} · " +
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
                text = if (beerUnitMode) {
                    (if (income) "+" else "-") + NightLedgerInsights.formatBeerCans(transaction.amount, beerCanPrice)
                } else {
                    (if (income) "+" else "-") + "¥" + money(transaction.amount)
                },
                color = accent,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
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
