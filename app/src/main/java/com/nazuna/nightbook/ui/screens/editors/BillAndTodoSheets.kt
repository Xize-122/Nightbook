package com.nazuna.nightbook.ui.screens

import android.content.ClipboardManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.Ledger
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.NotificationParser
import com.nazuna.nightbook.data.SmartBillParser
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.BorderHairline
import com.nazuna.nightbook.ui.DangerCrimson
import com.nazuna.nightbook.ui.MintStatus
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.VendingCyan
import com.nazuna.nightbook.ui.BillItemTitleField
import com.nazuna.nightbook.ui.components.NightFieldLabel
import com.nazuna.nightbook.ui.components.NightInfoBanner
import com.nazuna.nightbook.ui.components.NightModalSheet
import com.nazuna.nightbook.ui.components.nightChipBorder
import com.nazuna.nightbook.ui.components.nightChipColors
import com.nazuna.nightbook.ui.components.nightPrimaryButtonColors
import com.nazuna.nightbook.ui.components.nightTextFieldColors
import com.nazuna.nightbook.ui.merchantItemTitleSuggestion
import com.nazuna.nightbook.ui.rememberLocalClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

private val AMOUNT_INPUT = Regex("\\d{0,9}(\\.\\d{0,2})?")

@Composable
internal fun TransactionEditorDialog(
    title: String,
    existing: TransactionEntity?,
    onDismiss: () -> Unit,
    onNotify: (String) -> Unit,
    initialSmartText: String = "",
    initialAmountText: String = "",
    initialMerchant: String = "",
    initialType: String = "EXPENSE",
    initialCategory: String = "其他",
    initialHint: String = "",
    showSmartAssist: Boolean = true,
    defaultChannel: String = "手动记账",
) {
    val context = LocalContext.current
    val dao = remember(context) { NightbookDatabase.get(context.applicationContext).dao() }
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }

    var smartText by rememberSaveable(existing?.id) {
        mutableStateOf(initialSmartText.take(1_200))
    }
    var appliedSmartText by rememberSaveable(existing?.id) { mutableStateOf("") }
    var amountText by rememberSaveable(existing?.id) {
        mutableStateOf(existing?.amount?.let(::editableAmount) ?: initialAmountText)
    }
    var billNote by rememberSaveable(existing?.id) { mutableStateOf(existing?.note.orEmpty()) }
    val formatter = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm")
        .withResolverStyle(ResolverStyle.STRICT)
    val zone = ZoneId.systemDefault()
    var billTime by rememberSaveable(existing?.id) {
        mutableStateOf(
            existing?.timestamp?.let { Instant.ofEpochMilli(it).atZone(zone).format(formatter) }.orEmpty(),
        )
    }
    val updatedTime = billTime.takeIf { it.isNotBlank() }?.let {
        runCatching { LocalDateTime.parse(it, formatter).atZone(zone).toInstant().toEpochMilli() }.getOrNull()
    }
    var personalText by rememberSaveable(existing?.id) {
        mutableStateOf(existing?.personalCents?.let { Ledger.yuan(it).toString() }.orEmpty())
    }
    var linkedTodo by remember { mutableStateOf<TodoEntity?>(null) }
    var enteredItemTitle by rememberSaveable(existing?.id) { mutableStateOf(existing?.itemTitle) }
    var merchant by rememberSaveable(existing?.id) { mutableStateOf(existing?.merchant ?: initialMerchant) }
    val suggestedItemTitle = merchantItemTitleSuggestion(dao, merchant, enabled = enteredItemTitle == null)
    val itemTitle = enteredItemTitle ?: suggestedItemTitle
    var type by rememberSaveable(existing?.id) {
        mutableStateOf(
            existing?.type ?: initialType.takeIf {
                it == NotificationParser.TYPE_EXPENSE || it == NotificationParser.TYPE_INCOME
            } ?: NotificationParser.TYPE_EXPENSE,
        )
    }
    var category by rememberSaveable(existing?.id) {
        mutableStateOf(
            existing?.category?.takeIf { it in SmartBillParser.CATEGORIES }
                ?: initialCategory.takeIf { it in SmartBillParser.CATEGORIES }
                ?: "其他",
        )
    }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }

    val amount = amountText.toDoubleOrNull()
    val canSave = amount != null && amount.isFinite() && amount > 0.0 && !saving
    val categories = SmartBillParser.CATEGORIES
    val parsedSmartBill = remember(smartText, existing) {
        if (existing == null && smartText.isNotBlank()) SmartBillParser.parse(smartText) else null
    }
    val savedMessage = stringResource(if (existing == null) R.string.tx_saved else R.string.tx_updated)
    val saveFailedMessage = stringResource(R.string.tx_save_failed)
    val deletedMessage = stringResource(R.string.tx_deleted)
    val deleteFailedMessage = stringResource(R.string.common_operation_failed)

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(smartText) {
        if (existing != null) return@LaunchedEffect
        if (smartText.isBlank()) {
            appliedSmartText = ""
            return@LaunchedEffect
        }
        if (smartText == appliedSmartText) return@LaunchedEffect
        val parsed = SmartBillParser.parse(smartText)
        parsed.amount?.let { amountText = editableAmount(it) }
        type = parsed.type
        if (parsed.merchant.isNotBlank()) merchant = parsed.merchant.take(60)
        if (parsed.category in SmartBillParser.CATEGORIES) category = parsed.category
        appliedSmartText = smartText
        saveFailed = false
    }

    NightModalSheet(
        title = title,
        subtitle = existing?.let { "${it.channel} · 修改后将同步更新月度统计" },
        onDismiss = onDismiss,
        dismissEnabled = !saving,
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (existing != null) {
                    OutlinedButton(
                        onClick = {
                            saving = true
                            scope.launch {
                                val deleted = runCatching {
                                    withContext(Dispatchers.IO) { dao.deleteTransaction(existing.id) }
                                }.isSuccess
                                saving = false
                                if (deleted) {
                                    onNotify(deletedMessage)
                                    onDismiss()
                                } else {
                                    onNotify(deleteFailedMessage)
                                    saveFailed = true
                                }
                            }
                        },
                        enabled = !saving,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(0.85.dp, DangerCrimson.copy(alpha = 0.45f)),
                        modifier = Modifier.weight(0.85f),
                    ) {
                        Text(stringResource(R.string.tx_delete), color = DangerCrimson)
                    }
                } else {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !saving,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(0.85.dp, BorderHairline),
                        modifier = Modifier.weight(0.85f),
                    ) {
                        Text(stringResource(R.string.quick_cancel), color = TextSecondary)
                    }
                }
                Button(
                    onClick = {
                        val entered = amountText.toDoubleOrNull() ?: return@Button
                        if (!entered.isFinite() || entered <= 0.0 || entered > 1_000_000_000.0) return@Button
                        if (billTime.isNotBlank() && updatedTime == null) {
                            saveFailed = true
                            return@Button
                        }
                        val personalCents = if (existing?.purpose != null && existing.purpose != "PERSONAL") {
                            val value = personalText.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..entered }
                            if (value == null) {
                                saveFailed = true
                                return@Button
                            }
                            Ledger.cents(value)
                        } else existing?.personalCents
                        saving = true
                        saveFailed = false
                        val rounded = Ledger.yuan(Ledger.cents(entered))
                        val merchantValue = merchant.trim().ifBlank {
                            context.getString(R.string.quick_manual_merchant)
                        }
                        scope.launch {
                            val saved = try {
                                withContext(Dispatchers.IO) {
                                    if (existing == null) {
                                        dao.insertTransaction(
                                            TransactionEntity(
                                                amount = rounded,
                                                type = type,
                                                merchant = merchantValue,
                                                itemTitle = itemTitle.trim(),
                                                category = category,
                                                channel = defaultChannel,
                                                note = billNote.trim(),
                                                status = "CONFIRMED",
                                                timestamp = updatedTime ?: System.currentTimeMillis(),
                                            ),
                                        )
                                    } else {
                                        dao.correctTransaction(
                                            existing.copy(
                                                note = billNote.trim(),
                                                timestamp = if (existing.timestamp.let {
                                                        Instant.ofEpochMilli(it).atZone(zone).format(formatter)
                                                    } == billTime
                                                ) existing.timestamp else updatedTime ?: existing.timestamp,
                                                personalCents = personalCents,
                                                amount = rounded,
                                                type = type,
                                                merchant = merchantValue,
                                                itemTitle = itemTitle.trim(),
                                                category = category,
                                            ),
                                        )
                                    }
                                }
                                true
                            } catch (_: Exception) {
                                false
                            }
                            if (saved) {
                                onNotify(savedMessage)
                                onDismiss()
                            } else {
                                saving = false
                                saveFailed = true
                            }
                        }
                    },
                    enabled = canSave,
                    shape = RoundedCornerShape(14.dp),
                    colors = nightPrimaryButtonColors(BeerGold),
                    modifier = Modifier.weight(1.3f),
                ) {
                    Text(
                        text = if (saving) {
                            stringResource(R.string.quick_saving)
                        } else if (existing == null) {
                            stringResource(R.string.smart_confirm_entry)
                        } else {
                            stringResource(R.string.common_save)
                        },
                    )
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (existing == null && initialHint.isNotBlank()) {
                NightInfoBanner(text = initialHint, accent = NeonRose)
            }
            if (showSmartAssist && existing == null) {
                OutlinedTextField(
                    value = smartText,
                    onValueChange = { candidate ->
                        smartText = candidate.take(1_200)
                        saveFailed = false
                    },
                    label = { Text(stringResource(R.string.smart_bill_label)) },
                    placeholder = { Text(stringResource(R.string.smart_bill_placeholder)) },
                    minLines = 1,
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    colors = nightTextFieldColors(NazunaViolet),
                    trailingIcon = {
                        TextButton(
                            onClick = {
                                val clipboard = context.getSystemService(ClipboardManager::class.java)
                                val item = clipboard?.primaryClip
                                    ?.takeIf { it.itemCount > 0 }
                                    ?.getItemAt(0)
                                val pasted = item?.coerceToText(context)?.toString()?.trim().orEmpty()
                                if (pasted.isNotBlank()) {
                                    smartText = pasted.take(1_200)
                                    saveFailed = false
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.smart_bill_paste),
                                color = NazunaViolet,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (smartText.isNotBlank()) {
                    Text(
                        text = if (parsedSmartBill?.amount != null) {
                            stringResource(R.string.smart_bill_recognized)
                        } else {
                            stringResource(R.string.smart_bill_need_amount)
                        },
                        color = if (parsedSmartBill?.amount != null) MintStatus else TextSecondary,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = type == NotificationParser.TYPE_EXPENSE,
                    onClick = { type = NotificationParser.TYPE_EXPENSE },
                    label = { Text(stringResource(R.string.quick_expense)) },
                    shape = RoundedCornerShape(10.dp),
                    colors = nightChipColors(BeerGold),
                    border = nightChipBorder(type == NotificationParser.TYPE_EXPENSE, BeerGold),
                )
                FilterChip(
                    selected = type == NotificationParser.TYPE_INCOME,
                    onClick = { type = NotificationParser.TYPE_INCOME },
                    label = { Text(stringResource(R.string.quick_income)) },
                    shape = RoundedCornerShape(10.dp),
                    colors = nightChipColors(MintStatus),
                    border = nightChipBorder(type == NotificationParser.TYPE_INCOME, MintStatus),
                )
            }

            OutlinedTextField(
                value = amountText,
                onValueChange = { candidate ->
                    if (candidate.length <= 12 && AMOUNT_INPUT.matches(candidate)) {
                        amountText = candidate
                        saveFailed = false
                    }
                },
                label = { Text(stringResource(R.string.quick_amount)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(14.dp),
                colors = nightTextFieldColors(BeerGold),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )
            BillItemTitleField(
                title = itemTitle,
                onChange = { candidate -> enteredItemTitle = candidate },
                dao = dao,
            )
            OutlinedTextField(
                value = merchant,
                onValueChange = { merchant = it.take(60) },
                label = { Text(stringResource(R.string.quick_merchant)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = nightTextFieldColors(BeerGold),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = billNote,
                onValueChange = { billNote = it },
                label = { Text("备注") },
                shape = RoundedCornerShape(14.dp),
                colors = nightTextFieldColors(NazunaViolet),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = billTime,
                onValueChange = { billTime = it },
                label = { Text("交易时间 yyyy-MM-dd HH:mm") },
                supportingText = { Text("留空时保留原交易时间，新账单使用保存时刻") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = nightTextFieldColors(NazunaViolet),
                modifier = Modifier.fillMaxWidth(),
            )

            existing?.let { bill ->
                if (bill.purpose != "PERSONAL") {
                    OutlinedTextField(
                        value = personalText,
                        onValueChange = { personalText = it },
                        label = { Text("个人承担金额") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = nightTextFieldColors(VendingCyan),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    var recovered by remember(bill.id) { mutableStateOf(0L) }
                    LaunchedEffect(bill.id) {
                        recovered = dao.settlements(bill.id).sumOf { Ledger.cents(it.amount) }
                    }
                    NightInfoBanner(
                        text = "待收 ¥${Ledger.yuan((Ledger.receivable(bill) - recovered).coerceAtLeast(0))} · 已收 ¥${Ledger.yuan(recovered)}",
                        accent = VendingCyan,
                    )
                }
                var tasks by remember(bill.id) { mutableStateOf<List<TodoEntity>>(emptyList()) }
                LaunchedEffect(bill.id) { tasks = dao.todosForTransaction(bill.id) }
                tasks.forEach { task ->
                    TextButton(
                        onClick = { linkedTodo = task },
                        contentPadding = PaddingValues(0.dp),
                    ) { Text("关联待办 · ${task.title}", color = NazunaViolet) }
                }
            }

            NightFieldLabel(stringResource(R.string.quick_category))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                categories.forEach { option ->
                    val active = category == option
                    FilterChip(
                        selected = active,
                        onClick = { category = option },
                        label = { Text(option) },
                        shape = RoundedCornerShape(10.dp),
                        colors = nightChipColors(BeerGold),
                        border = nightChipBorder(active, BeerGold),
                    )
                }
            }

            if (saveFailed) {
                NightInfoBanner(text = saveFailedMessage, accent = DangerCrimson)
            }
            Spacer(Modifier.height(4.dp))
        }
    }

    linkedTodo?.let { task ->
        TodoEditorDialog(task, task.date, task.domain, onDismiss = { linkedTodo = null }, onNotify = onNotify)
    }
}

@Composable
internal fun TodoEditorDialog(
    existing: TodoEntity?,
    date: String,
    initialDomain: String,
    onDismiss: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val context = LocalContext.current
    val dao = remember(context) { NightbookDatabase.get(context.applicationContext).dao() }
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }

    var title by rememberSaveable(existing?.id) { mutableStateOf(existing?.title.orEmpty()) }
    val today = rememberLocalClock().toLocalDate()
    var selectedDate by rememberSaveable(existing?.id, date) {
        mutableStateOf(existing?.date ?: date.ifBlank { today.toString() })
    }
    var parent by remember { mutableStateOf<TodoEntity?>(null) }
    var linkedBill by remember { mutableStateOf<TransactionEntity?>(null) }
    var domain by rememberSaveable(existing?.id) {
        mutableStateOf(existing?.domain ?: initialDomain)
    }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }

    val canSave = title.isNotBlank() && !saving
    val savedMessage = stringResource(if (existing == null) R.string.home_todo_saved else R.string.home_todo_updated)
    val failureMessage = stringResource(R.string.common_operation_failed)
    val deletedMessage = stringResource(R.string.home_todo_deleted)
    var confirmDelete by rememberSaveable(existing?.id) { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    NightModalSheet(
        title = stringResource(
            if (existing == null) R.string.todo_dialog_add_title else R.string.todo_dialog_edit_title,
        ),
        onDismiss = onDismiss,
        dismissEnabled = !saving,
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (existing != null) {
                    OutlinedButton(
                        onClick = { confirmDelete = true },
                        enabled = !saving,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(0.85.dp, DangerCrimson.copy(alpha = 0.45f)),
                        modifier = Modifier.weight(0.85f),
                    ) {
                        Text(stringResource(R.string.todo_delete), color = DangerCrimson)
                    }
                } else {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !saving,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(0.85.dp, BorderHairline),
                        modifier = Modifier.weight(0.85f),
                    ) {
                        Text(stringResource(R.string.quick_cancel), color = TextSecondary)
                    }
                }
                Button(
                    onClick = {
                        if (title.isBlank()) return@Button
                        saving = true
                        saveFailed = false
                        scope.launch {
                            val saved = try {
                                withContext(Dispatchers.IO) {
                                    if (existing == null) {
                                        dao.insertTodo(
                                            TodoEntity(
                                                title = title.trim(),
                                                domain = domain,
                                                status = "ACTIVE",
                                                date = selectedDate,
                                            ),
                                        )
                                    } else {
                                        dao.updateTodo(
                                            existing.copy(
                                                title = title.trim(),
                                                domain = domain,
                                                date = selectedDate,
                                            ),
                                        )
                                    }
                                }
                                true
                            } catch (_: Exception) {
                                false
                            }
                            if (saved) {
                                onNotify(savedMessage)
                                onDismiss()
                            } else {
                                saving = false
                                saveFailed = true
                            }
                        }
                    },
                    enabled = canSave,
                    shape = RoundedCornerShape(14.dp),
                    colors = nightPrimaryButtonColors(NazunaViolet),
                    modifier = Modifier.weight(1.3f),
                ) {
                    Text(
                        text = if (saving) {
                            stringResource(R.string.quick_saving)
                        } else {
                            stringResource(if (existing == null) R.string.quick_save else R.string.common_save)
                        },
                    )
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 500.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (existing?.parentId != null || existing?.transactionId != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    existing.parentId?.let { id ->
                        TextButton(
                            onClick = { scope.launch { parent = dao.todo(id) } },
                            contentPadding = PaddingValues(0.dp),
                        ) { Text("打开原任务", color = NazunaViolet) }
                    }
                    existing.transactionId?.let { id ->
                        TextButton(
                            onClick = { scope.launch { linkedBill = dao.transaction(id) } },
                            contentPadding = PaddingValues(0.dp),
                        ) { Text("打开关联账单", color = BeerGold) }
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { candidate ->
                    title = candidate.take(120)
                    saveFailed = false
                },
                label = { Text(stringResource(R.string.todo_dialog_title_label)) },
                singleLine = false,
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                colors = nightTextFieldColors(NazunaViolet),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )

            TodoDateChoices(today, selectedDate) { selectedDate = it }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                NightFieldLabel(stringResource(R.string.todo_dialog_domain_label))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = domain == DOMAIN_WORK,
                        onClick = { domain = DOMAIN_WORK },
                        label = { Text(stringResource(R.string.tag_work)) },
                        shape = RoundedCornerShape(10.dp),
                        colors = nightChipColors(NazunaViolet),
                        border = nightChipBorder(domain == DOMAIN_WORK, NazunaViolet),
                    )
                    FilterChip(
                        selected = domain == DOMAIN_LIFE,
                        onClick = { domain = DOMAIN_LIFE },
                        label = { Text(stringResource(R.string.tag_life)) },
                        shape = RoundedCornerShape(10.dp),
                        colors = nightChipColors(NeonRose),
                        border = nightChipBorder(domain == DOMAIN_LIFE, NeonRose),
                    )
                }
            }

            if (saveFailed) {
                NightInfoBanner(text = failureMessage, accent = DangerCrimson)
            }
        }
    }

    if (confirmDelete && existing != null) {
        DeleteConfirmationDialog(
            title = "删除待办",
            message = "删除「${existing.title}」及它的子步骤？",
            onDismiss = { confirmDelete = false },
            delete = { dao.deleteTodoWithChildren(existing.id) },
            onDeleted = {
                confirmDelete = false
                onNotify(deletedMessage)
                onDismiss()
            },
        )
    }
    parent?.let { task ->
        TodoEditorDialog(task, task.date, task.domain, onDismiss = { parent = null }, onNotify = onNotify)
    }
    linkedBill?.let { bill ->
        TransactionEditorDialog("关联账单", bill, onDismiss = { linkedBill = null }, onNotify = onNotify)
    }
}

private fun editableAmount(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString()
    else String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
