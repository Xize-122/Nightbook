package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.review.BreakdownResult
import com.nazuna.nightbook.review.BreakdownStep
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.ui.BorderSubtle
import com.nazuna.nightbook.ui.DangerCrimson
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.SectionKicker
import com.nazuna.nightbook.ui.SurfaceElevated
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.ThoughtDisclosure
import com.nazuna.nightbook.ui.components.NightFieldLabel
import com.nazuna.nightbook.ui.components.NightInfoBanner
import com.nazuna.nightbook.ui.components.NightModalSheet
import com.nazuna.nightbook.ui.components.nightChipBorder
import com.nazuna.nightbook.ui.components.nightChipColors
import com.nazuna.nightbook.ui.components.nightPrimaryButtonColors
import com.nazuna.nightbook.ui.components.nightTextFieldColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val BLOCKER_TAGS = listOf("任务太大", "缺前置信息", "不知从哪下手", "纯拖延")

/**
 * Interactive task breakdown ModalBottomSheet opened from any task card.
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

    NightModalSheet(
        title = stringResource(R.string.breakdown_title),
        subtitle = todo.title,
        onDismiss = onDismiss,
        dismissEnabled = !saving,
        footer = if (result != null) {
            {
                Button(
                    onClick = ::saveChecked,
                    enabled = !saving,
                    shape = RoundedCornerShape(14.dp),
                    colors = nightPrimaryButtonColors(NazunaViolet),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                ) {
                    Text(stringResource(R.string.breakdown_confirm))
                }
            }
        } else null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            NightFieldLabel(stringResource(R.string.breakdown_blocker))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                BLOCKER_TAGS.forEach { tag ->
                    val active = blocker == tag
                    FilterChip(
                        selected = active,
                        onClick = { blocker = if (active) "" else tag },
                        label = { Text(tag) },
                        shape = RoundedCornerShape(10.dp),
                        colors = nightChipColors(NeonRose),
                        border = nightChipBorder(active, NeonRose),
                    )
                }
            }

            OutlinedTextField(
                value = extraContext,
                onValueChange = { extraContext = it.take(2_000) },
                label = { Text(stringResource(R.string.breakdown_context)) },
                minLines = 1,
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                colors = nightTextFieldColors(NazunaViolet),
                modifier = Modifier.fillMaxWidth(),
            )

            Button(
                onClick = { run(false) },
                enabled = !loading,
                shape = RoundedCornerShape(14.dp),
                colors = nightPrimaryButtonColors(NazunaViolet),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
            ) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.breakdown_start))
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
                        text = stringResource(R.string.breakdown_loading),
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            errorText?.let { NightInfoBanner(text = it, accent = DangerCrimson) }

            result?.let { current ->
                ThoughtDisclosure(text = current.reasoningContent)
                NightCard(
                    color = NeonRose.copy(alpha = 0.08f),
                    borderColor = NeonRose.copy(alpha = 0.25f),
                    contentPadding = PaddingValues(14.dp),
                ) {
                    SectionKicker(stringResource(R.string.breakdown_core), NeonRose)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = current.coreBottleneck,
                        color = TextPrimary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (current.nazunaTip.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = current.nazunaTip,
                            color = NeonRose.copy(alpha = 0.9f),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }

                current.steps.withIndex()
                    .groupBy({ it.value.category }, { it })
                    .forEach { (category, indexedSteps) ->
                        SectionKicker(category, NazunaViolet)
                        indexedSteps.forEach { (index, step) ->
                            StepRow(
                                step = step,
                                checked = index in selected,
                                onChecked = { checked ->
                                    selected = if (checked) selected + index else selected - index
                                },
                            )
                        }
                    }

                OutlinedTextField(
                    value = feedback,
                    onValueChange = { feedback = it.take(1_500) },
                    label = { Text(stringResource(R.string.breakdown_feedback)) },
                    placeholder = { Text(stringResource(R.string.breakdown_feedback_hint)) },
                    minLines = 1,
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    colors = nightTextFieldColors(NeonRose),
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    onClick = { run(true) },
                    enabled = !loading,
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text(stringResource(R.string.breakdown_regenerate), color = NeonRose)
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
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SurfaceElevated.copy(alpha = 0.85f),
        border = BorderStroke(0.75.dp, BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onChecked(!checked) },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Checkbox(checked = checked, onCheckedChange = onChecked)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 6.dp, bottom = 5.dp, end = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "${step.title} · ${step.estimatedMinutes} 分钟",
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = step.reason,
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}
