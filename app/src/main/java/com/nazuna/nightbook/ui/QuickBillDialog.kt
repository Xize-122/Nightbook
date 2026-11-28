package com.nazuna.nightbook.ui

import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.SmartBillParser
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.RecognizedBill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Locale

/**
 * The upgraded self-service bill dialog. It keeps the local instant parser, adds an AI net-amount
 * calculation, and can write a suggested AA/reimbursement todo alongside the transaction.
 */
@Composable
internal fun QuickBillDialog(
    title: String = stringResource(R.string.quick_title),
    initialSeed: String = "",
    initialBill: RecognizedBill? = null,
    initialHint: String = "",
    sourceChannel: String = stringResource(R.string.quick_channel),
    onDismiss: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val dao = remember(appContext) { NightbookDatabase.get(appContext).dao() }
    val scope = rememberCoroutineScope()

    var smartText by rememberSaveable { mutableStateOf(initialSeed) }
    var amountText by rememberSaveable {
        mutableStateOf(initialBill?.amount?.let { String.format(Locale.US, "%.2f", it) } ?: "")
    }
    var merchant by rememberSaveable { mutableStateOf(initialBill?.merchant.orEmpty()) }
    var type by rememberSaveable { mutableStateOf(initialBill?.type ?: "EXPENSE") }
    var category by rememberSaveable {
        mutableStateOf(initialBill?.category?.takeIf { it in SmartBillParser.CATEGORIES } ?: "其他")
    }
    var note by rememberSaveable { mutableStateOf(initialBill?.note.orEmpty()) }
    var aiTip by rememberSaveable { mutableStateOf(initialBill?.nazunaTip.orEmpty()) }
    var suggestedTodo by rememberSaveable { mutableStateOf<String?>(null) }
    var makeTodo by rememberSaveable { mutableStateOf(false) }
    var aiBusy by remember { mutableStateOf(false) }
    var aiError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }

    val amount = amountText.toDoubleOrNull()
    val canSave = amount != null && amount > 0.0 && !saving
    val failureText = stringResource(R.string.common_operation_failed)
    val aiFailed = stringResource(R.string.quick_ai_failed)
    val aiBusyText = stringResource(R.string.quick_ai_busy)

    LaunchedEffect(smartText) {
        if (smartText.isBlank() || initialBill != null) return@LaunchedEffect
        delay(220L)
        val parsed = SmartBillParser.parse(smartText)
        if (parsed.amount != null) {
            amountText = String.format(Locale.US, "%.2f", parsed.amount)
            if (parsed.merchant.isNotBlank()) merchant = parsed.merchant
            type = parsed.type
            category = parsed.category
        }
    }

    val runAiCalculation: () -> Unit = {
        if (smartText.isBlank()) {
            onNotify(context.getString(R.string.quick_ai_need_text))
        } else if (!aiBusy) {
            aiBusy = true
            aiError = null
            saveFailed = false
            scope.launch {
                val result = runCatching {
                    LlmReviewClient.parseComplexBillWithAi(appContext, smartText)
                }
                aiBusy = false
                result.onSuccess { bill ->
                    amountText = String.format(Locale.US, "%.2f", bill.amount)
                    merchant = bill.merchant
                    type = bill.type
                    category = bill.category
                    note = bill.note
                    aiTip = bill.nazunaTip
                    suggestedTodo = bill.suggestedTodo
                    makeTodo = bill.suggestedTodo != null
                }.onFailure { error ->
                    aiError = error.message?.takeIf { it.isNotBlank() } ?: aiFailed
                }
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
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.92f)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            color = NightInk.text,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                        )
                        Text(
                            text = stringResource(R.string.quick_subtitle),
                            color = NightInk.muted,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    TextButton(onClick = onDismiss, enabled = !saving) {
                        Text(stringResource(R.string.quick_cancel), color = NightInk.muted)
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = smartText,
                    onValueChange = { smartText = it.take(1_200) },
                    label = { Text(stringResource(R.string.smart_bill_label)) },
                    placeholder = { Text(stringResource(R.string.smart_bill_placeholder)) },
                    minLines = 1,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            val pasted = clipboard?.primaryClip
                                ?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)
                                ?.coerceToText(context)
                                ?.toString()
                                ?.trim()
                                .orEmpty()
                            if (pasted.isNotBlank()) smartText = pasted.take(1_200)
                        },
                        contentPadding = PaddingValues(horizontal = 4.dp),
                    ) {
                        Text(stringResource(R.string.smart_bill_paste), color = NightInk.muted)
                    }
                    TextButton(
                        onClick = runAiCalculation,
                        enabled = !aiBusy,
                        contentPadding = PaddingValues(horizontal = 6.dp),
                    ) {
                        Text(
                            text = if (aiBusy) aiBusyText else stringResource(R.string.quick_ai_calculate),
                            color = if (aiBusy) NightInk.muted else NightInk.rose,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    if (aiBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.width(18.dp),
                            strokeWidth = 2.dp,
                            color = NightInk.rose,
                        )
                    }
                }

                if (initialHint.isNotBlank()) {
                    Text(
                        text = initialHint,
                        color = NightInk.rose,
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                        modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
                    )
                }
                if (aiTip.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.quick_ai_tip, aiTip),
                        color = NightInk.life,
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                    )
                }
                aiError?.let { error ->
                    Text(
                        text = error,
                        color = NightInk.warning,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it.take(20) },
                        label = { Text(stringResource(R.string.quick_amount)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = merchant,
                        onValueChange = { merchant = it.take(60) },
                        label = { Text(stringResource(R.string.quick_merchant)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = type == "EXPENSE",
                            onClick = { type = "EXPENSE" },
                            label = { Text(stringResource(R.string.quick_expense)) },
                        )
                        FilterChip(
                            selected = type == "INCOME",
                            onClick = { type = "INCOME" },
                            label = { Text(stringResource(R.string.quick_income)) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.quick_category),
                        color = NightInk.muted,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SmartBillParser.CATEGORIES.forEach { candidate ->
                            FilterChip(
                                selected = category == candidate,
                                onClick = { category = candidate },
                                label = { Text(candidate) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it.take(200) },
                        label = { Text(stringResource(R.string.quick_note)) },
                        minLines = 1,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    suggestedTodo?.let { todo ->
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(NightInk.work.copy(alpha = 0.09f))
                                .clickable { makeTodo = !makeTodo }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = makeTodo,
                                onCheckedChange = { makeTodo = it },
                            )
                            Text(
                                text = stringResource(R.string.quick_suggest_todo, todo),
                                color = NightInk.work,
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    if (saveFailed) {
                        Text(
                            text = failureText,
                            color = NightInk.warning,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (!canSave) return@Button
                        saving = true
                        saveFailed = false
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                runCatching {
                                    val txId = dao.insertTransaction(
                                        TransactionEntity(
                                            amount = amount!!,
                                            type = type,
                                            merchant = merchant.trim().ifBlank { "未知商户" },
                                            category = category,
                                            channel = sourceChannel,
                                            status = "CONFIRMED",
                                            timestamp = System.currentTimeMillis(),
                                        ),
                                    )
                                    if (makeTodo && !suggestedTodo.isNullOrBlank()) {
                                        try {
                                            dao.insertTodo(
                                                TodoEntity(
                                                    title = suggestedTodo!!.take(120),
                                                    domain = "LIFE",
                                                    status = "ACTIVE",
                                                    date = LocalDate.now().toString(),
                                                    priority = "MEDIUM",
                                                    firstStepHint = "",
                                                ),
                                            )
                                        } catch (error: Exception) {
                                            dao.deleteTransaction(txId)
                                            throw error
                                        }
                                    }
                                }.isSuccess
                            }
                            saving = false
                            if (ok) {
                                onNotify(context.getString(R.string.tx_saved))
                                onDismiss()
                            } else {
                                saveFailed = true
                            }
                        }
                    },
                    enabled = canSave,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (saving) {
                            stringResource(R.string.quick_saving)
                        } else {
                            stringResource(R.string.smart_confirm_entry)
                        },
                    )
                }
            }
        }
    }
}
