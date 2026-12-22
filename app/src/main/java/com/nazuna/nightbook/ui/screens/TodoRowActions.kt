package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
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
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.components.NightDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
internal fun TodoRowActions(
    todo: TodoEntity,
    onNotify: (String) -> Unit,
    showDate: Boolean = true,
    onPromptBreakdown: ((TodoEntity) -> Unit)? = null,
) {
    val context = LocalContext.current
    val dao = remember(context) { NightbookDatabase.get(context.applicationContext).dao() }
    val scope = rememberCoroutineScope()
    var choosingDate by rememberSaveable(todo.id) { mutableStateOf(false) }
    var confirmingDelete by rememberSaveable(todo.id) { mutableStateOf(false) }
    var procrastinatedTodo by remember { mutableStateOf<TodoEntity?>(null) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (showDate) {
            TextButton(
                onClick = { choosingDate = true },
                modifier = Modifier.widthIn(min = 0.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.CalendarToday,
                    contentDescription = null,
                    tint = NazunaViolet,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = " " + todo.date.ifBlank { "未排期" },
                    color = NazunaViolet,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        IconButton(onClick = { confirmingDelete = true }, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = "删除待办",
                tint = DangerCrimson.copy(alpha = 0.85f),
                modifier = Modifier.size(18.dp),
            )
        }
    }

    if (choosingDate) {
        NightDatePicker(todoDateOr(todo.date, LocalDate.now()), onDismiss = { choosingDate = false }) { picked ->
            choosingDate = false
            val targetDate = picked.toString()
            if (targetDate != todo.date) scope.launch {
                try {
                    val changed = dao.rescheduleTodo(todo.id, targetDate)
                    if (changed == 1) {
                        val deferredLater = todo.date.isNotBlank() && targetDate > todo.date
                        val newCount = if (deferredLater) todo.deferCount + 1 else todo.deferCount
                        if (deferredLater && newCount >= 3 && onPromptBreakdown != null) {
                            procrastinatedTodo = todo.copy(date = targetDate, deferCount = newCount)
                        } else {
                            onNotify("待办已改期到 $picked")
                        }
                    } else {
                        onNotify("这条待办已删除。")
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    onNotify("改期失败，请重试。")
                }
            }
        }
    }

    procrastinatedTodo?.let { stuck ->
        NightDialog(
            title = "这事儿你往后挪了 ${stuck.deferCount} 次了",
            onDismiss = { procrastinatedTodo = null },
            dismissButton = {
                TextButton(onClick = {
                    procrastinatedTodo = null
                    onNotify("行吧，已改期到 ${stuck.date}。")
                }) { Text("先放着", color = TextSecondary) }
            },
            confirmButton = {
                TextButton(onClick = {
                    procrastinatedTodo = null
                    onPromptBreakdown?.invoke(stuck)
                }) { Text("直接拆解", color = NeonRose) }
            },
        ) {
            Text(
                "「${stuck.title}」已经连续拖了 ${stuck.deferCount} 回。别装忙了——直接拆开看看卡在哪一步？",
                color = TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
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
