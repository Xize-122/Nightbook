package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.NightbookDao
import com.nazuna.nightbook.data.ReviewTodoMatcher
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.data.displayTitle
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.BorderSubtle
import com.nazuna.nightbook.ui.MintStatus
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightInk
import com.nazuna.nightbook.ui.SurfaceElevated
import com.nazuna.nightbook.ui.TextMuted
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.components.NightDivider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal const val DOMAIN_WORK = "WORK"
internal const val DOMAIN_LIFE = "LIFE"

@Composable
internal fun PendingTransactionCard(
    transaction: TransactionEntity,
    onEdit: () -> Unit,
    onConfirm: () -> Unit,
    onIgnore: () -> Unit,
) {
    val income = transaction.type == "INCOME"
    val accent = if (income) MintStatus else BeerGold
    NightCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(modifier = Modifier.clickable(onClick = onEdit)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DomainTag(
                            label = if (income) stringResource(R.string.quick_income) else stringResource(R.string.quick_expense),
                            color = accent,
                        )
                        Text(
                            text = transaction.category,
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = transaction.displayTitle().ifBlank { stringResource(R.string.unknown_merchant) },
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${transaction.channel} · ${formatShortDateTime(transaction.timestamp)}",
                        color = TextMuted,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = (if (income) "+" else "-") + "¥" + formatHomeMoney(transaction.amount),
                    color = accent,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        NightDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onEdit) {
                Text("核对", color = TextSecondary)
            }
            TextButton(onClick = onIgnore) {
                Text(stringResource(R.string.home_ignore), color = TextMuted)
            }
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.home_confirm), color = MintStatus, fontWeight = FontWeight.SemiBold)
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
            if (error is CancellationException) throw error
            checked = true
        }
    }

    NightCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(modifier = Modifier.clickable(onClick = onEdit)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DomainTag(label = domainLabel(todo.domain), color = accent)
                PriorityTag(priority = todo.priority)
                Spacer(Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.home_ai_todo_tag),
                    color = TextMuted,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = todo.title,
                color = TextPrimary,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (todo.firstStepHint.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.todo_first_step, todo.firstStepHint),
                    color = NeonRose.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        TodoDateChoices(today, selectedDate) { selectedDate = it }
        val note = match?.let {
            if (it.duplicate) "所选日期已有相同待办「${it.existing.title}」"
            else ReviewTodoMatcher.note(it.existing)
        } ?: todo.similarityNote.takeIf { !checked && selectedDate == todo.date }
        note?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, color = TextSecondary, style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.height(8.dp))
        NightDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TodoRowActions(todo, onNotify, showDate = false)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                runHomeDbAction(scope, ignored, failure, onNotify) { dao.setTodoStatus(todo.id, "IGNORED") }
            }) {
                Text(stringResource(R.string.home_ignore), color = TextMuted)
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
                            if (error is CancellationException) throw error
                            failure
                        }
                        onNotify(message)
                    }
                },
                enabled = selectedDate.isNotBlank() && checked && match?.duplicate != true,
            ) {
                Text(stringResource(R.string.home_confirm), color = MintStatus, fontWeight = FontWeight.SemiBold)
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
    NightCard(
        modifier = Modifier.fillMaxWidth(),
        color = if (done) SurfaceElevated.copy(alpha = 0.48f) else NightInk.card.copy(alpha = 0.92f),
        contentPadding = PaddingValues(start = 6.dp, end = 10.dp, top = 8.dp, bottom = 6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = done, onCheckedChange = onToggle)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onEdit)
                    .padding(vertical = 2.dp),
            ) {
                Text(
                    text = todo.title,
                    color = if (done) TextMuted else TextPrimary,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textDecoration = if (done) TextDecoration.LineThrough else null,
                        fontWeight = if (done) FontWeight.Normal else FontWeight.Medium,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!done && todo.firstStepHint.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.todo_first_step, todo.firstStepHint),
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!done && onBreakdown != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = NazunaViolet.copy(alpha = 0.12f),
                    border = BorderStroke(0.75.dp, NazunaViolet.copy(alpha = 0.28f)),
                    modifier = Modifier.padding(start = 4.dp),
                ) {
                    TextButton(
                        onClick = onBreakdown,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = NazunaViolet,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = stringResource(R.string.home_breakdown),
                            color = NazunaViolet,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DomainTag(label = domainLabel(todo.domain), color = accent)
            PriorityTag(priority = todo.priority)
            if (!done && todo.deferCount >= 3) {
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
internal fun PriorityTag(priority: String) {
    val (label, color) = when (priority) {
        "HIGH" -> stringResource(R.string.todo_priority_high) to NeonRose
        "LOW" -> stringResource(R.string.todo_priority_low) to TextMuted
        else -> stringResource(R.string.todo_priority_medium) to TextSecondary
    }
    Text(
        text = label,
        color = color,
        style = MaterialTheme.typography.labelSmall,
    )
}

@Composable
internal fun DomainTag(label: String, color: Color) {
    NightBadge(label = label, accent = color, shape = RoundedCornerShape(8.dp))
}

@Composable
internal fun domainLabel(domain: String): String =
    if (domain == DOMAIN_WORK) stringResource(R.string.tag_work) else stringResource(R.string.tag_life)

internal fun domainColor(domain: String): Color =
    if (domain == DOMAIN_WORK) NazunaViolet else NeonRose

internal fun runHomeDbAction(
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

internal fun formatHomeMoney(value: Double): String {
    val safe = if (value.isFinite() && value >= 0.0) value else 0.0
    return String.format(Locale.US, "%.2f", safe)
}

internal fun formatShortDateTime(timestamp: Long): String =
    Instant.ofEpochMilli(timestamp)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.SIMPLIFIED_CHINESE))
