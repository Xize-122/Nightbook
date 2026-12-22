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
import androidx.compose.runtime.collectAsState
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
import com.nazuna.nightbook.data.Ledger
import com.nazuna.nightbook.data.paymentReferenceKey
import com.nazuna.nightbook.data.SmartBillParser
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.RecognizedBill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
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
    screenshotUri: String? = null,
    onRetryImage: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val dao = remember(appContext) { NightbookDatabase.get(appContext).dao() }
    val scope = rememberCoroutineScope()

    var smartText by rememberSaveable { mutableStateOf(initialSeed) }
    val parsed = remember(smartText, initialBill) {
        if (initialBill == null && smartText.isNotBlank()) {
            SmartBillParser.parse(smartText).takeIf { it.amount != null }
        } else null
    }
    var enteredAmount by rememberSaveable { mutableStateOf<String?>(null) }
    var enteredItemTitle by rememberSaveable { mutableStateOf<String?>(null) }
    var enteredMerchant by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedType by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    val amountText = enteredAmount
        ?: (initialBill?.amount?.takeIf { it > 0.0 } ?: parsed?.amount)?.let { String.format(Locale.US, "%.2f", it) }
        ?: ""
    val merchant = enteredMerchant ?: initialBill?.merchant ?: parsed?.merchant.orEmpty()
    val suggestedTitle = merchantItemTitleSuggestion(dao, merchant, enabled = enteredItemTitle == null)
    val itemTitle = enteredItemTitle ?: suggestedTitle
    val type = selectedType ?: initialBill?.type ?: parsed?.type ?: "EXPENSE"
    val category = selectedCategory
        ?: initialBill?.category?.takeIf { it in SmartBillParser.CATEGORIES }
        ?: parsed?.category
        ?: "其他"
    var note by rememberSaveable { mutableStateOf(initialBill?.note.orEmpty()) }
    var aiTip by rememberSaveable { mutableStateOf(initialBill?.nazunaTip.orEmpty()) }
    var suggestedTodo by rememberSaveable { mutableStateOf(initialBill?.suggestedAction) }
    var makeTodo by rememberSaveable { mutableStateOf(false) }
    var actionDate by rememberSaveable { mutableStateOf("") }
    var actionDetails by rememberSaveable { mutableStateOf("") }
    var dateTime by rememberSaveable { mutableStateOf(initialBill?.occurredAt.orEmpty().replace('T', ' ')) }
    var status by rememberSaveable { mutableStateOf(if (initialBill == null || initialBill.status == "PAID") "CONFIRMED" else "PENDING") }
    var purpose by rememberSaveable { mutableStateOf("PERSONAL") }
    var shares by rememberSaveable { mutableStateOf("3") }
    var personalAmount by rememberSaveable { mutableStateOf("") }
    var mergeId by rememberSaveable { mutableStateOf<Long?>(null) }
    var settlesId by rememberSaveable { mutableStateOf<Long?>(null) }
    val draftKey = rememberSaveable { "draft:" + UUID.randomUUID().toString() }
    val receivables by remember(dao) { dao.observeReceivables() }.collectAsState(initial = emptyList())
    val pending by remember(dao) { dao.observePendingTransactions() }.collectAsState(initial = emptyList())
    val paymentKey = initialBill?.provider?.let { paymentReferenceKey(it, initialBill.paymentReference) }
    val receipt by remember(dao, paymentKey) { dao.observeReceipt(paymentKey.orEmpty()) }.collectAsState(initial = null)
    val zone = ZoneId.systemDefault()
    var aiBusy by remember { mutableStateOf(false) }
    var aiError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }

    val amount = amountText.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 && it <= 1_000_000_000.0 }
    val timestamp = dateTime.trim().takeIf { it.isNotEmpty() }?.let {
        runCatching { LocalDateTime.parse(it, DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm")
            .withResolverStyle(java.time.format.ResolverStyle.STRICT)).atZone(zone).toInstant().toEpochMilli() }.getOrNull()
    }
    val todoDate = actionDate.trim().takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val pickedTime = timestamp ?: System.currentTimeMillis()
    val fallbackMatches = pending.filter { row ->
        amount != null && row.type == type && Ledger.cents(row.amount) == Ledger.cents(amount) &&
            kotlin.math.abs(row.timestamp - pickedTime) <= 30 * 60 * 1000L
    }
    val matching = receipt?.let(::listOf) ?: fallbackMatches.sortedByDescending {
        (if (it.merchant.equals(merchant.trim(), ignoreCase = true)) 2 else 0) +
            (if (it.channel == initialBill?.provider) 1 else 0)
    }
    val total = amount?.let(Ledger::cents)
    val customPersonal = personalAmount.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull()
        ?.takeIf { total != null && it.isFinite() && it >= 0 && it <= Ledger.yuan(total) }
        ?.let(Ledger::cents)
    val personal = total?.let { cents ->
        when {
            type != "EXPENSE" || purpose == "PERSONAL" -> null
            purpose == "SPLIT" -> customPersonal ?: shares.toIntOrNull()?.takeIf { it in 2..999 }?.let { Ledger.share(cents, it) }
            personalAmount.isBlank() -> 0L
            else -> customPersonal
        }
    }
    val invalidPersonalInput = type == "EXPENSE" && purpose != "PERSONAL" &&
        personalAmount.isNotBlank() && customPersonal == null
    val canSave = total != null && total > 0 && !saving && (dateTime.isBlank() || timestamp != null) &&
        (type != "EXPENSE" || purpose == "PERSONAL" || personal != null) &&
        (receipt == null || mergeId != null) &&
        (!makeTodo || (!suggestedTodo.isNullOrBlank() && (actionDate.isBlank() || todoDate != null)))
    val failureText = stringResource(R.string.common_operation_failed)
    val aiFailed = stringResource(R.string.quick_ai_failed)
    val aiBusyText = stringResource(R.string.quick_ai_busy)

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
                    enteredAmount = String.format(Locale.US, "%.2f", bill.amount)
                    enteredMerchant = bill.merchant
                    selectedType = bill.type
                    selectedCategory = bill.category
                    note = bill.note
                    aiTip = bill.nazunaTip
                    purpose = if (bill.type == "EXPENSE") bill.purpose else "PERSONAL"
                    personalAmount = bill.personalAmount?.let { String.format(Locale.US, "%.2f", it) }.orEmpty()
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
                        onValueChange = { enteredAmount = it.take(20) },
                        label = { Text(stringResource(R.string.quick_amount)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    BillItemTitleField(
                        title = itemTitle,
                        onChange = { enteredItemTitle = it },
                        dao = dao,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = merchant,
                        onValueChange = { enteredMerchant = it.take(60) },
                        label = { Text(stringResource(R.string.quick_merchant)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = type == "EXPENSE",
                            onClick = { selectedType = "EXPENSE" },
                            label = { Text(stringResource(R.string.quick_expense)) },
                        )
                        FilterChip(
                            selected = type == "INCOME",
                            onClick = { selectedType = "INCOME" },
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
                                onClick = { selectedCategory = candidate },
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
                    onRetryImage?.let { retry ->
                        TextButton(onClick = retry) { Text("查看原图、裁剪或重试") }
                    }
                    OutlinedTextField(dateTime, { dateTime = it; mergeId = null }, singleLine = true,
                        label = { Text("交易时间 yyyy-MM-dd HH:mm") },
                        supportingText = { Text("留空按保存时刻") }, modifier = Modifier.fillMaxWidth())
                    if (initialBill != null) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(status == "PENDING", { status = "PENDING" }, { Text("待核实") })
                            FilterChip(status == "CONFIRMED", { status = "CONFIRMED" }, { Text("确认成功交易") })
                            FilterChip(status == "IGNORED", { status = "IGNORED" }, { Text("失败／忽略") })
                        }
                    }
                    if (type == "EXPENSE") {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("PERSONAL" to "个人消费", "SPLIT" to "AA 垫付",
                                "REIMBURSEMENT" to "待报销", "REFUND" to "退款跟进").forEach { (value, label) ->
                                FilterChip(purpose == value, { purpose = value }, { Text(label) })
                            }
                        }
                        if (purpose == "SPLIT") {
                            OutlinedTextField(
                                value = shares,
                                onValueChange = { shares = it; personalAmount = "" },
                                label = { Text("均摊人数（含自己）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = personalAmount,
                                onValueChange = { personalAmount = it },
                                label = { Text("或直接填个人承担金额（留空按人数均摊）") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else if (purpose != "PERSONAL") {
                            OutlinedTextField(
                                value = personalAmount,
                                onValueChange = { personalAmount = it },
                                label = { Text("个人承担金额（留空默认 0 元全额待收）") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (invalidPersonalInput) {
                            Text(
                                text = "个人承担金额需在 0 至总金额之间",
                                color = NightInk.warning,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        if (personal != null) {
                            Text("个人承担 ¥${Ledger.yuan(personal)} · 待收 ¥${Ledger.yuan(total - personal)}")
                        }
                    } else if (receivables.isNotEmpty()) {
                        Text("关联核销（可选）", color = NightInk.text)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            receivables.forEach { row ->
                                FilterChip(settlesId == row.id, { settlesId = row.id.takeUnless { it == settlesId } },
                                    { Text("${row.merchant} ¥${row.amount}") })
                            }
                        }
                    }
                    if (screenshotUri != null && matching.isNotEmpty()) {
                        Text(if (receipt != null) "有相同支付渠道和交易单号的账单，请核对后选择。"
                            else "相同金额与方向，交易时间相差不超过 30 分钟。请核对商户和渠道。", color = NightInk.muted)
                        if (receipt == null) TextButton(onClick = { mergeId = null }) {
                            Text(if (mergeId == null) "另存一笔 · 已选" else "另存一笔")
                        }
                        matching.forEach { row ->
                            FilterChip(mergeId == row.id, { mergeId = row.id }, {
                                Text("补充 ${row.merchant} · ${row.channel} · ¥${row.amount}")
                            })
                        }
                    }
                    if (suggestedTodo.isNullOrBlank() && !makeTodo) {
                        TextButton(onClick = { makeTodo = true }) { Text("添加后续待办") }
                    }
                    if (makeTodo) {
                        OutlinedTextField(suggestedTodo.orEmpty(), { suggestedTodo = it }, label = { Text("后续事项") })
                        OutlinedTextField(actionDetails, { actionDetails = it }, label = { Text("对象与金额（可选）") })
                        OutlinedTextField(actionDate, { actionDate = it }, label = { Text("日期 yyyy-MM-dd（可选）") })
                        TextButton(onClick = { makeTodo = false }) { Text("仅保存账单") }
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
                                    dao.saveBillWithTodo(
                                        TransactionEntity(
                                            amount = Ledger.yuan(requireNotNull(total)), type = type,
                                            merchant = merchant.trim().ifBlank { "未知商户" }, category = category,
                                            channel = initialBill?.provider ?: sourceChannel, status = status, timestamp = pickedTime,
                                            note = note.trim(), purpose = if (type == "EXPENSE") purpose else "PERSONAL",
                                            personalCents = personal, settlesId = settlesId.takeIf { type == "INCOME" },
                                            sourceKey = paymentKey ?: screenshotUri?.let { "screenshot:$it" } ?: draftKey,
                                            itemTitle = itemTitle.trim(),
                                        ),
                                        todo = suggestedTodo?.takeIf { makeTodo && it.isNotBlank() }?.let {
                                            TodoEntity(title = it.take(120), domain = "LIFE", status = "ACTIVE",
                                                date = todoDate?.toString() ?: "", firstStepHint = actionDetails.trim())
                                        },
                                        mergeId = mergeId?.takeIf { candidate -> matching.any { it.id == candidate } },
                                        screenshotUri = screenshotUri,
                                    )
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
                            if (makeTodo) "保存并添加待办" else "仅保存账单"
                        },
                    )
                }
            }
        }
    }
}
