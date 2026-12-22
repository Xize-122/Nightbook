package com.nazuna.nightbook.ui

import android.content.ClipboardManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentPaste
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.Ledger
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.SmartBillParser
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.data.paymentReferenceKey
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.RecognizedBill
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
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * Unified nocturnal ModalBottomSheet for fast bill entry, AI split/net calculation,
 * screenshot confirmation, and linked AA/reimbursement todo creation.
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
        runCatching {
            LocalDateTime.parse(
                it,
                DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm")
                    .withResolverStyle(java.time.format.ResolverStyle.STRICT),
            ).atZone(zone).toInstant().toEpochMilli()
        }.getOrNull()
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

    NightModalSheet(
        title = title,
        subtitle = stringResource(R.string.quick_subtitle),
        onDismiss = onDismiss,
        dismissEnabled = !saving,
        footer = {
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
                                        amount = Ledger.yuan(requireNotNull(total)),
                                        type = type,
                                        merchant = merchant.trim().ifBlank { "未知商户" },
                                        category = category,
                                        channel = initialBill?.provider ?: sourceChannel,
                                        status = status,
                                        timestamp = pickedTime,
                                        note = note.trim(),
                                        purpose = if (type == "EXPENSE") purpose else "PERSONAL",
                                        personalCents = personal,
                                        settlesId = settlesId.takeIf { type == "INCOME" },
                                        sourceKey = paymentKey ?: screenshotUri?.let { "screenshot:$it" } ?: draftKey,
                                        itemTitle = itemTitle.trim(),
                                    ),
                                    todo = suggestedTodo?.takeIf { makeTodo && it.isNotBlank() }?.let {
                                        TodoEntity(
                                            title = it.take(120),
                                            domain = "LIFE",
                                            status = "ACTIVE",
                                            date = todoDate?.toString() ?: "",
                                            firstStepHint = actionDetails.trim(),
                                        )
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
                shape = RoundedCornerShape(14.dp),
                colors = nightPrimaryButtonColors(BeerGold),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text(
                    text = if (saving) {
                        stringResource(R.string.quick_saving)
                    } else if (makeTodo) {
                        "保存并添加待办"
                    } else {
                        "仅保存账单"
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceElevated.copy(alpha = 0.72f),
                border = BorderStroke(0.75.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = smartText,
                        onValueChange = { smartText = it.take(1_200) },
                        label = { Text(stringResource(R.string.smart_bill_label)) },
                        placeholder = { Text(stringResource(R.string.smart_bill_placeholder)) },
                        minLines = 1,
                        maxLines = 3,
                        shape = RoundedCornerShape(12.dp),
                        colors = nightTextFieldColors(NazunaViolet),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Icon(Icons.Outlined.ContentPaste, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.smart_bill_paste), color = TextSecondary)
                        }
                        TextButton(
                            onClick = runAiCalculation,
                            enabled = !aiBusy,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = if (aiBusy) TextMuted else NeonRose, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (aiBusy) aiBusyText else stringResource(R.string.quick_ai_calculate),
                                color = if (aiBusy) TextMuted else NeonRose,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (aiBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = NeonRose,
                            )
                        }
                    }
                }
            }

            if (initialHint.isNotBlank()) NightInfoBanner(text = initialHint, accent = NeonRose)
            if (aiTip.isNotBlank()) NightInfoBanner(text = stringResource(R.string.quick_ai_tip, aiTip), accent = NazunaViolet)
            aiError?.let { error -> NightInfoBanner(text = error, accent = DangerCrimson) }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = type == "EXPENSE",
                    onClick = { selectedType = "EXPENSE" },
                    label = { Text(stringResource(R.string.quick_expense)) },
                    shape = RoundedCornerShape(10.dp),
                    colors = nightChipColors(BeerGold),
                    border = nightChipBorder(type == "EXPENSE", BeerGold),
                )
                FilterChip(
                    selected = type == "INCOME",
                    onClick = { selectedType = "INCOME" },
                    label = { Text(stringResource(R.string.quick_income)) },
                    shape = RoundedCornerShape(10.dp),
                    colors = nightChipColors(MintStatus),
                    border = nightChipBorder(type == "INCOME", MintStatus),
                )
            }

            OutlinedTextField(
                value = amountText,
                onValueChange = { enteredAmount = it.take(20) },
                label = { Text(stringResource(R.string.quick_amount)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(14.dp),
                colors = nightTextFieldColors(BeerGold),
                modifier = Modifier.fillMaxWidth(),
            )
            BillItemTitleField(
                title = itemTitle,
                onChange = { enteredItemTitle = it },
                dao = dao,
            )
            OutlinedTextField(
                value = merchant,
                onValueChange = { enteredMerchant = it.take(60) },
                label = { Text(stringResource(R.string.quick_merchant)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = nightTextFieldColors(BeerGold),
                modifier = Modifier.fillMaxWidth(),
            )

            NightFieldLabel(stringResource(R.string.quick_category))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SmartBillParser.CATEGORIES.forEach { candidate ->
                    val active = category == candidate
                    FilterChip(
                        selected = active,
                        onClick = { selectedCategory = candidate },
                        label = { Text(candidate) },
                        shape = RoundedCornerShape(10.dp),
                        colors = nightChipColors(BeerGold),
                        border = nightChipBorder(active, BeerGold),
                    )
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(200) },
                label = { Text(stringResource(R.string.quick_note)) },
                minLines = 1,
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                colors = nightTextFieldColors(NazunaViolet),
                modifier = Modifier.fillMaxWidth(),
            )

            suggestedTodo?.let { todo ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(NazunaViolet.copy(alpha = 0.10f))
                        .clickable { makeTodo = !makeTodo }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = makeTodo, onCheckedChange = { makeTodo = it })
                    Text(
                        text = stringResource(R.string.quick_suggest_todo, todo),
                        color = NazunaViolet,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            onRetryImage?.let { retry ->
                TextButton(onClick = retry, contentPadding = PaddingValues(horizontal = 0.dp)) {
                    Text("查看原图、裁剪或重试", color = VendingCyan)
                }
            }

            OutlinedTextField(
                value = dateTime,
                onValueChange = { dateTime = it; mergeId = null },
                singleLine = true,
                label = { Text("交易时间 yyyy-MM-dd HH:mm") },
                supportingText = { Text("留空按保存时刻") },
                shape = RoundedCornerShape(14.dp),
                colors = nightTextFieldColors(NazunaViolet),
                modifier = Modifier.fillMaxWidth(),
            )

            if (initialBill != null) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("PENDING" to "待核实", "CONFIRMED" to "确认成功交易", "IGNORED" to "失败／忽略").forEach { (value, label) ->
                        FilterChip(
                            selected = status == value,
                            onClick = { status = value },
                            label = { Text(label) },
                            shape = RoundedCornerShape(10.dp),
                            colors = nightChipColors(NazunaViolet),
                            border = nightChipBorder(status == value, NazunaViolet),
                        )
                    }
                }
            }

            if (type == "EXPENSE") {
                NightFieldLabel("支出归属")
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        "PERSONAL" to "个人消费",
                        "SPLIT" to "AA 垫付",
                        "REIMBURSEMENT" to "待报销",
                        "REFUND" to "退款跟进",
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = purpose == value,
                            onClick = { purpose = value },
                            label = { Text(label) },
                            shape = RoundedCornerShape(10.dp),
                            colors = nightChipColors(VendingCyan),
                            border = nightChipBorder(purpose == value, VendingCyan),
                        )
                    }
                }
                if (purpose == "SPLIT") {
                    OutlinedTextField(
                        value = shares,
                        onValueChange = { shares = it; personalAmount = "" },
                        label = { Text("均摊人数（含自己）") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = nightTextFieldColors(VendingCyan),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = personalAmount,
                        onValueChange = { personalAmount = it },
                        label = { Text("或直接填个人承担金额（留空按人数均摊）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp),
                        colors = nightTextFieldColors(VendingCyan),
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else if (purpose != "PERSONAL") {
                    OutlinedTextField(
                        value = personalAmount,
                        onValueChange = { personalAmount = it },
                        label = { Text("个人承担金额（留空默认 0 元全额待收）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp),
                        colors = nightTextFieldColors(VendingCyan),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (invalidPersonalInput) {
                    Text(
                        text = "个人承担金额需在 0 至总金额之间",
                        color = DangerCrimson,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                if (personal != null) {
                    NightInfoBanner(
                        text = "个人承担 ¥${Ledger.yuan(personal)} · 待收 ¥${Ledger.yuan(total - personal)}",
                        accent = VendingCyan,
                    )
                }
            } else if (receivables.isNotEmpty()) {
                NightFieldLabel("关联核销（可选）")
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    receivables.forEach { row ->
                        val active = settlesId == row.id
                        FilterChip(
                            selected = active,
                            onClick = { settlesId = row.id.takeUnless { it == settlesId } },
                            label = { Text("${row.merchant} ¥${row.amount}") },
                            shape = RoundedCornerShape(10.dp),
                            colors = nightChipColors(MintStatus),
                            border = nightChipBorder(active, MintStatus),
                        )
                    }
                }
            }

            if (screenshotUri != null && matching.isNotEmpty()) {
                NightInfoBanner(
                    text = if (receipt != null) {
                        "有相同支付渠道和交易单号的账单，请核对后选择。"
                    } else {
                        "相同金额与方向，交易时间相差不超过 30 分钟。请核对商户和渠道。"
                    },
                    accent = BeerGold,
                )
                if (receipt == null) {
                    TextButton(onClick = { mergeId = null }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                        Text(if (mergeId == null) "另存一笔 · 已选" else "另存一笔", color = NazunaViolet)
                    }
                }
                matching.forEach { row ->
                    FilterChip(
                        selected = mergeId == row.id,
                        onClick = { mergeId = row.id },
                        label = { Text("补充 ${row.merchant} · ${row.channel} · ¥${row.amount}") },
                        shape = RoundedCornerShape(10.dp),
                        colors = nightChipColors(BeerGold),
                        border = nightChipBorder(mergeId == row.id, BeerGold),
                    )
                }
            }

            if (suggestedTodo.isNullOrBlank() && !makeTodo) {
                TextButton(onClick = { makeTodo = true }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                    Text("+ 添加后续待办", color = NazunaViolet)
                }
            }
            if (makeTodo) {
                OutlinedTextField(
                    value = suggestedTodo.orEmpty(),
                    onValueChange = { suggestedTodo = it },
                    label = { Text("后续事项") },
                    shape = RoundedCornerShape(14.dp),
                    colors = nightTextFieldColors(NazunaViolet),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = actionDetails,
                    onValueChange = { actionDetails = it },
                    label = { Text("对象与金额（可选）") },
                    shape = RoundedCornerShape(14.dp),
                    colors = nightTextFieldColors(NazunaViolet),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = actionDate,
                    onValueChange = { actionDate = it },
                    label = { Text("日期 yyyy-MM-dd（可选）") },
                    shape = RoundedCornerShape(14.dp),
                    colors = nightTextFieldColors(NazunaViolet),
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = { makeTodo = false }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                    Text("仅保存账单", color = TextSecondary)
                }
            }

            if (saveFailed) {
                NightInfoBanner(text = failureText, accent = DangerCrimson)
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
