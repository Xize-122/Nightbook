package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.data.NightbookDao
import com.nazuna.nightbook.data.NotifLogEntity
import com.nazuna.nightbook.data.NotificationParser
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.ui.NightInk
import com.nazuna.nightbook.ui.ThoughtDisclosure
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal data class TimelineItem(val id: String, val time: Long, val label: String, val open: () -> Unit)
internal data class ReviewTrace(
    val label: String, val summary: String, val references: String?, val start: Long?, val end: Long?,
    val reasoning: String = "", val metrics: String? = null,
    val taskGroups: List<Pair<String, List<String>>> = emptyList(),
)

@Composable
internal fun BillFilter(label: String, options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Text(label, color = NightInk.muted)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        FilterChip(selected.isEmpty(), { onSelect("") }, { Text("全部") })
        options.forEach { option -> FilterChip(selected == option, { onSelect(option) }, { Text(option) }) }
    }
}

@Composable
internal fun ReviewTraceDialog(
    dao: NightbookDao, row: ReviewTrace, close: () -> Unit,
    openBill: (TransactionEntity) -> Unit, openTodo: (TodoEntity) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val refs = remember(row.references) {
        row.references?.let { runCatching { JSONObject(it) }.getOrNull() }
    }
    fun ids(key: String): List<Long> = refs?.optJSONArray(key)?.let { array ->
        (0 until array.length()).mapNotNull { (array.opt(it) as? Number)?.toLong() }
    }.orEmpty()
    var selection by remember { mutableStateOf<NotifLogEntity?>(null) }
    var correction by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }
    fun openSource(kind: String, id: Long) {
        scope.launch {
            when (kind) {
                "N" -> runCatching { dao.notifLog(id) }.onSuccess { log ->
                    selection = log?.takeIf { it.excludedUntil == null || it.excludedUntil > System.currentTimeMillis() }
                    correction = selection?.content.orEmpty()
                    feedback = if (selection == null) "通知 N$id 已清理或已过期" else null
                }.onFailure { feedback = "读取通知失败，请重试" }
                "T" -> runCatching { dao.transaction(id) }.onSuccess { bill ->
                    if (bill == null) feedback = "账单已撤除" else openBill(bill)
                }.onFailure { feedback = "读取账单失败，请重试" }
                "D" -> runCatching { dao.todo(id) }.onSuccess { task ->
                    if (task == null) feedback = "待办已撤除" else openTodo(task)
                }.onFailure { feedback = "读取待办失败，请重试" }
            }
        }
    }
    val sourceKinds = mapOf("N" to "notifications", "T" to "transactions", "D" to "todos")
    val date = DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault())
    val linkedSummary = buildAnnotatedString {
        var last = 0
        for (match in Regex("\\[([NTD])([0-9]+)\\]").findAll(row.summary)) {
            val kind = match.groupValues[1]
            val id = match.groupValues[2].toLongOrNull() ?: continue
            if (id !in ids(sourceKinds.getValue(kind))) continue
            append(row.summary.substring(last, match.range.first))
            pushStringAnnotation(kind, id.toString())
            withStyle(SpanStyle(color = NightInk.rose)) { append(match.value) }
            pop()
            last = match.range.last + 1
        }
        append(row.summary.substring(last))
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(row.label) },
        text = {
            Column(Modifier.heightIn(max = 475.dp).verticalScroll(rememberScrollState())) {
                if (row.start != null && row.end != null) {
                    Text("覆盖 ${date.format(Instant.ofEpochMilli(row.start))} 至 ${date.format(Instant.ofEpochMilli(row.end))}", color = NightInk.muted)
                }
                row.metrics?.let { Text(it, color = NightInk.muted, style = MaterialTheme.typography.bodySmall) }
                ClickableText(linkedSummary, style = MaterialTheme.typography.bodyMedium.copy(color = NightInk.text)) { offset ->
                    linkedSummary.getStringAnnotations(offset, offset).firstOrNull()?.let { link ->
                        link.item.toLongOrNull()?.let { openSource(link.tag, it) }
                    }
                }
                row.taskGroups.filter { it.second.isNotEmpty() }.forEach { (label, tasks) ->
                    Text(label, style = MaterialTheme.typography.titleSmall)
                    tasks.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                }
                ThoughtDisclosure(row.reasoning)
                if (refs == null) Text("该记录没有保存来源清单。", color = NightInk.muted)
                feedback?.let { Text(it, color = NightInk.warning) }
                selection?.let { log ->
                    Text("${log.appName} · ${log.title}")
                    if (log.excludedUntil != null) Text("该来源已排除", color = NightInk.muted)
                    OutlinedTextField(correction, { correction = it }, label = { Text("脱敏内容") })
                    TextButton(onClick = {
                        scope.launch {
                            val safe = NotificationParser.redactSensitive(correction, log.title).text
                            runCatching { dao.updateNotifLog(log.copy(content = safe, excludedUntil = null,
                                assessment = null, retryAt = null, aiScreened = true)) }.onSuccess {
                                feedback = if (it == 1) "已纠正来源" else "通知来源已清理"
                                selection = null
                            }.onFailure { feedback = "保存失败，请重试" }
                        }
                    }) { Text("保存更正") }
                }
                sourceKinds.forEach { (kind, key) ->
                    val label = when (kind) { "N" -> "通知"; "T" -> "账单"; else -> "待办" }
                    ids(key).forEach { id ->
                        TextButton(onClick = { openSource(kind, id) }) { Text("$label $kind$id") }
                    }
                }
            }
        },
        confirmButton = { TextButton(close) { Text("关闭") } },
    )
}
