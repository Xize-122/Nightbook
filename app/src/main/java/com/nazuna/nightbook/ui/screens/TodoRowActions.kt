package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.ui.DangerCrimson
import com.nazuna.nightbook.ui.NazunaViolet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
internal fun TodoRowActions(todo: TodoEntity, onNotify: (String) -> Unit, showDate: Boolean = true) {
    val context = LocalContext.current
    val dao = remember(context) { NightbookDatabase.get(context.applicationContext).dao() }
    val scope = rememberCoroutineScope()
    var choosingDate by rememberSaveable(todo.id) { mutableStateOf(false) }
    var confirmingDelete by rememberSaveable(todo.id) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (showDate) {
            TextButton(
                onClick = { choosingDate = true },
                modifier = Modifier.widthIn(min = 0.dp),
                contentPadding = PaddingValues(horizontal = 4.dp),
            ) {
                Text(todo.date.ifBlank { "未排期" }, color = NazunaViolet, style = MaterialTheme.typography.labelMedium)
            }
        }
        IconButton(onClick = { confirmingDelete = true }) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除待办", tint = DangerCrimson)
        }
    }
    if (choosingDate) {
        NightDatePicker(todoDateOr(todo.date, LocalDate.now()), onDismiss = { choosingDate = false }) { picked ->
            choosingDate = false
            if (picked.toString() != todo.date) scope.launch {
                try {
                    val changed = dao.rescheduleTodo(todo.id, picked.toString())
                    onNotify(if (changed == 1) "待办已改期到 $picked" else "这条待办已删除。")
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    onNotify("改期失败，请重试。")
                }
            }
        }
    }
    if (confirmingDelete) {
        DeleteConfirmationDialog(
            title = "删除待办",
            message = "删除「${todo.title}」及它的子步骤？",
            onDismiss = { confirmingDelete = false },
            delete = { dao.deleteTodoWithChildren(todo.id) },
            onDeleted = {
                confirmingDelete = false
                onNotify("待办已删除。")
            },
        )
    }
}
