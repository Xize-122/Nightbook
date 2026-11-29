package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.review.BreakdownResult
import com.nazuna.nightbook.review.BreakdownStep
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.ui.NightInk
import com.nazuna.nightbook.ui.NightbookCard
import com.nazuna.nightbook.ui.SectionKicker
import com.nazuna.nightbook.ui.ThoughtDisclosure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private val BLOCKER_TAGS = listOf("任务太大", "缺前置信息", "不知从哪下手", "纯拖延")

/**
 * Interaction breakdown surface opened from any task card. It keeps checked steps selected across
 * regenerations only when the step text still exists.
 */
@Composable
internal fun TaskBreakdownDialog(
    todo: TodoEntity,
    onDismiss: () -> Unit,
    onNotify: (String) -> Unit,
    onAdded: () -> Unit = {},
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val dao = remember(appContext) { NightbookDatabase.get(appContext).dao() }
    val scope = rememberCoroutineScope()

    var blocker by rememberSaveable { mutableStateOf("") }
    var extraContext by rememberSaveable { mutableStateOf("") }
    var feedback by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<BreakdownResult?>(null) }
    var selected by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var saving by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun run(regenerate: Boolean) {
        if (loading) return
        loading = true
        errorText = null
        val previous = if (regenerate) result?.steps.orEmpty() else emptyList()
        val userFeedback = if (regenerate && feedback.isNotBlank()) feedback.trim() else null
        scope.launch {
            val outcome = runCatching {
                LlmReviewClient.runInteractiveBreakdown(
                    context = appContext,
                    todoTitle = todo.title,
                    blockerTag = blocker,
                    extraContext = extraContext,
                    previousSteps = previous,
                    userFeedback = userFeedback,
                )
            }
            loading = false
            outcome.onSuccess {
                result = it
                selected = it.steps.indices.toSet()
            }.onFailure { error ->
                errorText = error.message?.takeIf { it.isNotBlank() }
                    ?: context.getString(R.string.ai_request_failed)
            }
        }
    }

    fun saveChecked() {
        val current = result ?: return
        if (saving) return
        val chosen = current.steps.filterIndexed { index, _ -> index in selected }
        if (chosen.isEmpty()) {
            errorText = context.getString(R.string.breakdown_choose_none)
            return
        }
        saving = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    dao.saveTaskSteps(
                        todo.id,
                        chosen.map { step ->
                            TodoEntity(
                                title = step.title.take(120),
                                domain = todo.domain,
                                status = "ACTIVE",
                                date = todo.date,
                                priority = todo.priority,
                                firstStepHint = "${step.category} · 约${step.estimatedMinutes}分钟",
                            )
                        },
                    )
                }.isSuccess
            }
            saving = false
            if (ok) {
                onNotify(context.getString(R.string.breakdown_added, chosen.size))
                onAdded()
                onDismiss()
            } else {
                errorText = context.getString(R.string.common_operation_failed)
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = NightInk.card.copy(alpha = 1f),
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.92f)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.breakdown_title),
                            color = NightInk.text,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                        )
                        Text(
                            text = todo.title,
                            color = NightInk.muted,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                        )
                    }
                    TextButton(onClick = onDismiss, enabled = !saving) {
                        Text(stringResource(R.string.ai_close), color = NightInk.muted)
                    }
                }
                Spacer(Modifier.height(8.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                ) {
                    SectionKicker(stringResource(R.string.breakdown_blocker))
                    Spacer(Modifier.height(5.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        BLOCKER_TAGS.forEach { tag ->
                            FilterChip(
                                selected = blocker == tag,
                                onClick = { blocker = if (blocker == tag) "" else tag },
                                label = { Text(tag) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = extraContext,
                        onValueChange = { extraContext = it.take(2_000) },
                        label = { Text(stringResource(R.string.breakdown_context)) },
                        minLines = 1,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { run(false) },
                        enabled = !loading,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text(stringResource(R.string.breakdown_start))
                    }
                    if (loading) {
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = NightInk.rose,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(9.dp))
                            Text(
                                text = stringResource(R.string.breakdown_loading),
                                color = NightInk.muted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    errorText?.let { error ->
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = error,
                            color = NightInk.warning,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }

                    result?.let { current ->
                        Spacer(Modifier.height(14.dp))
                        ThoughtDisclosure(text = current.reasoningContent)
                        Spacer(Modifier.height(6.dp))
                        NightbookCard(
                            color = NightInk.rose.copy(alpha = 0.09f),
                            borderColor = NightInk.rose.copy(alpha = 0.28f),
                        ) {
                            SectionKicker(stringResource(R.string.breakdown_core), NightInk.rose)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = current.coreBottleneck,
                                color = NightInk.text,
                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                            )
                            if (current.nazunaTip.isNotBlank()) {
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    text = current.nazunaTip,
                                    color = NightInk.life,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        current.steps.withIndex()
                            .groupBy({ it.value.category }, { it })
                            .forEach { (category, indexedSteps) ->
                                SectionKicker(category, NightInk.work)
                                Spacer(Modifier.height(3.dp))
                                indexedSteps.forEach { (index, step) ->
                                    StepRow(
                                        step = step,
                                        checked = index in selected,
                                        onChecked = { checked ->
                                            selected = if (checked) selected + index else selected - index
                                        },
                                    )
                                }
                                Spacer(Modifier.height(7.dp))
                            }
                        OutlinedTextField(
                            value = feedback,
                            onValueChange = { feedback = it.take(1_500) },
                            label = { Text(stringResource(R.string.breakdown_feedback)) },
                            placeholder = { Text(stringResource(R.string.breakdown_feedback_hint)) },
                            minLines = 1,
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        TextButton(
                            onClick = { run(true) },
                            enabled = !loading,
                            contentPadding = PaddingValues(0.dp),
                        ) {
                            Text(stringResource(R.string.breakdown_regenerate), color = NightInk.life)
                        }
                    }
                }

                result?.let {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = ::saveChecked,
                        enabled = !saving,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text(stringResource(R.string.breakdown_confirm))
                    }
                }
            }
        }
    }
}

@Composable
private fun StepRow(
    step: BreakdownStep,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(NightInk.midnight.copy(alpha = 0.3f))
            .clickable { onChecked(!checked) }
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChecked)
        Column(modifier = Modifier.weight(1f).padding(top = 6.dp, bottom = 5.dp)) {
            Text(
                text = "${step.title} · ${step.estimatedMinutes} 分钟",
                color = NightInk.text,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            )
            Text(
                text = step.reason,
                color = NightInk.muted,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}
