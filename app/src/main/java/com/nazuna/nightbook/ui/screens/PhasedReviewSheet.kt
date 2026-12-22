package com.nazuna.nightbook.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.TableFileParser
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.data.ReviewTodoMatcher
import androidx.compose.material3.AlertDialog
import kotlinx.coroutines.CancellationException
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.PhasedReviewResult
import com.nazuna.nightbook.ui.ModelSelectorBar
import com.nazuna.nightbook.ui.NightInk
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.SectionKicker
import com.nazuna.nightbook.ui.ThoughtDisclosure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val PHASE_LAST_2H = 0
private const val PHASE_MORNING = 1
private const val PHASE_TODAY = 2
private const val PHASE_CUSTOM = 3
private val PHASE_INPUT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)

/**
 * Resolves the "since morning (06:00)" start bound so late-night runs during 00:00-06:00
 * anchor to yesterday's 06:00 instead of producing an inverted future start time.
 */
internal fun resolveMorningStartMillis(nowMillis: Long, zone: ZoneId): Long {
    val nowZoned = Instant.ofEpochMilli(nowMillis).atZone(zone)
    val todaySix = nowZoned.toLocalDate().atTime(6, 0).atZone(zone).toInstant().toEpochMilli()
    return if (nowMillis > todaySix) todaySix
    else nowZoned.toLocalDate().minusDays(1).atTime(6, 0).atZone(zone).toInstant().toEpochMilli()
}

/**
 * A full-height glass sheet used both by the notification action and the records/manual entry.
 * Results are persisted to phased_reviews so the records page can show them later.
 */
@Composable
internal fun PhasedReviewSheet(
    onClose: () -> Unit,
    onNotify: (String) -> Unit,
    initialTableMd: String? = null,
    initialTableName: String? = null,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val prefs = remember(appContext) { AppPrefs(appContext) }
    val dao = remember(appContext) { NightbookDatabase.get(appContext).dao() }
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val now = remember { LocalDateTime.now() }

    var rangeMode by rememberSaveable { mutableIntStateOf(PHASE_LAST_2H) }
    var customStart by rememberSaveable {
        mutableStateOf(now.minusHours(2).format(PHASE_INPUT_FORMAT))
    }
    var customEnd by rememberSaveable {
        mutableStateOf(now.format(PHASE_INPUT_FORMAT))
    }
    var attachedTableMd by rememberSaveable { mutableStateOf(initialTableMd) }
    var attachedTableName by rememberSaveable { mutableStateOf(initialTableName) }
    var loading by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<PhasedReviewResult?>(null) }
    var addedTasks by remember { mutableStateOf<Set<TodoEntity>>(emptySet()) }
    var taskToConfirm by remember { mutableStateOf<TodoEntity?>(null) }
    var effectiveWindow by remember { mutableStateOf<String?>(null) }

    BackHandler(onBack = onClose)

    val tablePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) { TableFileParser.parse(appContext, uri) }
                }.onSuccess {
                    attachedTableMd = it.markdown
                    attachedTableName = it.sourceName
                    val message = context.getString(R.string.chat_table_attached, it.sourceName)
                    onNotify(it.importNotice(message))
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                    onNotify(context.getString(R.string.chat_table_failed) + " " + error.message.orEmpty())
                }
            }
        }
    }

    fun resolveRange(): Pair<Long, Long>? {
        val end = System.currentTimeMillis()
        val start = when (rangeMode) {
            PHASE_LAST_2H -> end - 2L * 60L * 60L * 1_000L
            PHASE_MORNING -> resolveMorningStartMillis(end, zone)
            PHASE_TODAY -> LocalDate.now().atStartOfDay(zone).toInstant().toEpochMilli()
            else -> {
                val parsedStart = runCatching { LocalDateTime.parse(customStart, PHASE_INPUT_FORMAT) }
                    .getOrNull()
                val parsedEnd = runCatching { LocalDateTime.parse(customEnd, PHASE_INPUT_FORMAT) }
                    .getOrNull()
                if (parsedStart == null || parsedEnd == null) {
                    onNotify(context.getString(R.string.phase_custom_invalid))
                    return null
                }
                val s = parsedStart.atZone(zone).toInstant().toEpochMilli()
                val e = parsedEnd.atZone(zone).toInstant().toEpochMilli()
                if (e <= s) {
                    onNotify(context.getString(R.string.phase_custom_invalid))
                    return null
                }
                return s to e
            }
        }
        return start to end
    }

    fun runReview() {
        if (loading) return
        val tableName = attachedTableName
        val tableMd = attachedTableMd
        val range = if (tableMd == null) {
            resolveRange() ?: return
        } else {
            val requestedAt = System.currentTimeMillis()
            requestedAt to requestedAt
        }
        loading = true
        result = null
        addedTasks = emptySet()
        effectiveWindow = if (tableMd == null) formatPhaseWindow(range.first, range.second, zone) else null
        scope.launch {
            val outcome = runCatching {
                LlmReviewClient.runPhasedReview(
                    context = appContext,
                    startTime = range.first,
                    endTime = range.second,
                    attachedTableMd = tableMd,
                    zone = zone,
                    tableName = tableName,
                )
            }
            outcome.onSuccess { review ->
                result = review
                val saved = runCatching {
                    withContext(Dispatchers.IO) {
                        dao.insertPhasedReview(
                            review.toEntity(
                                start = range.first,
                                end = range.second,
                                modelId = prefs.activeModelId,
                                createdAt = System.currentTimeMillis(),
                            ),
                        )
                    }
                }.isSuccess
                if (!saved) onNotify(context.getString(R.string.phase_save_failed))
            }.onFailure { error ->
                if (error is CancellationException) throw error
                onNotify(
                    error.message?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.ai_request_failed),
                )
            }
            loading = false
        }
    }

    taskToConfirm?.let { draft ->
        var date by rememberSaveable(draft.title) { mutableStateOf(draft.date) }
        var match by remember(draft, date) { mutableStateOf<ReviewTodoMatcher.Match?>(null) }
        var checked by remember(draft, date) { mutableStateOf(false) }
        var saving by remember(draft) { mutableStateOf(false) }
        LaunchedEffect(draft, date) {
            try {
                match = dao.findReviewTodoMatch(draft.copy(date = date))
                checked = true
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                onNotify(context.getString(R.string.common_operation_failed))
            }
        }
        AlertDialog(
            onDismissRequest = { if (!saving) taskToConfirm = null },
            title = { Text(draft.title) },
            text = {
                Column {
                    TodoDateChoices(LocalDate.now(zone), date) { if (!saving) date = it }
                    match?.let {
                        Text(
                            if (it.duplicate) "已有相同待办「${it.existing.title}」" else ReviewTodoMatcher.note(it.existing),
                            color = NightInk.muted, style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = checked && !saving && date.isNotBlank() && match?.duplicate != true,
                    onClick = {
                        saving = true
                        scope.launch {
                            try {
                                val inserted = dao.addConfirmedReviewTodo(draft.copy(date = date))
                                if (inserted) {
                                    addedTasks = addedTasks + draft
                                    onNotify(context.getString(R.string.phase_todo_added))
                                } else onNotify("已有相同待办")
                                taskToConfirm = null
                            } catch (error: Exception) {
                                if (error is CancellationException) throw error
                                onNotify(context.getString(R.string.common_operation_failed))
                            } finally {
                                saving = false
                            }
                        }
                    },
                ) { Text("确认添加") }
            },
            dismissButton = { TextButton(onClick = { taskToConfirm = null }, enabled = !saving) { Text("取消") } },
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NightInk.midnight.copy(alpha = 0.985f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClose, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text("‹", color = NightInk.text, style = MaterialTheme.typography.headlineSmall)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (attachedTableMd == null) stringResource(R.string.phase_title) else "工作表复盘",
                        color = NightInk.text,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                    )
                }
                TextButton(onClick = onClose) {
                    Text(stringResource(R.string.ai_close), color = NightInk.muted)
                }
            }
            Spacer(Modifier.height(4.dp))
            ModelSelectorBar(prefs = prefs)
            Spacer(Modifier.height(8.dp))

            if (result == null) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (attachedTableMd == null) NightCard(Modifier.fillMaxWidth()) {
                        Text("复盘时段", color = NightInk.text, style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            FilterChip(
                                selected = rangeMode == PHASE_LAST_2H,
                                onClick = { rangeMode = PHASE_LAST_2H },
                                label = { Text(stringResource(R.string.phase_range_2h)) },
                            )
                            FilterChip(
                                selected = rangeMode == PHASE_MORNING,
                                onClick = { rangeMode = PHASE_MORNING },
                                label = { Text(stringResource(R.string.phase_range_morning)) },
                            )
                            FilterChip(
                                selected = rangeMode == PHASE_TODAY,
                                onClick = { rangeMode = PHASE_TODAY },
                                label = { Text(stringResource(R.string.phase_range_today)) },
                            )
                            FilterChip(
                                selected = rangeMode == PHASE_CUSTOM,
                                onClick = { rangeMode = PHASE_CUSTOM },
                                label = { Text(stringResource(R.string.phase_range_custom)) },
                            )
                        }
                        if (rangeMode == PHASE_CUSTOM) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = customStart,
                                onValueChange = { customStart = it.take(20) },
                                label = { Text(stringResource(R.string.phase_custom_start)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = customEnd,
                                onValueChange = { customEnd = it.take(20) },
                                label = { Text(stringResource(R.string.phase_custom_end)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (attachedTableName != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(NightInk.work.copy(alpha = 0.09f))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.phase_table_preview, attachedTableName.orEmpty()),
                                color = NightInk.work,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TextButton(onClick = {
                                attachedTableMd = null
                                attachedTableName = null
                            }) {
                                Text(stringResource(R.string.quick_cancel), color = NightInk.muted)
                            }
                        }
                    } else {
                        TextButton(
                            onClick = {
                                tablePicker.launch(
                                    arrayOf(
                                        "text/csv",
                                        "text/tab-separated-values",
                                        "text/plain",
                                        "text/markdown",
                                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                        "application/octet-stream",
                                    ),
                                )
                            },
                            contentPadding = PaddingValues(0.dp),
                        ) {
                            Text(stringResource(R.string.phase_attach_table), color = NightInk.work)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = ::runReview,
                        enabled = !loading,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text(if (attachedTableMd == null) stringResource(R.string.phase_start) else "开始工作表复盘")
                    }
                    if (loading) {
                        Spacer(Modifier.height(18.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = NightInk.rose,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.phase_loading),
                                color = NightInk.muted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }
            } else {
                val current = result!!
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                ) {
                    ThoughtDisclosure(text = current.reasoningContent)
                    effectiveWindow?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.phase_effective_window, it),
                            color = NightInk.work,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = current.summary,
                        color = NightInk.text,
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
                    )
                    Spacer(Modifier.height(14.dp))
                    PhaseColumn(
                        title = stringResource(R.string.phase_immediate),
                        color = NightInk.rose,
                        items = current.immediateDrafts,
                        titleFor = { it.title },
                        added = addedTasks,
                        onAdd = { taskToConfirm = it },
                    )
                    Spacer(Modifier.height(12.dp))
                    PhaseColumn(
                        title = stringResource(R.string.phase_later),
                        color = NightInk.life,
                        items = current.laterDrafts,
                        titleFor = { it.title },
                        added = addedTasks,
                        onAdd = { taskToConfirm = it },
                    )
                    Spacer(Modifier.height(12.dp))
                    PhaseColumn(
                        title = stringResource(R.string.phase_info),
                        color = NightInk.muted,
                        items = current.infoOnly,
                        titleFor = { it },
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = ::runReview,
                            enabled = !loading,
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Text(stringResource(R.string.phase_retry))
                        }
                        TextButton(onClick = onClose) {
                            Text(stringResource(R.string.ai_close), color = NightInk.muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> PhaseColumn(
    title: String,
    color: Color,
    items: List<T>,
    titleFor: (T) -> String,
    added: Set<T> = emptySet(),
    onAdd: ((T) -> Unit)? = null,
) {
    NightCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionKicker(title, color)
            Spacer(Modifier.width(8.dp))
            Text(
                text = items.size.toString(),
                color = NightInk.muted,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Spacer(Modifier.height(6.dp))
        if (items.isEmpty()) {
            Text(
                text = stringResource(R.string.ai_phase_empty),
                color = NightInk.muted,
                style = MaterialTheme.typography.bodySmall,
            )
        } else {
            items.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.ai_phase_bullet, titleFor(item)),
                        color = NightInk.text,
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                        modifier = Modifier.weight(1f),
                    )
                    if (onAdd != null) {
                        TextButton(
                            onClick = { onAdd(item) },
                            enabled = item !in added,
                            contentPadding = PaddingValues(horizontal = 4.dp),
                        ) {
                            Text(
                                text = if (item in added) {
                                    stringResource(R.string.phase_added)
                                } else {
                                    stringResource(R.string.phase_add_todo)
                                },
                                color = if (item in added) NightInk.muted else color,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatPhaseWindow(startMillis: Long, endMillis: Long, zone: ZoneId): String {
    val formatter = DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.SIMPLIFIED_CHINESE)
    val start = java.time.Instant.ofEpochMilli(startMillis).atZone(zone)
    val end = java.time.Instant.ofEpochMilli(endMillis).atZone(zone)
    return if (start.toLocalDate() == end.toLocalDate()) {
        "${start.format(formatter)} – ${end.format(DateTimeFormatter.ofPattern("HH:mm", Locale.SIMPLIFIED_CHINESE))}"
    } else {
        "${start.format(formatter)} – ${end.format(formatter)}"
    }
}
