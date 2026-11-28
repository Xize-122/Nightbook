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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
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
import com.nazuna.nightbook.data.PhasedReviewEntity
import com.nazuna.nightbook.data.TableFileParser
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.review.ReviewRunResult
import com.nazuna.nightbook.review.ReviewScheduler
import com.nazuna.nightbook.ui.NightInk
import com.nazuna.nightbook.ui.NightbookCard
import com.nazuna.nightbook.ui.ThoughtDisclosure
import com.nazuna.nightbook.ui.decodeTaskList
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
private const val RECORD_TAB_REVIEWS = 1

@Composable
internal fun RecordsScreen(
    onNotify: (String) -> Unit,
    reviewTabRequestToken: Int = 0,
    onReviewTabRequestHandled: () -> Unit = {},
    onOpenPhaseReview: () -> Unit = {},
) {
    val context = LocalContext.current
    val dao = remember(context) { NightbookDatabase.get(context.applicationContext).dao() }
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }

    var selectedTab by rememberSaveable { mutableIntStateOf(RECORD_TAB_BILLS) }
    LaunchedEffect(reviewTabRequestToken) {
        if (reviewTabRequestToken > 0) {
            selectedTab = RECORD_TAB_REVIEWS
            onReviewTabRequestHandled()
        }
    }
    val month = remember { YearMonth.now(zone) }
    val monthStart = remember(month) {
        month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    }
    val monthEnd = remember(month) {
        month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    }
    val transactions by remember(dao, month) {
        dao.observeTransactions(monthStart, monthEnd)
    }.collectAsState(initial = emptyList())

    var editingBill by remember { mutableStateOf<TransactionEntity?>(null) }
    var monthlyAggregate by remember(month) { mutableStateOf<MonthlyStatsEntity?>(null) }
    var reviewTableBusy by remember { mutableStateOf(false) }
    val phasedReviews by remember(dao) {
        dao.observePhasedReviews(20)
    }.collectAsState(initial = emptyList())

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
    val review by remember(dao, selectedEpochDay) {
        dao.observeDailyReview(selectedReviewDate.toString())
    }.collectAsState(initial = null)
    var manualReviewRunning by remember { mutableStateOf(false) }

    val reviewSuccess = stringResource(R.string.records_review_success)
    val reviewBusy = stringResource(R.string.review_retry_busy)
    val reviewFailurePrefix = stringResource(R.string.records_review_failed_prefix)

    fun runManualReview(tableMd: String? = null) {
        if (manualReviewRunning) return
        manualReviewRunning = true
        scope.launch {
            val result = try {
                ReviewScheduler.runManual(context.applicationContext, tableMd)
            } catch (error: Exception) {
                ReviewRunResult.Failure(
                    error.message ?: context.getString(R.string.common_operation_failed),
                )
            }
            manualReviewRunning = false
            when (result) {
                ReviewRunResult.Success -> {
                    selectedEpochDay = LocalDate.now().toEpochDay()
                    onNotify(reviewSuccess)
                }

                ReviewRunResult.Busy -> onNotify(reviewBusy)
                is ReviewRunResult.Failure -> onNotify("$reviewFailurePrefix${result.reason}")
            }
        }
    }

    val reviewTablePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null && !reviewTableBusy && !manualReviewRunning) {
            reviewTableBusy = true
            scope.launch {
                val parsed = runCatching {
                    withContext(Dispatchers.IO) {
                        TableFileParser.parse(context.applicationContext, uri)
                    }
                }
                reviewTableBusy = false
                parsed.onSuccess {
                    onNotify(context.getString(R.string.records_table_attached, it.sourceName))
                    runManualReview(it.markdown)
                }.onFailure {
                    onNotify(context.getString(R.string.records_table_failed))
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
                item(key = "records-confirmed-title") {
                    Text(
                        text = stringResource(R.string.records_confirmed_title),
                        color = NightInk.text,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    )
                }

                val confirmed = transactions.filter { it.status == "CONFIRMED" }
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
                item(key = "records-review-date") {
                    ReviewDateSelector(
                        date = selectedReviewDate,
                        canGoNext = selectedReviewDate < LocalDate.now(),
                        onPrevious = { selectedEpochDay -= 1L },
                        onNext = { if (selectedReviewDate < LocalDate.now()) selectedEpochDay += 1L },
                    )
                }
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
                        onClick = { runManualReview() },
                        enabled = !manualReviewRunning,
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

                if (review == null) {
                    item(key = "records-review-empty") {
                        EmptyRecordsCard(stringResource(R.string.records_review_empty))
                    }
                } else {
                    item(key = "records-review-metrics") {
                        ReviewMetricsCard(review = review!!)
                    }
                    item(key = "records-review-summary") {
                        ReviewSummaryCard(review = review!!)
                    }
                }

                if (phasedReviews.isNotEmpty()) {
                    item(key = "records-phase-heading") {
                        Text(
                            text = stringResource(R.string.records_phase_history),
                            color = NightInk.text,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                        )
                    }
                    items(phasedReviews, key = { "phase-${it.id}" }) { phase ->
                        PhaseHistoryCard(phase)
                    }
                }
            }
        }

    }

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
    val liveExpense = transactions
        .filter { it.status == "CONFIRMED" && it.type == "EXPENSE" }
        .sumOf { it.amount }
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
    val expense = confirmed.filter { it.type == "EXPENSE" }.sumOf { it.amount }
    val income = confirmed.filter { it.type == "INCOME" }.sumOf { it.amount }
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

@Composable
private fun ReviewMetricsCard(review: DailyReviewEntity) {
    val zone = remember { ZoneId.systemDefault() }
    val wakeTime = review.firstWakeTime.ifBlank { "--:--" }
    NightbookCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.records_review_metrics),
                color = NightInk.text,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
            )
            Spacer(Modifier.width(7.dp))
            ReviewTypeBadge(review.reviewType)
            Spacer(Modifier.weight(1f))
            Text(
                text = Instant.ofEpochMilli(review.createdAt)
                    .atZone(zone)
                    .format(DateTimeFormatter.ofPattern("HH:mm", Locale.SIMPLIFIED_CHINESE)),
                color = NightInk.muted,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ReviewMetric(
                label = stringResource(R.string.records_metric_screen),
                value = stringResource(R.string.home_minutes_format, review.screenMinutes),
                modifier = Modifier.weight(1f),
            )
            ReviewMetric(
                label = stringResource(R.string.records_metric_unlocks),
                value = stringResource(R.string.records_metric_unlock_value, review.unlockCount),
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ReviewMetric(
                label = stringResource(R.string.records_metric_wake),
                value = wakeTime,
                modifier = Modifier.weight(1f),
            )
            ReviewMetric(
                label = stringResource(R.string.records_metric_late),
                value = stringResource(R.string.home_minutes_format, review.lateNightMinutes),
                modifier = Modifier.weight(1f),
            )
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
        Text(
            text = label,
            color = NightInk.muted,
            style = MaterialTheme.typography.labelSmall,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            color = NightInk.text,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
        )
    }
}

@Composable
private fun ReviewSummaryCard(review: DailyReviewEntity) {
    NightbookCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.records_review_summary),
                color = NightInk.rose,
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.sp),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "¥" + money(review.totalExpense),
                color = NightInk.muted,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = review.summary,
            color = NightInk.text,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 23.sp),
        )
        ThoughtDisclosure(text = review.reasoningContent, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun ReviewTypeBadge(type: String) {
    val label = when (type) {
        "BIWEEKLY" -> stringResource(R.string.records_review_type_biweekly)
        "PHASED" -> stringResource(R.string.records_review_type_phased)
        else -> stringResource(R.string.records_review_type_daily)
    }
    val color = when (type) {
        "BIWEEKLY" -> NightInk.life
        "PHASED" -> NightInk.work
        else -> NightInk.rose
    }
    Text(
        text = label,
        color = color,
        style = MaterialTheme.typography.labelSmall,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
private fun PhaseHistoryCard(phase: PhasedReviewEntity) {
    val immediate = decodeTaskList(phase.immediateTasks)
    val later = decodeTaskList(phase.laterTasks)
    val info = decodeTaskList(phase.infoOnly)
    val zone = remember { ZoneId.systemDefault() }
    var expanded by remember(phase.id) { mutableStateOf(false) }
    NightbookCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.records_review_type_phased),
                color = NightInk.work,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(NightInk.work.copy(alpha = 0.12f))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = Instant.ofEpochMilli(phase.createdAt).atZone(zone)
                    .format(DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.SIMPLIFIED_CHINESE)),
                color = NightInk.muted,
                style = MaterialTheme.typography.labelSmall,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(
                    R.string.records_phase_counts,
                    immediate.size,
                    later.size,
                    info.size,
                ),
                color = NightInk.muted,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = phase.summary,
            color = NightInk.text,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
        )
        ThoughtDisclosure(text = phase.reasoningContent, modifier = Modifier.padding(top = 4.dp))
        TextButton(
            onClick = { expanded = !expanded },
            contentPadding = PaddingValues(0.dp),
        ) {
            Text(
                text = if (expanded) {
                    stringResource(R.string.records_phase_hide)
                } else {
                    stringResource(R.string.records_phase_show)
                },
                color = NightInk.work,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        if (expanded) {
            PhaseTaskPreview(stringResource(R.string.phase_immediate), NightInk.rose, immediate)
            PhaseTaskPreview(stringResource(R.string.phase_later), NightInk.life, later)
            PhaseTaskPreview(stringResource(R.string.phase_info), NightInk.muted, info)
        }
    }
}

@Composable
private fun PhaseTaskPreview(
    title: String,
    color: Color,
    items: List<String>,
) {
    if (items.isEmpty()) return
    Spacer(Modifier.height(6.dp))
    Text(
        text = title,
        color = color,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
    )
    items.forEach { item ->
        Text(
            text = stringResource(R.string.ai_phase_bullet, item),
            color = NightInk.text,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
            modifier = Modifier.padding(top = 2.dp),
        )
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
