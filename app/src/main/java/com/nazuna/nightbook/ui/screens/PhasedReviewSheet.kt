package com.nazuna.nightbook.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.ReviewTodoMatcher
import com.nazuna.nightbook.data.TableFileParser
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.PhasedReviewResult
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.BorderHairline
import com.nazuna.nightbook.ui.BorderSubtle
import com.nazuna.nightbook.ui.ModelSelectorBar
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.SectionKicker
import com.nazuna.nightbook.ui.SurfaceElevated
import com.nazuna.nightbook.ui.TextMuted
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.ThoughtDisclosure
import com.nazuna.nightbook.ui.VendingCyan
import com.nazuna.nightbook.ui.components.NightDialog
import com.nazuna.nightbook.ui.components.NightDivider
import com.nazuna.nightbook.ui.components.NightInfoBanner
import com.nazuna.nightbook.ui.components.nightChipBorder
import com.nazuna.nightbook.ui.components.nightChipColors
import com.nazuna.nightbook.ui.components.nightPrimaryButtonColors
import com.nazuna.nightbook.ui.components.nightTextFieldColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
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
 * Full-height editorial sheet for phased & workbook reviews.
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
                val parsedStart = runCatching { LocalDateTime.parse(customStart, PHASE_INPUT_FORMAT) }.getOrNull()
                val parsedEnd = runCatching { LocalDateTime.parse(customEnd, PHASE_INPUT_FORMAT) }.getOrNull()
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
        NightDialog(
            title = draft.title,
            onDismiss = { if (!saving) taskToConfirm = null },
            confirmButton = {
                Button(
                    enabled = checked && !saving && date.isNotBlank() && match?.duplicate != true,
                    shape = RoundedCornerShape(12.dp),
                    colors = nightPrimaryButtonColors(NazunaViolet),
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
            dismissButton = {
                TextButton(onClick = { taskToConfirm = null }, enabled = !saving) {
                    Text("取消", color = TextSecondary)
                }
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TodoDateChoices(LocalDate.now(zone), date) { if (!saving) date = it }
                match?.let {
                    Text(
                        if (it.duplicate) "已有相同待办「${it.existing.title}」" else ReviewTodoMatcher.note(it.existing),
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgObsidian.copy(alpha = 0.99f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = SurfaceElevated,
                    border = BorderStroke(0.75.dp, BorderSubtle),
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = TextPrimary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                Text(
                    text = if (attachedTableMd == null) stringResource(R.string.phase_title) else "工作表复盘",
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.ai_close),
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            NightDivider()

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) {
                ModelSelectorBar(prefs = prefs)
                Spacer(Modifier.height(12.dp))

                if (result == null) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (attachedTableMd == null) {
                            NightCard(Modifier.fillMaxWidth()) {
                                NightSectionHeader("选择复盘时段", accent = NazunaViolet)
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                ) {
                                    listOf(
                                        PHASE_LAST_2H to stringResource(R.string.phase_range_2h),
                                        PHASE_MORNING to stringResource(R.string.phase_range_morning),
                                        PHASE_TODAY to stringResource(R.string.phase_range_today),
                                        PHASE_CUSTOM to stringResource(R.string.phase_range_custom),
                                    ).forEach { (mode, label) ->
                                        FilterChip(
                                            selected = rangeMode == mode,
                                            onClick = { rangeMode = mode },
                                            label = { Text(label) },
                                            shape = RoundedCornerShape(10.dp),
                                            colors = nightChipColors(NazunaViolet),
                                            border = nightChipBorder(rangeMode == mode, NazunaViolet),
                                        )
                                    }
                                }
                                if (rangeMode == PHASE_CUSTOM) {
                                    Spacer(Modifier.height(10.dp))
                                    OutlinedTextField(
                                        value = customStart,
                                        onValueChange = { customStart = it.take(20) },
                                        label = { Text(stringResource(R.string.phase_custom_start)) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = nightTextFieldColors(NazunaViolet),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedTextField(
                                        value = customEnd,
                                        onValueChange = { customEnd = it.take(20) },
                                        label = { Text(stringResource(R.string.phase_custom_end)) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = nightTextFieldColors(NazunaViolet),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }

                        if (attachedTableName != null) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = NazunaViolet.copy(alpha = 0.10f),
                                border = BorderStroke(0.75.dp, NazunaViolet.copy(alpha = 0.28f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Outlined.TableChart, contentDescription = null, tint = NazunaViolet, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = stringResource(R.string.phase_table_preview, attachedTableName.orEmpty()),
                                        color = NazunaViolet,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    TextButton(onClick = {
                                        attachedTableMd = null
                                        attachedTableName = null
                                    }) {
                                        Text(stringResource(R.string.quick_cancel), color = TextSecondary)
                                    }
                                }
                            }
                        } else {
                            OutlinedButton(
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
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(0.85.dp, BorderSubtle),
                            ) {
                                Icon(Icons.Outlined.TableChart, contentDescription = null, tint = NazunaViolet, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.phase_attach_table), color = NazunaViolet)
                            }
                        }

                        Button(
                            onClick = ::runReview,
                            enabled = !loading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = nightPrimaryButtonColors(NazunaViolet),
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (attachedTableMd == null) stringResource(R.string.phase_start) else "开始工作表复盘")
                        }

                        if (loading) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = NeonRose,
                                    strokeWidth = 2.dp,
                                )
                                Text(
                                    text = stringResource(R.string.phase_loading),
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                } else {
                    val current = result!!
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ThoughtDisclosure(text = current.reasoningContent)
                        effectiveWindow?.let {
                            NightInfoBanner(
                                text = stringResource(R.string.phase_effective_window, it),
                                accent = VendingCyan,
                            )
                        }
                        NightCard(Modifier.fillMaxWidth()) {
                            Text(
                                text = current.summary,
                                color = TextPrimary,
                                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
                            )
                        }
                        PhaseColumn(
                            title = stringResource(R.string.phase_immediate),
                            color = NeonRose,
                            items = current.immediateDrafts,
                            titleFor = { it.title },
                            added = addedTasks,
                            onAdd = { taskToConfirm = it },
                        )
                        PhaseColumn(
                            title = stringResource(R.string.phase_later),
                            color = NazunaViolet,
                            items = current.laterDrafts,
                            titleFor = { it.title },
                            added = addedTasks,
                            onAdd = { taskToConfirm = it },
                        )
                        PhaseColumn(
                            title = stringResource(R.string.phase_info),
                            color = TextSecondary,
                            items = current.infoOnly,
                            titleFor = { it },
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = ::runReview,
                                enabled = !loading,
                                shape = RoundedCornerShape(14.dp),
                                colors = nightPrimaryButtonColors(NazunaViolet),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(R.string.phase_retry))
                            }
                            OutlinedButton(
                                onClick = onClose,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(0.85.dp, BorderHairline),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(R.string.ai_close), color = TextSecondary)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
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
    NightCard(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SectionKicker(title, color)
            NightBadge(label = items.size.toString(), accent = color)
        }
        Spacer(Modifier.height(8.dp))
        if (items.isEmpty()) {
            Text(
                text = stringResource(R.string.ai_phase_empty),
                color = TextMuted,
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
                        color = TextPrimary,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (onAdd != null) {
                        TextButton(
                            onClick = { onAdd(item) },
                            enabled = item !in added,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = if (item in added) {
                                    stringResource(R.string.phase_added)
                                } else {
                                    stringResource(R.string.phase_add_todo)
                                },
                                color = if (item in added) TextMuted else color,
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
    val start = Instant.ofEpochMilli(startMillis).atZone(zone)
    val end = Instant.ofEpochMilli(endMillis).atZone(zone)
    return if (start.toLocalDate() == end.toLocalDate()) {
        "${start.format(formatter)} – ${end.format(DateTimeFormatter.ofPattern("HH:mm", Locale.SIMPLIFIED_CHINESE))}"
    } else {
        "${start.format(formatter)} – ${end.format(formatter)}"
    }
}
