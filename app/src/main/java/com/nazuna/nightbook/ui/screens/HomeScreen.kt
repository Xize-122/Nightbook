package com.nazuna.nightbook.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.Ledger
import com.nazuna.nightbook.ui.rememberLocalClock
import com.nazuna.nightbook.data.ImageSlot
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.NightbookDao
import com.nazuna.nightbook.data.NotificationParser
import com.nazuna.nightbook.data.ReviewTodoMatcher
import com.nazuna.nightbook.data.SmartBillParser
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.data.displayTitle
import com.nazuna.nightbook.review.cleanReviewBody
import com.nazuna.nightbook.ui.BillItemTitleField
import com.nazuna.nightbook.ui.merchantItemTitleSuggestion
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.review.BloodFlavorEngine
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.NightCounter
import com.nazuna.nightbook.review.NightLedgerInsights
import com.nazuna.nightbook.review.NightPhase
import com.nazuna.nightbook.review.PhoneStats
import com.nazuna.nightbook.review.PhoneStatsCollector
import com.nazuna.nightbook.review.SleepRoomHelper
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.BgNightDeep
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightInk
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.NightbookSlotImage
import com.nazuna.nightbook.ui.SurfaceElevated
import com.nazuna.nightbook.ui.VendingCyan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong

private const val DAY_MILLIS = 24L * 60L * 60L * 1000L
private const val DOMAIN_WORK = "WORK"
private const val DOMAIN_LIFE = "LIFE"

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
        dao.observeTransactions(today.atStartOfDay(zone).toInstant().toEpochMilli(),
            today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "home-title") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = today.format(DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.SIMPLIFIED_CHINESE)),
                    color = NightInk.muted,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                NightBadge(NightCounter.formatEpisode(currentNightNumber), accent = NazunaViolet)
            }
            if (todayBloodFlavor.isNotBlank() || todayBgms.isNotEmpty() || prefs.lastSleepEndedDate == today.toString()) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (todayBloodFlavor.isNotBlank()) {
                        NightBadge("血味 · $todayBloodFlavor", accent = NeonRose)
                    }
                    todayBgms.firstOrNull()?.let { bgm ->
                        val label = "♪ ${bgm.trackTitle}" + if (bgm.artist.isNotBlank()) " — ${bgm.artist}" else ""
                        NightBadge(label.take(28), accent = VendingCyan)
                    }
                    if (prefs.lastSleepEndedDate == today.toString() && prefs.lastSleepDurationMinutes >= 20) {
                        val h = prefs.lastSleepDurationMinutes / 60
                        val m = prefs.lastSleepDurationMinutes % 60
                        NightBadge("昨晚睡了 ${h}h${m}m", accent = BeerGold)
                    }
                }
            }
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
                bubbleText = bubbleText,
                onClick = onOpenChat,
                onOpenSleepRoom = onOpenSleepRoom,
            )
        }

        item(key = "home-metrics") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MetricPill(
                    kicker = "BEER FUND",
                    label = stringResource(R.string.home_spend_24h),
                    value = stringResource(R.string.home_money_format, money(expense24h)),
                    accent = BeerGold,
                    modifier = Modifier.weight(1f),
                )
                MetricPill(
                    kicker = "SCREEN HUD",
                    label = stringResource(R.string.home_screen_today),
                    value = phoneStats?.let {
                        stringResource(R.string.home_minutes_format, it.todayScreenMinutes)
                    } ?: "…",
                    accent = VendingCyan,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item(key = "home-review-actions") {
            NightCard(Modifier.fillMaxWidth(), accentStrip = NazunaViolet) {
                NightSectionHeader(
                    title = "快捷复盘",
                    kicker = "NIGHT REVIEW",
                    accent = NazunaViolet,
                    trailing = { TextButton(onOpenReviewHistory) { Text("历史 ›", color = VendingCyan) } },
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onOpenPhaseReview, modifier = Modifier.weight(1f)) { Text("阶段复盘") }
                    OutlinedButton(
                        onRunDailyReview,
                        enabled = !manualReviewRunning,
                        modifier = Modifier.weight(1f),
                    ) { Text(if (manualReviewRunning) "复盘中…" else "全天复盘") }
                }
                val preview = latestReview?.nextPreview?.trim().orEmpty()
                if (preview.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "下集预告 · $preview",
                        color = VendingCyan,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        item(key = "home-tasks-heading") {
            Column {
                NightSectionHeader(
                    title = stringResource(R.string.home_tasks_title),
                    subtitle = null,
                    trailing = {
                        TextButton(
                            onClick = {
                                val copied = copyTodos(
                                    context = context,
                                    tasks = tasks,
                                )
                                onNotify(if (copied) copySuccess else copyEmpty)
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.home_copy_todos),
                                color = NightInk.work,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !tomorrowSelected,
                        onClick = { tomorrowSelected = false },
                        label = { Text(stringResource(R.string.home_tasks_today)) },
                    )
                    FilterChip(
                        selected = tomorrowSelected,
                        onClick = { tomorrowSelected = true },
                        label = { Text(stringResource(R.string.home_tasks_tomorrow)) },
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { addingTodo = true }) { Text("新增待办") }
                }
            }
        }

        if (tasks.isEmpty()) {
            item(key = "home-tasks-empty") {
                EmptyHint(stringResource(R.string.home_tasks_empty))
            }
        } else {
            val roots = tasks.filter { task -> task.parentId == null || tasks.none { it.id == task.parentId } }
            items(roots, key = { "task-${it.id}" }) { todo ->
                var expanded by rememberSaveable(todo.id) { mutableStateOf(false) }
                val children = tasks.filter { it.parentId == todo.id }
                TaskRow(
                    todo = todo,
                    onBreakdown = { breakingDownTodo = todo },
                    onEdit = { editingTodo = todo },
                    onNotify = onNotify,
                    onToggle = { done ->
                        runDbAction(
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
                    TextButton(onClick = { expanded = !expanded }) {
                        Text((if (expanded) "收起" else "展开") + "步骤 ${children.count { it.status == "DONE" }}/${children.size}")
                    }
                    if (expanded) children.forEach { child ->
                        TaskRow(child, onEdit = { editingTodo = child }, onNotify = onNotify, onToggle = { done ->
                            scope.launch {
                                runCatching { dao.setTodoStatus(child.id, if (done) "DONE" else "ACTIVE") }
                                    .onFailure { onNotify(failureMessage) }
                            }
                        })
                    }
                }
                if (todo.transactionId != null) TextButton(onClick = {
                    scope.launch { editingTransaction = dao.transaction(todo.transactionId) }
                }) { Text("打开关联账单") }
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
            )
        }

        if (pendingTransactions.isEmpty() && pendingTodos.isEmpty()) {
            item(key = "home-inbox-empty") {
                EmptyHint(stringResource(R.string.home_inbox_empty))
            }
        } else {
            items(pendingTransactions, key = { "pending-tx-${it.id}" }) { transaction ->
                PendingTransactionCard(
                    transaction = transaction,
                    onEdit = { editingTransaction = transaction },
                    onConfirm = {
                        runDbAction(
                            scope = scope,
                            success = txConfirmed,
                            failure = failureMessage,
                            onNotify = onNotify,
                        ) {
                            dao.setTransactionStatus(transaction.id, "CONFIRMED")
                        }
                    },
                    onIgnore = {
                        runDbAction(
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

@Composable
private fun ReviewFailureStrip(
    reason: String,
    running: Boolean,
    onRetry: () -> Unit,
) {
    NightCard(
        color = NightInk.warning.copy(alpha = 0.12f),
        borderColor = NightInk.warning.copy(alpha = 0.45f),
    ) {
        Text(
            text = stringResource(R.string.home_retry_title),
            color = NightInk.warning,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = reason,
            color = NightInk.text.copy(alpha = 0.8f),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        TextButton(
            onClick = onRetry,
            enabled = !running,
            contentPadding = PaddingValues(0.dp),
        ) {
            Text(
                text = if (running) {
                    stringResource(R.string.home_retry_running)
                } else {
                    stringResource(R.string.home_retry_action)
                },
                color = if (running) NightInk.muted else NightInk.warning,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
            )
        }
    }
}

@Composable
private fun CharacterHero(
    prefs: AppPrefs,
    phase: NightPhase,
    bubbleText: String,
    onClick: () -> Unit,
    onOpenSleepRoom: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    val hasCustomAvatar = remember(prefs) { prefs.hasCustomImage(ImageSlot.AVATAR) }
    val moodLabel = if (prefs.sleepRoomActive) "☽ 陪睡屋结界开启中" else phase.badge
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(214.dp)
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = BgNightDeep.copy(alpha = 0.92f),
        border = BorderStroke(
            1.2.dp,
            Brush.linearGradient(
                listOf(
                    NeonRose.copy(alpha = 0.72f),
                    NazunaViolet.copy(alpha = 0.62f),
                    VendingCyan.copy(alpha = 0.55f),
                ),
            ),
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Anime nocturnal moonlight & neon aura backdrop
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        listOf(
                            BgObsidian.copy(alpha = 0.94f),
                            Color(0xFF1A1538).copy(alpha = 0.86f),
                            Color(0xFF281642).copy(alpha = 0.78f),
                        ),
                    ),
                )
                // Glowing full moon behind Nazuna
                val moonCenter = Offset(size.width * 0.78f, size.height * 0.42f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            NazunaViolet.copy(alpha = 0.44f),
                            NeonRose.copy(alpha = 0.18f),
                            Color.Transparent,
                        ),
                        center = moonCenter,
                        radius = size.height * 0.72f,
                    ),
                    radius = size.height * 0.72f,
                    center = moonCenter,
                )
                drawCircle(
                    color = Color(0xFFEDE2FF).copy(alpha = 0.16f),
                    radius = size.height * 0.30f,
                    center = moonCenter,
                )
                // Starlight glints
                listOf(
                    Offset(size.width * 0.56f, size.height * 0.18f),
                    Offset(size.width * 0.65f, size.height * 0.12f),
                    Offset(size.width * 0.91f, size.height * 0.22f),
                    Offset(size.width * 0.52f, size.height * 0.78f),
                ).forEachIndexed { idx, pt ->
                    drawCircle(
                        color = if (idx % 2 == 0) VendingCyan.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.55f),
                        radius = (if (idx == 0) 2.6f else 1.7f) * density,
                        center = pt,
                    )
                }
            }

            // Standing official Nazuna visual (or custom avatar if user explicitly replaced it)
            if (!hasCustomAvatar) {
                Image(
                    painter = painterResource(R.drawable.nazuna_stand),
                    contentDescription = stringResource(R.string.avatar_description),
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .width(150.dp)
                        .fillMaxHeight()
                        .padding(top = 6.dp, end = 2.dp),
                )
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 14.dp)
                        .size(110.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.5.dp, NeonRose.copy(alpha = 0.7f), RoundedCornerShape(20.dp)),
                ) {
                    NightbookSlotImage(
                        slot = ImageSlot.AVATAR,
                        prefs = prefs,
                        contentDescription = stringResource(R.string.avatar_description),
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
            }

            // Left Visual-Novel dialogue overlay
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth(if (hasCustomAvatar) 0.64f else 0.63f)
                    .fillMaxHeight()
                    .padding(start = 15.dp, top = 14.dp, bottom = 13.dp, end = 6.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    NightBadge(label = moodLabel, accent = VendingCyan)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(NeonRose, CircleShape),
                        )
                        Text(
                            text = prefs.characterPersona.name,
                            color = NightInk.text,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // VN dialogue box
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(BgObsidian.copy(alpha = 0.72f))
                        .border(0.8.dp, NeonRose.copy(alpha = 0.38f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = bubbleText,
                        color = NightInk.text,
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "去天台聊两句 ›",
                        color = NeonRose,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "陪睡屋 ›",
                        color = NazunaViolet,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenSleepRoom)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
    kicker: String = "",
) {
    NightCard(
        modifier = modifier,
        accentStrip = accent,
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 12.dp),
    ) {
        if (kicker.isNotBlank()) {
            Text(
                text = kicker,
                color = accent.copy(alpha = 0.85f),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.5.sp,
                    letterSpacing = 1.2.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(Modifier.height(2.dp))
        }
        Text(label, color = NightInk.muted, style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(5.dp))
        Text(
            value,
            color = accent,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EmptyHint(text: String) {
    NightCard {
        Text(
            text = text,
            color = NightInk.muted,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun PendingTransactionCard(
    transaction: TransactionEntity,
    onEdit: () -> Unit,
    onConfirm: () -> Unit,
    onIgnore: () -> Unit,
) {
    val income = transaction.type == "INCOME"
    val accent = if (income) NightInk.work else NightInk.rose
    NightCard {
        Column(modifier = Modifier.clickable(onClick = onEdit)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DomainTag(
                            label = if (income) stringResource(R.string.quick_income) else stringResource(R.string.quick_expense),
                            color = accent,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = transaction.category,
                            color = NightInk.muted,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = transaction.displayTitle().ifBlank { stringResource(R.string.unknown_merchant) },
                        color = NightInk.text,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "${transaction.channel} · ${formatDateTime(transaction.timestamp)}",
                        color = NightInk.muted,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = (if (income) "+" else "-") + "¥" + money(transaction.amount),
                    color = accent,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onIgnore) {
                Text(stringResource(R.string.home_ignore), color = NightInk.muted)
            }
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.home_confirm), color = NightInk.healthy)
            }
        }
    }
}

@Composable
internal fun PendingTodoCard(
    todo: TodoEntity,
    today: LocalDate,
    dao: NightbookDao,
    onEdit: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val confirmed = stringResource(R.string.home_todo_confirmed)
    val ignored = stringResource(R.string.home_todo_ignored)
    val failure = stringResource(R.string.common_operation_failed)
    val accent = domainColor(todo.domain)
    var selectedDate by rememberSaveable(todo.id, todo.date) { mutableStateOf(todo.date) }
    var match by remember(todo, selectedDate) { mutableStateOf<ReviewTodoMatcher.Match?>(null) }
    var checked by remember(todo, selectedDate) { mutableStateOf(false) }
    LaunchedEffect(todo, selectedDate) {
        try {
            match = dao.findReviewTodoMatch(todo.copy(date = selectedDate))
            checked = true
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            checked = true
        }
    }
    NightCard(Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.clickable(onClick = onEdit)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DomainTag(label = domainLabel(todo.domain), color = accent)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.home_ai_todo_tag),
                    color = NightInk.muted,
                    style = MaterialTheme.typography.labelSmall,
                )
                Spacer(Modifier.width(8.dp))
                PriorityTag(priority = todo.priority)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = todo.title,
                color = NightInk.text,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (todo.firstStepHint.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.todo_first_step, todo.firstStepHint),
                    color = NightInk.rose,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(4.dp))
        }
        TodoDateChoices(today, selectedDate) { selectedDate = it }
        val note = match?.let {
            if (it.duplicate) "所选日期已有相同待办「${it.existing.title}」"
            else ReviewTodoMatcher.note(it.existing)
        } ?: todo.similarityNote.takeIf { !checked && selectedDate == todo.date }
        note?.let { Text(it, color = NightInk.muted, style = MaterialTheme.typography.labelSmall) }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TodoRowActions(todo, onNotify, showDate = false)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                runDbAction(scope, ignored, failure, onNotify) { dao.setTodoStatus(todo.id, "IGNORED") }
            }) {
                Text(stringResource(R.string.home_ignore), color = NightInk.muted)
            }
            TextButton(
                onClick = {
                    scope.launch {
                        val message = try {
                            when (dao.confirmReviewTodo(todo.id, selectedDate)) {
                                1 -> confirmed
                                -1 -> "所选日期已有相同待办"
                                else -> failure
                            }
                        } catch (error: Exception) {
                            if (error is kotlinx.coroutines.CancellationException) throw error
                            failure
                        }
                        onNotify(message)
                    }
                },
                enabled = selectedDate.isNotBlank() && checked && match?.duplicate != true,
            ) {
                Text(stringResource(R.string.home_confirm), color = NightInk.healthy)
            }
        }
    }
}

@Composable
internal fun TaskRow(
    todo: TodoEntity,
    onToggle: (Boolean) -> Unit,
    onNotify: (String) -> Unit,
    onEdit: () -> Unit,
    onBreakdown: (() -> Unit)? = null,
) {
    val done = todo.status == "DONE"
    val accent = domainColor(todo.domain)
    NightCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 8.dp, end = 10.dp, top = 8.dp, bottom = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = done, onCheckedChange = onToggle)
            Column(Modifier.weight(1f).clickable(onClick = onEdit)) {
                Text(
                    text = todo.title,
                    color = if (done) NightInk.muted else NightInk.text,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textDecoration = if (done) TextDecoration.LineThrough else null,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!done && todo.firstStepHint.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = stringResource(R.string.todo_first_step, todo.firstStepHint),
                        color = NightInk.muted,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!done && onBreakdown != null) {
                TextButton(onClick = onBreakdown, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text(stringResource(R.string.home_breakdown), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            DomainTag(label = domainLabel(todo.domain), color = accent)
            Spacer(Modifier.width(6.dp))
            PriorityTag(priority = todo.priority)
            if (!done && todo.deferCount >= 3) {
                Spacer(Modifier.width(6.dp))
                NightBadge("推迟${todo.deferCount}次", accent = NeonRose)
            }
            Spacer(Modifier.weight(1f))
            TodoRowActions(
                todo = todo,
                onNotify = onNotify,
                onPromptBreakdown = if (!done && onBreakdown != null) { _ -> onBreakdown() } else null,
            )
        }
    }
}

@Composable
private fun PriorityTag(priority: String) {
    val (label, color) = when (priority) {
        "HIGH" -> stringResource(R.string.todo_priority_high) to NightInk.rose
        "LOW" -> stringResource(R.string.todo_priority_low) to NightInk.muted
        else -> stringResource(R.string.todo_priority_medium) to NightInk.work
    }
    Text(
        text = label,
        color = color,
        style = MaterialTheme.typography.labelSmall,
    )
}

@Composable
private fun DomainTag(label: String, color: Color) {
    NightBadge(label, accent = color)
}

@Composable
private fun domainLabel(domain: String): String =
    if (domain == DOMAIN_WORK) stringResource(R.string.tag_work) else stringResource(R.string.tag_life)

private fun domainColor(domain: String): Color =
    if (domain == DOMAIN_WORK) NightInk.work else NightInk.life

@Composable
internal fun TransactionEditorDialog(
    title: String,
    existing: TransactionEntity?,
    onDismiss: () -> Unit,
    onNotify: (String) -> Unit,
    initialSmartText: String = "",
    initialAmountText: String = "",
    initialMerchant: String = "",
    initialType: String = "EXPENSE",
    initialCategory: String = "其他",
    initialHint: String = "",
    showSmartAssist: Boolean = true,
    defaultChannel: String = "手动记账",
) {
    val context = LocalContext.current
    val dao = remember(context) { NightbookDatabase.get(context.applicationContext).dao() }
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }

    var smartText by rememberSaveable(existing?.id) {
        mutableStateOf(initialSmartText.take(1_200))
    }
    var appliedSmartText by rememberSaveable(existing?.id) { mutableStateOf("") }
    var amountText by rememberSaveable(existing?.id) {
        mutableStateOf(existing?.amount?.let(::editableAmount) ?: initialAmountText)
    }
    var billNote by rememberSaveable(existing?.id) { mutableStateOf(existing?.note.orEmpty()) }
    val formatter = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm")
        .withResolverStyle(java.time.format.ResolverStyle.STRICT)
    val zone = java.time.ZoneId.systemDefault()
    var billTime by rememberSaveable(existing?.id) { mutableStateOf(existing?.timestamp?.let {
        java.time.Instant.ofEpochMilli(it).atZone(zone).format(formatter)
    }.orEmpty()) }
    val updatedTime = billTime.takeIf { it.isNotBlank() }?.let {
        runCatching { java.time.LocalDateTime.parse(it, formatter).atZone(zone).toInstant().toEpochMilli() }.getOrNull()
    }
    var personalText by rememberSaveable(existing?.id) { mutableStateOf(existing?.personalCents?.let {
        Ledger.yuan(it).toString()
    }.orEmpty()) }
    var linkedTodo by remember { mutableStateOf<TodoEntity?>(null) }
    var enteredItemTitle by rememberSaveable(existing?.id) {
        mutableStateOf(existing?.itemTitle)
    }
    var merchant by rememberSaveable(existing?.id) {
        mutableStateOf(existing?.merchant ?: initialMerchant)
    }
    val suggestedItemTitle = merchantItemTitleSuggestion(dao, merchant, enabled = enteredItemTitle == null)
    val itemTitle = enteredItemTitle ?: suggestedItemTitle
    var type by rememberSaveable(existing?.id) {
        mutableStateOf(existing?.type ?: initialType.takeIf {
            it == NotificationParser.TYPE_EXPENSE || it == NotificationParser.TYPE_INCOME
        } ?: NotificationParser.TYPE_EXPENSE)
    }
    var category by rememberSaveable(existing?.id) {
        mutableStateOf(
            existing?.category?.takeIf { it in SmartBillParser.CATEGORIES }
                ?: initialCategory.takeIf { it in SmartBillParser.CATEGORIES }
                ?: "其他",
        )
    }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }

    val amount = amountText.toDoubleOrNull()
    val canSave = amount != null && amount.isFinite() && amount > 0.0 && !saving
    val categories = SmartBillParser.CATEGORIES
    val parsedSmartBill = remember(smartText, existing) {
        if (existing == null && smartText.isNotBlank()) {
            SmartBillParser.parse(smartText)
        } else {
            null
        }
    }
    val savedMessage = stringResource(if (existing == null) R.string.tx_saved else R.string.tx_updated)
    val saveFailedMessage = stringResource(R.string.tx_save_failed)
    val deletedMessage = stringResource(R.string.tx_deleted)
    val deleteFailedMessage = stringResource(R.string.common_operation_failed)

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    LaunchedEffect(smartText) {
        if (existing != null) return@LaunchedEffect
        if (smartText.isBlank()) {
            appliedSmartText = ""
            return@LaunchedEffect
        }
        if (smartText == appliedSmartText) return@LaunchedEffect
        val parsed = SmartBillParser.parse(smartText)
        parsed.amount?.let { amountText = editableAmount(it) }
        type = parsed.type
        if (parsed.merchant.isNotBlank()) merchant = parsed.merchant.take(60)
        if (parsed.category in SmartBillParser.CATEGORIES) category = parsed.category
        appliedSmartText = smartText
        saveFailed = false
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        containerColor = NightInk.card.copy(alpha = 1f),
        title = {
            Text(
                text = title,
                color = NightInk.text,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (existing == null && initialHint.isNotBlank()) {
                    Text(
                        text = initialHint,
                        color = NightInk.rose,
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                    )
                    Spacer(Modifier.height(12.dp))
                }
                if (showSmartAssist && existing == null) {
                    OutlinedTextField(
                        value = smartText,
                        onValueChange = { candidate ->
                            smartText = candidate.take(1_200)
                            saveFailed = false
                        },
                        label = { Text(stringResource(R.string.smart_bill_label)) },
                        placeholder = { Text(stringResource(R.string.smart_bill_placeholder)) },
                        minLines = 1,
                        maxLines = 3,
                        trailingIcon = {
                            TextButton(
                                onClick = {
                                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                                    val item = clipboard?.primaryClip
                                        ?.takeIf { it.itemCount > 0 }
                                        ?.getItemAt(0)
                                    val pasted = item?.coerceToText(context)?.toString()
                                        ?.trim()
                                        .orEmpty()
                                    if (pasted.isNotBlank()) {
                                        smartText = pasted.take(1_200)
                                        saveFailed = false
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 4.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.smart_bill_paste),
                                    color = NightInk.work,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (smartText.isNotBlank()) {
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = if (parsedSmartBill?.amount != null) {
                                stringResource(R.string.smart_bill_recognized)
                            } else {
                                stringResource(R.string.smart_bill_need_amount)
                            },
                            color = if (parsedSmartBill?.amount != null) NightInk.healthy else NightInk.muted,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = type == NotificationParser.TYPE_EXPENSE,
                        onClick = { type = NotificationParser.TYPE_EXPENSE },
                        label = { Text(stringResource(R.string.quick_expense)) },
                    )
                    FilterChip(
                        selected = type == NotificationParser.TYPE_INCOME,
                        onClick = { type = NotificationParser.TYPE_INCOME },
                        label = { Text(stringResource(R.string.quick_income)) },
                    )
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { candidate ->
                        if (candidate.length <= 12 && AMOUNT_INPUT.matches(candidate)) {
                            amountText = candidate
                            saveFailed = false
                        }
                    },
                    label = { Text(stringResource(R.string.quick_amount)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
                Spacer(Modifier.height(10.dp))
                BillItemTitleField(
                    title = itemTitle,
                    onChange = { candidate -> enteredItemTitle = candidate },
                    dao = dao,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = merchant,
                    onValueChange = { merchant = it.take(60) },
                    label = { Text(stringResource(R.string.quick_merchant)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(billNote, { billNote = it }, label = { Text("备注") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(billTime, { billTime = it }, label = { Text("交易时间 yyyy-MM-dd HH:mm") },
                    supportingText = { Text("留空时保留原交易时间，新账单使用保存时刻") }, modifier = Modifier.fillMaxWidth())
                existing?.let { bill ->
                    if (bill.purpose != "PERSONAL") {
                        OutlinedTextField(personalText, { personalText = it }, label = { Text("个人承担金额") }, singleLine = true)
                        var recovered by remember(bill.id) { mutableStateOf(0L) }
                        LaunchedEffect(bill.id) {
                            recovered = dao.settlements(bill.id).sumOf { Ledger.cents(it.amount) }
                        }
                        Text("待收 ¥${Ledger.yuan((Ledger.receivable(bill) - recovered).coerceAtLeast(0))} · 已收 ¥${Ledger.yuan(recovered)}")
                    }
                    var tasks by remember(bill.id) { mutableStateOf<List<TodoEntity>>(emptyList()) }
                    LaunchedEffect(bill.id) { tasks = dao.todosForTransaction(bill.id) }
                    tasks.forEach { task ->
                        TextButton(onClick = { linkedTodo = task }) { Text("待办 · ${task.title}") }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.quick_category),
                    color = NightInk.muted,
                    style = MaterialTheme.typography.labelMedium,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    categories.forEach { option ->
                        FilterChip(
                            selected = category == option,
                            onClick = { category = option },
                            label = { Text(option) },
                        )
                    }
                }
                if (saveFailed) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = saveFailedMessage,
                        color = NightInk.warning,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (existing != null) {
                    Spacer(Modifier.height(12.dp))
                    TextButton(
                        onClick = {
                            saving = true
                            scope.launch {
                                val deleted = runCatching {
                                    withContext(Dispatchers.IO) { dao.deleteTransaction(existing.id) }
                                }.isSuccess
                                saving = false
                                if (deleted) {
                                    onNotify(deletedMessage)
                                    onDismiss()
                                } else {
                                    onNotify(deleteFailedMessage)
                                    saveFailed = true
                                }
                            }
                        },
                        enabled = !saving,
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.tx_delete),
                            color = NightInk.warning,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val entered = amountText.toDoubleOrNull() ?: return@Button
                    if (!entered.isFinite() || entered <= 0.0 || entered > 1_000_000_000.0) return@Button
                    if (billTime.isNotBlank() && updatedTime == null) { saveFailed = true; return@Button }
                    val personalCents = if (existing?.purpose != null && existing.purpose != "PERSONAL") {
                        val value = personalText.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..entered }
                        if (value == null) { saveFailed = true; return@Button }
                        Ledger.cents(value)
                    } else existing?.personalCents
                    saving = true
                    saveFailed = false
                    val rounded = Ledger.yuan(Ledger.cents(entered))
                    val merchantValue = merchant.trim().ifBlank {
                        context.getString(R.string.quick_manual_merchant)
                    }
                    scope.launch {
                        val saved = try {
                            withContext(Dispatchers.IO) {
                                if (existing == null) {
                                    dao.insertTransaction(
                                        TransactionEntity(
                                            amount = rounded,
                                            type = type,
                                            merchant = merchantValue,
                                            itemTitle = itemTitle.trim(),
                                            category = category,
                                            channel = defaultChannel,
                                            note = billNote.trim(),
                                            status = "CONFIRMED",
                                            timestamp = updatedTime ?: System.currentTimeMillis(),
                                        ),
                                    )
                                } else {
                                    dao.correctTransaction(
                                        existing.copy(
                                            note = billNote.trim(),
                                            timestamp = if (existing.timestamp.let { java.time.Instant.ofEpochMilli(it).atZone(zone).format(formatter) } == billTime) existing.timestamp else updatedTime ?: existing.timestamp,
                                            personalCents = personalCents,
                                            amount = rounded,
                                            type = type,
                                            merchant = merchantValue,
                                            itemTitle = itemTitle.trim(),
                                            category = category,
                                        ),
                                    )
                                }
                            }
                            true
                        } catch (_: Exception) {
                            false
                        }
                        if (saved) {
                            onNotify(savedMessage)
                            onDismiss()
                        } else {
                            saving = false
                            saveFailed = true
                        }
                    }
                },
                enabled = canSave,
            ) {
                Text(
                    text = if (saving) {
                        stringResource(R.string.quick_saving)
                    } else if (existing == null) {
                        stringResource(R.string.smart_confirm_entry)
                    } else {
                        stringResource(R.string.common_save)
                    },
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !saving,
            ) {
                Text(stringResource(R.string.quick_cancel))
            }
        },
    )
    linkedTodo?.let { task ->
        TodoEditorDialog(task, task.date, task.domain, onDismiss = { linkedTodo = null }, onNotify = onNotify)
    }
}

@Composable
internal fun TodoEditorDialog(
    existing: TodoEntity?,
    date: String,
    initialDomain: String,
    onDismiss: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val context = LocalContext.current
    val dao = remember(context) { NightbookDatabase.get(context.applicationContext).dao() }
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }

    var title by rememberSaveable(existing?.id) { mutableStateOf(existing?.title.orEmpty()) }
    val today = rememberLocalClock().toLocalDate()
    var selectedDate by rememberSaveable(existing?.id, date) {
        mutableStateOf(existing?.date ?: date.ifBlank { today.toString() })
    }
    var parent by remember { mutableStateOf<TodoEntity?>(null) }
    var linkedBill by remember { mutableStateOf<TransactionEntity?>(null) }
    var domain by rememberSaveable(existing?.id) {
        mutableStateOf(existing?.domain ?: initialDomain)
    }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }

    val canSave = title.isNotBlank() && !saving
    val savedMessage = stringResource(if (existing == null) R.string.home_todo_saved else R.string.home_todo_updated)
    val failureMessage = stringResource(R.string.common_operation_failed)
    val deletedMessage = stringResource(R.string.home_todo_deleted)
    var confirmDelete by rememberSaveable(existing?.id) { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        containerColor = SurfaceElevated,
        title = {
            Text(
                text = stringResource(
                    if (existing == null) R.string.todo_dialog_add_title else R.string.todo_dialog_edit_title,
                ),
                color = NightInk.text,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                existing?.parentId?.let { id ->
                    TextButton(onClick = { scope.launch { parent = dao.todo(id) } }) { Text("打开原任务") }
                }
                existing?.transactionId?.let { id ->
                    TextButton(onClick = { scope.launch { linkedBill = dao.transaction(id) } }) { Text("打开关联账单") }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { candidate ->
                        title = candidate.take(120)
                        saveFailed = false
                    },
                    label = { Text(stringResource(R.string.todo_dialog_title_label)) },
                    singleLine = false,
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
                Spacer(Modifier.height(12.dp))
                TodoDateChoices(today, selectedDate) { selectedDate = it }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.todo_dialog_domain_label),
                    color = NightInk.muted,
                    style = MaterialTheme.typography.labelMedium,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = domain == DOMAIN_WORK,
                        onClick = { domain = DOMAIN_WORK },
                        label = { Text(stringResource(R.string.tag_work)) },
                    )
                    FilterChip(
                        selected = domain == DOMAIN_LIFE,
                        onClick = { domain = DOMAIN_LIFE },
                        label = { Text(stringResource(R.string.tag_life)) },
                    )
                }
                if (saveFailed) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = failureMessage,
                        color = NightInk.warning,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (existing != null) {
                    Spacer(Modifier.height(12.dp))
                    TextButton(
                        onClick = { confirmDelete = true },
                        enabled = !saving,
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.todo_delete),
                            color = NightInk.warning,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isBlank()) return@Button
                    saving = true
                    saveFailed = false
                    scope.launch {
                        val saved = try {
                            withContext(Dispatchers.IO) {
                                if (existing == null) {
                                    dao.insertTodo(
                                        TodoEntity(
                                            title = title.trim(),
                                            domain = domain,
                                            status = "ACTIVE",
                                            date = selectedDate,
                                        ),
                                    )
                                } else {
                                    dao.updateTodo(
                                        existing.copy(
                                            title = title.trim(),
                                            domain = domain,
                                            date = selectedDate,
                                        ),
                                    )
                                }
                            }
                            true
                        } catch (_: Exception) {
                            false
                        }
                        if (saved) {
                            onNotify(savedMessage)
                            onDismiss()
                        } else {
                            saving = false
                            saveFailed = true
                        }
                    }
                },
                enabled = canSave,
            ) {
                Text(
                    text = if (saving) {
                        stringResource(R.string.quick_saving)
                    } else {
                        stringResource(if (existing == null) R.string.quick_save else R.string.common_save)
                    },
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !saving,
            ) {
                Text(stringResource(R.string.quick_cancel))
            }
        },
    )
    if (confirmDelete && existing != null) {
        DeleteConfirmationDialog(
            title = "删除待办",
            message = "删除「${existing.title}」及它的子步骤？",
            onDismiss = { confirmDelete = false },
            delete = { dao.deleteTodoWithChildren(existing.id) },
            onDeleted = {
                confirmDelete = false
                onNotify(deletedMessage)
                onDismiss()
            },
        )
    }
    parent?.let { task ->
        TodoEditorDialog(task, task.date, task.domain, onDismiss = { parent = null }, onNotify = onNotify)
    }
    linkedBill?.let { bill ->
        TransactionEditorDialog("关联账单", bill, onDismiss = { linkedBill = null }, onNotify = onNotify)
    }
}

private fun runDbAction(
    scope: CoroutineScope,
    success: String,
    failure: String,
    onNotify: (String) -> Unit,
    action: suspend () -> Unit,
) {
    scope.launch {
        val ok = runCatching {
            withContext(Dispatchers.IO) { action() }
        }.isSuccess
        onNotify(if (ok) success else failure)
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
    expense >= 100.0 -> context.getString(R.string.home_quip_spend, money(expense))
    screenMinutes != null && screenMinutes >= 300 ->
        context.getString(R.string.home_quip_screen, screenMinutes)

    expense <= 0.0 && (screenMinutes == null || screenMinutes < 120) ->
        context.getString(R.string.home_quip_quiet)

    else -> context.getString(R.string.home_quip_default)
}

private fun money(value: Double): String {
    val safe = if (value.isFinite() && value >= 0.0) value else 0.0
    return String.format(Locale.US, "%.2f", safe)
}

private fun editableAmount(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString()
    else String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')

private fun formatDateTime(timestamp: Long): String =
    Instant.ofEpochMilli(timestamp)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.SIMPLIFIED_CHINESE))

private val AMOUNT_INPUT = Regex("\\d{0,9}(\\.\\d{0,2})?")
