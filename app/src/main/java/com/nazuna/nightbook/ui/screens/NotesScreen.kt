package com.nazuna.nightbook.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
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
import com.nazuna.nightbook.review.cleanReviewBody
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.BorderHairline
import com.nazuna.nightbook.ui.MintStatus
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NeonSkylineCard
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.NightTabs
import com.nazuna.nightbook.ui.PaperCream
import com.nazuna.nightbook.ui.PaperCreamBorder
import com.nazuna.nightbook.ui.PaperIce
import com.nazuna.nightbook.ui.PaperIceBorder
import com.nazuna.nightbook.ui.PaperInkPrimary
import com.nazuna.nightbook.ui.PaperInkSecondary
import com.nazuna.nightbook.ui.PaperStubCard
import com.nazuna.nightbook.ui.TextMuted
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.VendingCyan
import com.nazuna.nightbook.ui.components.NightDialog
import com.nazuna.nightbook.ui.components.NightDivider
import com.nazuna.nightbook.ui.components.NightEmptyState
import com.nazuna.nightbook.ui.components.ScrapbookSectionBox
import com.nazuna.nightbook.ui.components.nightChipBorder
import com.nazuna.nightbook.ui.components.nightChipColors
import com.nazuna.nightbook.ui.components.nightPrimaryButtonColors
import com.nazuna.nightbook.ui.components.nightTextFieldColors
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
        Box(Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 4.dp)) {
            NightTabs(listOf("复盘手帐", "日历待办"), selected, { selected = it }, accent = NeonRose)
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
        columns = GridCells.Adaptive(158.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        // Box 1: Scrapbook Header Banner & Generate Review Triggers
        item(key = "review-actions", span = { GridItemSpan(maxLineSpan) }) {
            NightCard(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                washiTape = NeonRose,
                borderColor = NeonRose.copy(alpha = 0.45f),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.art_u08_anime_smile),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 70.dp, height = 50.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.2.dp, BeerGold.copy(alpha = 0.65f), RoundedCornerShape(10.dp)),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "已装订 ${history.size} 篇彻夜手帐 ★",
                            color = BeerGold,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            text = "支持阶段小结、全天复盘或导入表格自动成册",
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                NightDivider()
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onOpenPhaseReview,
                        modifier = Modifier.weight(1f).height(39.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = nightPrimaryButtonColors(NazunaViolet),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("阶段", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = { onManualReview(null) },
                        enabled = !manualReviewRunning && !parsingTable,
                        modifier = Modifier.weight(1f).height(39.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, NeonRose.copy(alpha = 0.55f)),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = NeonRose, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("全天", color = NeonRose, style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = {
                            workbookPicker.launch(
                                arrayOf(
                                    "text/csv", "text/tab-separated-values", "text/plain", "text/markdown",
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/octet-stream",
                                ),
                            )
                        },
                        enabled = !manualReviewRunning && !parsingTable,
                        modifier = Modifier.weight(1.1f).height(39.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BeerGold.copy(alpha = 0.55f)),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Icon(
                            Icons.Outlined.TableChart,
                            contentDescription = null,
                            tint = if (manualReviewRunning || parsingTable) TextMuted else BeerGold,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "工作表",
                            color = if (manualReviewRunning || parsingTable) TextMuted else BeerGold,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                if (parsingTable || manualReviewRunning) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (parsingTable) "正在读取工作表…" else "正在生成复盘…",
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                if (importNotice != null) {
                    TextButton(onClick = { importNoticeOpen = true }, contentPadding = PaddingValues(0.dp)) {
                        Text("查看工作表导入提示", color = VendingCyan)
                    }
                }
            }
        }

        // Box 2: 30-Night Skyline Box
        item(key = "review-skyline", span = { GridItemSpan(maxLineSpan) }) {
            NeonSkylineCard(
                reviews = recent30Daily,
                today = today,
                anchorDate = nightAnchor,
                onOpenReview = { viewing = it.toTrace() },
            )
        }

        // Box 3: Isolated Search & Filter Box
        item(key = "review-filters", span = { GridItemSpan(maxLineSpan) }) {
            NightCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(13.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(120) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索复盘标题、备注或正文") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    shape = RoundedCornerShape(11.dp),
                    colors = nightTextFieldColors(VendingCyan),
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    historyModes.forEachIndexed { index, filter ->
                        val active = index == selectedMode
                        FilterChip(
                            selected = active,
                            onClick = { selectedMode = index },
                            label = { Text(filter.label()) },
                            shape = RoundedCornerShape(9.dp),
                            colors = nightChipColors(VendingCyan),
                            border = nightChipBorder(active, VendingCyan),
                        )
                    }
                }
            }
        }

        if (history.isEmpty()) {
            item(key = "empty-history", span = { GridItemSpan(maxLineSpan) }) {
                NightEmptyState(
                    title = if (phrase.isEmpty() && mode == null) "暂无复盘记录" else "没有符合条件的复盘",
                    subtitle = "点击上方「阶段」或「全天」写下今夜第一篇复盘手帐",
                    sketchRes = R.drawable.art_u07_sketch_breeze,
                    accent = VendingCyan,
                )
            }
        }

        // Scheme 5 Taped Scrapbook Grid Cards (Warm Cream / Midnight / Ice Paper contrast)
        items(history, key = { it.id }) { entry ->
            ReviewHistoryCard(
                entry = entry,
                zone = zone,
                onOpen = { viewing = entry.trace },
                onEdit = { editing = entry.trace },
                onDelete = { deleting = entry.trace },
            )
        }
    }

    viewing?.let { row ->
        ReviewTraceDialog(
            dao,
            row,
            close = { viewing = null },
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
        NightDialog(
            title = "工作表导入提示",
            onDismiss = { importNoticeOpen = false },
            confirmButton = {
                TextButton(onClick = { importNoticeOpen = false }) {
                    Text("关闭", color = NeonRose)
                }
            },
        ) {
            Text(
                text = importNotice.orEmpty(),
                color = TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            )
        }
    }
}

@Composable
private fun ReviewHistoryCard(
    entry: ReviewHistoryItem,
    zone: ZoneId,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val confirmed = entry.trace.confirmedAt != null
    val badgeText = entry.trace.nightNumber?.let { NightCounter.formatEpisode(it) } ?: entry.mode.label()
    val timeText = Instant.ofEpochMilli(entry.time).atZone(zone).format(historyDateFormat)
    val subtitle = cleanReviewBody(
        entry.trace.nextPreview.ifBlank { entry.trace.userNote.ifBlank { entry.trace.tableName.orEmpty() } },
    )

    // Scheme 5 alternating paper textures by review kind:
    // DAILY -> Warm Cream Paper + Pink Tape; WORKBOOK -> Ice Blue Paper + Gold Tape; PHASED -> Midnight Box + Cyan Tape
    val isLightPaper = entry.mode == ReviewMode.DAILY || entry.mode == ReviewMode.WORKBOOK
    val titleColor = if (isLightPaper) PaperInkPrimary else TextPrimary
    val metaColor = if (isLightPaper) PaperInkSecondary else TextSecondary
    val tagColor = when (entry.mode) {
        ReviewMode.DAILY -> Color(0xFFC4387A)
        ReviewMode.WORKBOOK -> Color(0xFF0284C7)
        ReviewMode.PHASED -> VendingCyan
    }

    val cardContent: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "✦ $badgeText",
                    color = tagColor,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = if (confirmed) "已确认" else "待确认",
                    tint = if (confirmed) Color(0xFF16A34A) else Color(0xFFD97706),
                    modifier = Modifier.size(15.dp),
                )
            }
            Text(
                text = entry.trace.displayTitle,
                color = titleColor,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = timeText,
                color = metaColor,
                style = MaterialTheme.typography.labelSmall,
            )
            if (entry.trace.bloodFlavor.isNotBlank()) {
                Text(
                    text = "血味 · ${entry.trace.bloodFlavor}",
                    color = if (isLightPaper) Color(0xFF7A3E9D) else NeonRose,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = if (entry.trace.nextPreview.isNotBlank()) "预告 · $subtitle" else subtitle,
                    color = metaColor,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ReviewActionButtons(onEdit, onDelete)
            }
        }
    }

    Box(modifier = Modifier.padding(top = 6.dp)) {
        when (entry.mode) {
            ReviewMode.DAILY -> PaperStubCard(
                paperColor = PaperCream,
                borderColor = PaperCreamBorder,
                washiTape = NeonRose,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpen),
                contentPadding = PaddingValues(12.dp),
            ) { cardContent() }

            ReviewMode.WORKBOOK -> PaperStubCard(
                paperColor = PaperIce,
                borderColor = PaperIceBorder,
                washiTape = BeerGold,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpen),
                contentPadding = PaddingValues(12.dp),
            ) { cardContent() }

            ReviewMode.PHASED -> NightCard(
                borderColor = VendingCyan.copy(alpha = 0.55f),
                washiTape = VendingCyan,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpen),
                contentPadding = PaddingValues(12.dp),
            ) { cardContent() }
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
    val doneCount = confirmed.count { it.status == "DONE" }
    val progress = if (confirmed.isEmpty()) 0f else doneCount.toFloat() / confirmed.size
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
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Box 1: Date Selector & Completion Box
        item(key = "todo-date") {
            NightCard(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                washiTape = VendingCyan,
                borderColor = VendingCyan.copy(alpha = 0.5f),
            ) {
                NightSectionHeader(
                    title = date.format(calendarDateFormat),
                    subtitle = date.toString(),
                    accent = VendingCyan,
                    trailing = {
                        NightBadge("$doneCount / ${confirmed.size} 完成", accent = MintStatus, filled = true)
                    },
                )
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(50)),
                    color = MintStatus,
                    trackColor = BgObsidian.copy(alpha = 0.78f),
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(onClick = { selected = date.minusDays(1).toString() }) {
                        Icon(Icons.Rounded.ChevronLeft, contentDescription = "前一天", tint = BeerGold)
                    }
                    TextButton(onClick = { calendarOpen = true }) {
                        Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = VendingCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("切换日期", color = VendingCyan)
                    }
                    IconButton(onClick = { selected = date.plusDays(1).toString() }) {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = "后一天", tint = BeerGold)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { selected = today.toString() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderHairline),
                    ) { Text("回到今天", color = TextSecondary) }
                    Button(
                        onClick = { adding = true },
                        modifier = Modifier.weight(1.3f),
                        shape = RoundedCornerShape(10.dp),
                        colors = nightPrimaryButtonColors(NeonRose),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("新增待办")
                    }
                }
            }
        }

        // Box 2: Isolated Confirmed Todos Box
        item(key = "todo-list-box") {
            ScrapbookSectionBox(
                title = "当日待办清单",
                subtitle = if (confirmed.isEmpty()) "暂无安排" else "共 ${confirmed.size} 项",
                accent = BeerGold,
            ) {
                if (roots.isEmpty()) {
                    NightEmptyState(
                        title = "这天还没有待办",
                        subtitle = "点上方「新增待办」提前安排当天的事项",
                        sketchRes = R.drawable.art_u06_sketch_shirt,
                        accent = VendingCyan,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        roots.forEach { task ->
                            key("todo-${task.id}") {
                                val children = confirmed.filter { it.parentId == task.id }
                                var expanded by rememberSaveable(task.id) { mutableStateOf(false) }
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TaskRow(
                                        todo = task,
                                        onToggle = { toggle(task, it) },
                                        onNotify = onNotify,
                                        onEdit = { editing = task },
                                        onBreakdown = { breakingDown = task },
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
                                                text = "${if (expanded) "收起" else "展开"}步骤 ${children.count { it.status == "DONE" }}/${children.size}",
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
                                                        key(child.id) {
                                                            TaskRow(child, { toggle(child, it) }, onNotify, onEdit = { editing = child })
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Box 3: Isolated AI Suggested Pending Todos Box
        if (pending.isNotEmpty()) {
            item(key = "todo-pending-box") {
                ScrapbookSectionBox(
                    title = "待确认建议",
                    subtitle = "${pending.size} 条待拍板",
                    accent = NeonRose,
                    washiTape = NeonRose,
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        pending.forEach { todo ->
                            key("draft-${todo.id}") {
                                PendingTodoCard(todo, today, dao, onEdit = { editing = todo }, onNotify = onNotify)
                            }
                        }
                    }
                }
            }
        }
    }
    if (calendarOpen) {
        NightDatePicker(date, onDismiss = { calendarOpen = false }) {
            selected = it.toString()
            calendarOpen = false
        }
    }
    if (adding) TodoEditorDialog(null, selected, "WORK", { adding = false }, onNotify)
    editing?.let { TodoEditorDialog(it, it.date, it.domain, { editing = null }, onNotify) }
    breakingDown?.let { TaskBreakdownDialog(it, { breakingDown = null }, onNotify) }
}
