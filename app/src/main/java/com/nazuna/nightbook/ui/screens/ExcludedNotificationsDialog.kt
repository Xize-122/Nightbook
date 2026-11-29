package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.data.NightbookDao
import com.nazuna.nightbook.data.NotifLogEntity
import com.nazuna.nightbook.ui.NightInk
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
internal fun ExcludedNotificationsDialog(dao: NightbookDao, onDismiss: () -> Unit) {
    var rows by remember { mutableStateOf<List<NotifLogEntity>>(emptyList()) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    suspend fun refresh() {
        runCatching { dao.excludedNotifLogs(System.currentTimeMillis()) }
            .onSuccess { rows = it; error = false }.onFailure { error = true }
    }
    LaunchedEffect(dao) { refresh() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("最近排除") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (error) Text("操作失败，请重试。", color = NightInk.warning)
                else if (rows.isEmpty()) Text("暂无可恢复通知")
                for (row in rows) {
                    Text("${row.appName} · ${row.title}")
                    Text(row.content, maxLines = 4)
                    val reason = runCatching { JSONObject(row.assessment.orEmpty()).optString("reason") }.getOrDefault("")
                    Text(reason.ifBlank { "高置信度无关消息" }, color = NightInk.muted)
                    TextButton(onClick = {
                        scope.launch {
                            if (runCatching { dao.restoreNotifLog(row.id, System.currentTimeMillis()) }.isSuccess) refresh()
                            else error = true
                        }
                    }) { Text("恢复到总结来源") }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("关闭") } },
    )
}
