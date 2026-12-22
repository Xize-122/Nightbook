package com.nazuna.nightbook.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.Ledger
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.review.BloodFlavorEngine
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.NightCounter
import com.nazuna.nightbook.review.NightLedgerInsights
import com.nazuna.nightbook.review.NightPhase
import com.nazuna.nightbook.review.PhoneStats
import com.nazuna.nightbook.review.PhoneStatsCollector
import com.nazuna.nightbook.review.cleanReviewBody
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.BorderHairline
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.components.NightEmptyState
import com.nazuna.nightbook.ui.components.nightChipBorder
import com.nazuna.nightbook.ui.components.nightChipColors
import com.nazuna.nightbook.ui.rememberLocalClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

@Composable
internal fun HomeScreen(
    reviewFailureReason: String?,
    reviewCatchUpRunning: Boolean,
    onRetryReview: () -> Unit,
    onNotify: (String) -> Unit,
    onOpenChat: () -> Unit = {},
    manualReviewRunning: Boolean = false,
    onOpenPhaseReview: () -> Unit = {},
    onRunDailyReview: () -> Unit = {},
    onOpenReviewHistory: () -> Unit = {},
    onOpenSleepRoom: () -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember(context) { AppPrefs(context.applicationContext) }
    val dao = remember(context) { NightbookDatabase.get(context.applicationContext).dao() }
    val scope = rememberCoroutineScope()

    val clock = rememberLocalClock()
    val today = clock.toLocalDate()
    val zone = clock.zone
    val recentTransactions by remember(dao, today, zone) {
        dao.observeTransactions(
            today.atStartOfDay(zone).toInstant().toEpochMilli(),
            today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )
    }.collectAsState(initial = emptyList())
    val pendingTransactions by remember(dao) {
        dao.observePendingTransactions()
    }.collectAsState(initial = emptyList())
    val pendingTodos by remember(dao) {
        dao.observePendingTodos()
    }.collectAsState(initial = emptyList())
    val latestReview by remember(dao) {
        dao.observeLatestDailyReview()
    }.collectAsState(initial = null)
    val todayBgms by remember(dao, today) {
        dao.observeNightBgmsForDate(today.toString())
    }.collectAsState(initial = emptyList())
    var nightAnchor by remember { mutableStateOf<LocalDate?>(null) }
    var todayBloodFlavor by remember { mutableStateOf("") }
    LaunchedEffect(dao, today, prefs.covenantStartDate) {
        nightAnchor = withContext(Dispatchers.IO) { LlmReviewClient.resolveNightAnchor(prefs, dao, zone) }
    }

    var tomorrowSelected by rememberSaveable { mutableStateOf(false) }
    val selectedDate = today.plusDays(if (tomorrowSelected) 1L else 0L)
    val tasks by remember(dao, selectedDate) {
        dao.observeOpenAndDoneTodos(selectedDate.toString())
    }.collectAsState(initial = emptyList())

    var phoneStats by remember { mutableStateOf<PhoneStats?>(null) }
    LaunchedEffect(clock) {
        phoneStats = PhoneStatsCollector.collect(context)
    }
    LaunchedEffect(today, recentTransactions, tasks, phoneStats) {
        val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val nowMillis = System.currentTimeMillis()
        val eveningWork = withContext(Dispatchers.IO) {
            dao.notifLogsInRange(dayStart, nowMillis).count {
                val h = Instant.ofEpochMilli(it.timestamp).atZone(zone).hour
                (h >= 19 || h < 5) && BloodFlavorEngine.isWorkNotification(it)
            }
        }
        val nightExpense = recentTransactions.filter {
            it.status == "CONFIRMED" && it.type == "EXPENSE" && NightLedgerInsights.isNightTransaction(it.timestamp, zone)
        }.sumOf { it.amount }
        val stats = phoneStats
        todayBloodFlavor = BloodFlavorEngine.compute(
            eveningWorkNotifs = eveningWork,
            lateNightMinutes = stats?.lateNightMinutes ?: 0,
            screenMinutes = stats?.todayScreenMinutes ?: 0,
            nightExpenseYuan = nightExpense,
            todoDoneCount = tasks.count { it.status == "DONE" },
            todoTotalCount = tasks.count { it.status != "IGNORED" },
        ).label
    }
    val currentNightNumber = remember(today, nightAnchor) { NightCounter.nightNumber(today, nightAnchor) }
    val nightPhase = remember(clock) { NightPhase.forHourMinute(clock.hour, clock.minute) }

    val expense24h = Ledger.yuan(Ledger.totals(recentTransactions).expense)
    val bubbleText = latestReview?.let { cleanReviewBody(it.userNote.ifBlank { it.summary }) }
        ?.trim()
        ?.takeIf { it.isNotBlank() }
        ?.let { summary ->
            if (summary.length > 96) summary.take(96).trimEnd() + "…" else summary
        }
        ?: dynamicQuip(
            context = context,
            expense = expense24h,
            screenMinutes = phoneStats?.todayScreenMinutes,
            hour = LocalTime.now().hour,
        )

    var editingTransaction by remember { mutableStateOf<TransactionEntity?>(null) }
    var editingTodo by remember { mutableStateOf<TodoEntity?>(null) }
    var addingTodo by remember { mutableStateOf(false) }
    var breakingDownTodo by remember { mutableStateOf<TodoEntity?>(null) }

    val failureMessage = stringResource(R.string.common_operation_failed)
    val txConfirmed = stringResource(R.string.home_tx_confirmed)
    val txIgnored = stringResource(R.string.home_tx_ignored)
    val todoDone = stringResource(R.string.home_todo_done)
    val todoReopened = stringResource(R.string.home_todo_reopened)
    val copySuccess = stringResource(R.string.home_copy_success)
    val copyEmpty = stringResource(R.string.home_copy_empty)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "home-title") {
            HomeStatusStrip(
                today = today,
                bloodFlavor = todayBloodFlavor,
                todayBgms = todayBgms,
                prefs = prefs,
            )
        }

        if (!reviewFailureReason.isNullOrBlank()) {
            item(key = "home-review-failure") {
                ReviewFailureStrip(
                    reason = reviewFailureReason,
                    running = reviewCatchUpRunning,
                    onRetry = onRetryReview,
                )
            }
        }

        item(key = "home-hero") {
            CharacterHero(
                prefs = prefs,
                phase = nightPhase,
                nightNumber = currentNightNumber,
                bubbleText = bubbleText,
                onClick = onOpenChat,
                onOpenSleepRoom = onOpenSleepRoom,
            )
        }

        item(key = "home-metrics") {
            HomeMetricsRow(
                spendValue = stringResource(R.string.home_money_format, formatHomeMoney(expense24h)),
                screenValue = phoneStats?.let {
                    stringResource(R.string.home_minutes_format, it.todayScreenMinutes)
                } ?: "—",
            )
        }

        item(key = "home-review-actions") {
            HomeQuickReviewCard(
                manualReviewRunning = manualReviewRunning,
                nextPreview = latestReview?.nextPreview?.trim().orEmpty(),
                onOpenPhaseReview = onOpenPhaseReview,
                onRunDailyReview = onRunDailyReview,
                onOpenReviewHistory = onOpenReviewHistory,
            )
        }

        item(key = "home-tasks-heading") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NightSectionHeader(
                    title = stringResource(R.string.home_tasks_title),
                    accent = NazunaViolet,
                    trailing = {
                        TextButton(
                            onClick = {
                                val copied = copyTodos(context = context, tasks = tasks)
                                onNotify(if (copied) copySuccess else copyEmpty)
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.home_copy_todos),
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = !tomorrowSelected,
                        onClick = { tomorrowSelected = false },
                        label = { Text(stringResource(R.string.home_tasks_today)) },
                        shape = RoundedCornerShape(10.dp),
                        colors = nightChipColors(NazunaViolet),
                        border = nightChipBorder(!tomorrowSelected, NazunaViolet),
                    )
                    FilterChip(
                        selected = tomorrowSelected,
                        onClick = { tomorrowSelected = true },
                        label = { Text(stringResource(R.string.home_tasks_tomorrow)) },
                        shape = RoundedCornerShape(10.dp),
                        colors = nightChipColors(NazunaViolet),
                        border = nightChipBorder(tomorrowSelected, NazunaViolet),
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = { addingTodo = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, tint = NazunaViolet, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("新增待办", color = NazunaViolet)
                    }
                }
            }
        }

        if (tasks.isEmpty()) {
            item(key = "home-tasks-empty") {
                NightEmptyState(
                    title = stringResource(R.string.home_tasks_empty),
                    subtitle = "点右上角「新增待办」或右下角快捷按钮记下安排",
                    icon = Icons.Outlined.CheckCircle,
                    accent = NazunaViolet,
                )
            }
        } else {
            val roots = tasks.filter { task -> task.parentId == null || tasks.none { it.id == task.parentId } }
            items(roots, key = { "task-${it.id}" }) { todo ->
                var expanded by rememberSaveable(todo.id) { mutableStateOf(false) }
                val children = tasks.filter { it.parentId == todo.id }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TaskRow(
                        todo = todo,
                        onBreakdown = { breakingDownTodo = todo },
                        onEdit = { editingTodo = todo },
                        onNotify = onNotify,
                        onToggle = { done ->
                            runHomeDbAction(
                                scope = scope,
                                success = if (done) todoDone else todoReopened,
                                failure = failureMessage,
                                onNotify = onNotify,
                            ) {
                                dao.setTodoStatus(todo.id, if (done) "DONE" else "ACTIVE")
                            }
                        },
                    )
                    if (children.isNotEmpty()) {
                        TextButton(
                            onClick = { expanded = !expanded },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        ) {
                            Icon(
                                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = NazunaViolet,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = (if (expanded) "收起" else "展开") + "步骤 ${children.count { it.status == "DONE" }}/${children.size}",
                                color = NazunaViolet,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        if (expanded) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                                    .padding(start = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(2.dp)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(50))
                                        .background(BorderHairline),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    children.forEach { child ->
                                        TaskRow(
                                            todo = child,
                                            onEdit = { editingTodo = child },
                                            onNotify = onNotify,
                                            onToggle = { done ->
                                                scope.launch {
                                                    runCatching { dao.setTodoStatus(child.id, if (done) "DONE" else "ACTIVE") }
                                                        .onFailure { onNotify(failureMessage) }
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (todo.transactionId != null) {
                        TextButton(
                            onClick = { scope.launch { editingTransaction = dao.transaction(todo.transactionId) } },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.ReceiptLong, contentDescription = null, tint = BeerGold, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("打开关联账单", color = BeerGold, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        item(key = "home-inbox-heading") {
            NightSectionHeader(
                title = stringResource(R.string.home_inbox_title),
                subtitle = stringResource(
                    R.string.home_inbox_meta,
                    pendingTransactions.size,
                    pendingTodos.size,
                ),
                accent = NeonRose,
            )
        }

        if (pendingTransactions.isEmpty() && pendingTodos.isEmpty()) {
            item(key = "home-inbox-empty") {
                NightEmptyState(
                    title = stringResource(R.string.home_inbox_empty),
                    subtitle = "新捕获的支付候选和 AI 建议事项会先停在这里等你拍板",
                    icon = Icons.Outlined.Inbox,
                    accent = NeonRose,
                )
            }
        } else {
            items(pendingTransactions, key = { "pending-tx-${it.id}" }) { transaction ->
                PendingTransactionCard(
                    transaction = transaction,
                    onEdit = { editingTransaction = transaction },
                    onConfirm = {
                        runHomeDbAction(
                            scope = scope,
                            success = txConfirmed,
                            failure = failureMessage,
                            onNotify = onNotify,
                        ) {
                            dao.setTransactionStatus(transaction.id, "CONFIRMED")
                        }
                    },
                    onIgnore = {
                        runHomeDbAction(
                            scope = scope,
                            success = txIgnored,
                            failure = failureMessage,
                            onNotify = onNotify,
                        ) {
                            dao.setTransactionStatus(transaction.id, "IGNORED")
                        }
                    },
                )
            }
            items(pendingTodos, key = { "pending-todo-${it.id}" }) { todo ->
                PendingTodoCard(
                    todo = todo,
                    today = today,
                    dao = dao,
                    onEdit = { editingTodo = todo },
                    onNotify = onNotify,
                )
            }
        }
    }

    editingTransaction?.let { transaction ->
        TransactionEditorDialog(
            title = stringResource(R.string.tx_edit_title),
            existing = transaction,
            onDismiss = { editingTransaction = null },
            onNotify = onNotify,
        )
    }

    editingTodo?.let { todo ->
        TodoEditorDialog(
            existing = todo,
            date = todo.date,
            initialDomain = todo.domain,
            onDismiss = { editingTodo = null },
            onNotify = onNotify,
        )
    }

    if (addingTodo) {
        TodoEditorDialog(
            existing = null,
            date = selectedDate.toString(),
            initialDomain = DOMAIN_WORK,
            onDismiss = { addingTodo = false },
            onNotify = onNotify,
        )
    }

    breakingDownTodo?.let { todo ->
        TaskBreakdownDialog(
            todo = todo,
            onDismiss = { breakingDownTodo = null },
            onNotify = onNotify,
        )
    }
}

private fun copyTodos(context: Context, tasks: List<TodoEntity>): Boolean {
    if (tasks.isEmpty()) return false
    val work = tasks.filter { it.domain == DOMAIN_WORK }
    val life = tasks.filter { it.domain == DOMAIN_LIFE }
    fun render(rows: List<TodoEntity>): String {
        if (rows.isEmpty()) return context.getString(R.string.home_copy_none)
        return rows.joinToString("\n") { todo ->
            val mark = if (todo.status == "DONE") "x" else " "
            "- [$mark] ${todo.title}"
        }
    }
    val text = buildString {
        appendLine(context.getString(R.string.home_copy_work_header))
        appendLine(render(work))
        appendLine()
        appendLine(context.getString(R.string.home_copy_life_header))
        appendLine(render(life))
    }.trimEnd()
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
    clipboard.setPrimaryClip(ClipData.newPlainText("Nightbook todos", text))
    return true
}

private fun dynamicQuip(
    context: Context,
    expense: Double,
    screenMinutes: Int?,
    hour: Int,
): String = when {
    hour in 0..4 -> context.getString(R.string.home_quip_late)
    expense >= 100.0 -> context.getString(R.string.home_quip_spend, formatHomeMoney(expense))
    screenMinutes != null && screenMinutes >= 300 ->
        context.getString(R.string.home_quip_screen, screenMinutes)
    expense <= 0.0 && (screenMinutes == null || screenMinutes < 120) ->
        context.getString(R.string.home_quip_quiet)
    else -> context.getString(R.string.home_quip_default)
}
