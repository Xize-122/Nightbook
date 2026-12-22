package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AgentModel
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.review.ApiUsageTracker
import com.nazuna.nightbook.review.BloodBankVoice
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.SummaryScheduler
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.BorderHairline
import com.nazuna.nightbook.ui.BorderSubtle
import com.nazuna.nightbook.ui.DangerCrimson
import com.nazuna.nightbook.ui.MintStatus
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.SurfaceElevated
import com.nazuna.nightbook.ui.TextMuted
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.VendingCyan
import com.nazuna.nightbook.ui.components.NightDivider
import com.nazuna.nightbook.ui.components.NightFieldLabel
import com.nazuna.nightbook.ui.components.NightSettingToggleRow
import com.nazuna.nightbook.ui.components.nightChipBorder
import com.nazuna.nightbook.ui.components.nightChipColors
import com.nazuna.nightbook.ui.components.nightPrimaryButtonColors
import com.nazuna.nightbook.ui.components.nightTextFieldColors
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
internal fun SettingsModelsTab(
    permissionRefreshTick: Int,
    restoreRevision: Int,
    onNotify: (String) -> Unit,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val prefs = remember(appContext) { AppPrefs(appContext) }
    val scope = rememberCoroutineScope()

    var baseUrl by rememberSaveable(restoreRevision) { mutableStateOf(prefs.apiBaseUrl) }
    var apiKey by remember(restoreRevision) { mutableStateOf(prefs.apiKey) }
    var modelPool by remember(restoreRevision) { mutableStateOf(prefs.modelPool) }
    var activeModelId by remember(restoreRevision) { mutableStateOf(prefs.activeModelId) }
    var manualModelId by rememberSaveable { mutableStateOf("") }
    var fetchingModels by remember { mutableStateOf(false) }
    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var fetchedSelected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var balanceBusy by remember { mutableStateOf(false) }
    var displayBalance by remember(restoreRevision) { mutableStateOf(prefs.lastKnownBalance.takeIf { it >= 0.0 }) }
    var budgetText by rememberSaveable(restoreRevision) {
        mutableStateOf(String.format(Locale.US, "%.2f", prefs.monthlyBudgetYuan))
    }
    var budgetGuardEnabled by remember(restoreRevision) { mutableStateOf(prefs.autoAiBudgetGuardEnabled) }
    var dailyAutoLimit by remember(restoreRevision) { mutableIntStateOf(prefs.dailyAutoCallLimit) }
    var billingRevision by remember { mutableIntStateOf(0) }
    var tokenInput by remember(restoreRevision) { mutableLongStateOf(prefs.monthlyInputTokens) }
    var tokenOutput by remember(restoreRevision) { mutableLongStateOf(prefs.monthlyOutputTokens) }

    fun saveAiConfig() {
        prefs.saveModelConnection(baseUrl, apiKey)
        baseUrl = prefs.apiBaseUrl
        modelPool = prefs.modelPool
        activeModelId = prefs.activeModelId
        billingRevision++
        SummaryScheduler.scheduleNext(appContext)
        onNotify(context.getString(R.string.settings_config_saved))
    }

    fun fetchModels() {
        if (fetchingModels) return
        saveAiConfig()
        if (apiKey.isBlank()) {
            onNotify(context.getString(R.string.settings_model_need_key))
            return
        }
        fetchingModels = true
        scope.launch {
            val result = runCatching { LlmReviewClient.fetchAvailableModels(baseUrl, apiKey) }
            fetchingModels = false
            result.onSuccess { models ->
                fetchedModels = models
                fetchedSelected = models.toSet()
                onNotify(context.getString(R.string.settings_models_fetched, models.size))
            }.onFailure { error ->
                onNotify(
                    error.message?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.settings_models_fetch_failed),
                )
            }
        }
    }

    fun importFetchedModels() {
        val selected = fetchedModels.filter { it in fetchedSelected }
        if (selected.isEmpty()) {
            onNotify(context.getString(R.string.settings_models_choose_none))
            return
        }
        selected.forEach { id -> prefs.upsertModel(AgentModel(id = id, displayName = id)) }
        modelPool = prefs.modelPool
        activeModelId = prefs.activeModelId
        onNotify(context.getString(R.string.settings_models_imported, selected.size))
    }

    fun addManualModel() {
        val id = manualModelId.trim()
        if (id.isBlank()) return
        prefs.upsertModel(AgentModel(id = id, displayName = id), select = modelPool.isEmpty())
        modelPool = prefs.modelPool
        activeModelId = prefs.activeModelId
        manualModelId = ""
        onNotify(context.getString(R.string.settings_model_added))
    }

    fun deleteModel(id: String) {
        val remaining = modelPool.filterNot { it.id == id }
        if (remaining.isEmpty()) {
            onNotify(context.getString(R.string.settings_model_keep_one))
            return
        }
        prefs.replaceModelPool(remaining)
        modelPool = prefs.modelPool
        activeModelId = prefs.activeModelId
        onNotify(context.getString(R.string.settings_model_removed))
    }

    fun refreshBalance() {
        if (balanceBusy) return
        saveAiConfig()
        if (apiKey.isBlank()) {
            onNotify(context.getString(R.string.settings_model_need_key))
            return
        }
        balanceBusy = true
        scope.launch {
            val result = runCatching { LlmReviewClient.fetchDeepSeekBalance(baseUrl, apiKey) }
            balanceBusy = false
            result.onSuccess { balance ->
                val rolled = prefs.ensureBillingMonth()
                if (rolled || prefs.monthStartBalance <= 0.0) {
                    prefs.monthStartBalance = balance
                }
                prefs.lastKnownBalance = balance
                displayBalance = balance
                tokenInput = prefs.monthlyInputTokens
                tokenOutput = prefs.monthlyOutputTokens
                billingRevision++
                SummaryScheduler.scheduleNext(appContext)
                onNotify(
                    context.getString(
                        R.string.settings_balance_refreshed,
                        String.format(Locale.US, "%.2f", balance),
                    ),
                )
            }.onFailure { error ->
                onNotify(
                    error.message?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.settings_balance_failed),
                )
            }
        }
    }

    fun saveBudget() {
        val budget = budgetText.toDoubleOrNull()
        if (budget == null || budget <= 0.0) {
            onNotify(context.getString(R.string.settings_budget_invalid))
            return
        }
        prefs.monthlyBudgetYuan = budget
        billingRevision++
        SummaryScheduler.scheduleNext(appContext)
        onNotify(context.getString(R.string.settings_budget_saved))
    }

    fun calibrateBalance() {
        val balance = displayBalance ?: prefs.lastKnownBalance
        if (balance < 0.0) {
            onNotify(context.getString(R.string.settings_balance_refresh_first))
            return
        }
        prefs.calibrateBalance(balance)
        prefs.monthlyBudget80Alerted = false
        prefs.monthlyBudget100Alerted = false
        displayBalance = balance
        billingRevision++
        SummaryScheduler.scheduleNext(appContext)
        onNotify(context.getString(R.string.settings_balance_calibrated))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "settings-api-usage") {
            ApiUsageCard()
        }
        item(key = "settings-ai-heading") {
            NightSectionHeader(
                title = stringResource(R.string.settings_ai_title),
                subtitle = stringResource(R.string.settings_ai_hint),
                accent = NazunaViolet,
            )
        }
        item(key = "settings-ai") {
            NightCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = {
                            if (baseUrl.trim().trimEnd('/') != it.trim().trimEnd('/')) apiKey = ""
                            baseUrl = it
                        },
                        label = { Text(stringResource(R.string.settings_base_url)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        shape = RoundedCornerShape(14.dp),
                        colors = nightTextFieldColors(NazunaViolet),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text(stringResource(R.string.settings_api_key)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        shape = RoundedCornerShape(14.dp),
                        colors = nightTextFieldColors(NazunaViolet),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = ::saveAiConfig,
                        shape = RoundedCornerShape(12.dp),
                        colors = nightPrimaryButtonColors(NazunaViolet),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.settings_save_ai)) }

                    NightDivider()

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.settings_model_pool_title),
                            color = TextPrimary,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = stringResource(R.string.settings_model_pool_hint),
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = ::fetchModels,
                            enabled = !fetchingModels,
                            shape = RoundedCornerShape(12.dp),
                            colors = nightPrimaryButtonColors(NazunaViolet),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = if (fetchingModels) stringResource(R.string.settings_models_fetching)
                                else stringResource(R.string.settings_models_fetch),
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                baseUrl = prefs.apiBaseUrl
                                apiKey = prefs.apiKey
                                modelPool = prefs.modelPool
                                activeModelId = prefs.activeModelId
                                onNotify(context.getString(R.string.settings_config_saved))
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.85.dp, BorderHairline),
                        ) { Text(stringResource(R.string.settings_reload_config), color = TextSecondary) }
                    }

                    if (fetchedModels.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.settings_models_fetched, fetchedModels.size),
                            color = VendingCyan,
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Column(
                            modifier = Modifier
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            fetchedModels.forEach { id ->
                                val checked = id in fetchedSelected
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            fetchedSelected = if (checked) fetchedSelected - id else fetchedSelected + id
                                        }
                                        .padding(vertical = 1.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { value ->
                                            fetchedSelected = if (value) fetchedSelected + id else fetchedSelected - id
                                        },
                                    )
                                    Text(
                                        text = id,
                                        color = TextPrimary,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = ::importFetchedModels,
                            shape = RoundedCornerShape(12.dp),
                            colors = nightPrimaryButtonColors(VendingCyan),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.settings_models_import)) }
                    }

                    NightFieldLabel(stringResource(R.string.settings_model_current_pool))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        modelPool.forEach { model ->
                            val selected = model.id == activeModelId
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) NeonRose.copy(alpha = 0.12f) else BgObsidian.copy(alpha = 0.45f),
                                border = BorderStroke(0.75.dp, if (selected) NeonRose.copy(alpha = 0.4f) else BorderSubtle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        prefs.activeModelId = model.id
                                        activeModelId = prefs.activeModelId
                                        onNotify(context.getString(R.string.settings_model_selected))
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) NeonRose else TextMuted.copy(alpha = 0.4f)),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = model.displayName.ifBlank { model.id },
                                            color = if (selected) NeonRose else TextPrimary,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        )
                                        if (model.displayName.isNotBlank() && model.displayName != model.id) {
                                            Text(
                                                text = model.id,
                                                color = TextSecondary,
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        }
                                    }
                                    TextButton(
                                        onClick = { deleteModel(model.id) },
                                        contentPadding = PaddingValues(horizontal = 6.dp),
                                    ) { Text(stringResource(R.string.settings_model_delete), color = TextMuted) }
                                }
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = manualModelId,
                            onValueChange = { manualModelId = it.take(120) },
                            label = { Text(stringResource(R.string.settings_model_manual)) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = nightTextFieldColors(NazunaViolet),
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = ::addManualModel,
                            enabled = manualModelId.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            colors = nightPrimaryButtonColors(NazunaViolet),
                        ) { Text(stringResource(R.string.settings_model_add)) }
                    }
                }
            }
        }
        item(key = "settings-billing-heading") {
            NightSectionHeader(
                title = stringResource(R.string.settings_billing_title),
                subtitle = stringResource(R.string.settings_billing_hint),
                accent = NeonRose,
            )
        }
        item(key = "settings-billing") {
            val startBalance = prefs.monthStartBalance
            val lastBalance = displayBalance ?: prefs.lastKnownBalance
            val spent = if (startBalance > 0.0 && lastBalance >= 0.0) {
                (startBalance - lastBalance).coerceAtLeast(0.0)
            } else 0.0
            val budget = prefs.monthlyBudgetYuan
            val progress = if (budget > 0.0) (spent / budget).toFloat().coerceIn(0f, 1f) else 0f
            NightCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.settings_balance_title),
                                color = TextPrimary,
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = if (lastBalance >= 0.0) {
                                    stringResource(R.string.settings_balance_amount, String.format(Locale.US, "%.2f", lastBalance))
                                } else {
                                    stringResource(R.string.settings_balance_unknown)
                                },
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        TextButton(onClick = ::refreshBalance, enabled = !balanceBusy) {
                            Text(
                                text = if (balanceBusy) stringResource(R.string.settings_balance_refreshing)
                                else stringResource(R.string.settings_balance_refresh),
                                color = NazunaViolet,
                            )
                        }
                    }
                    Text(
                        text = stringResource(
                            R.string.settings_billing_spent,
                            String.format(Locale.US, "%.2f", spent),
                            String.format(Locale.US, "%.2f", budget),
                        ),
                        color = if (progress >= 0.8f) DangerCrimson else NeonRose,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(50)),
                        color = if (progress >= 0.8f) DangerCrimson else NeonRose,
                        trackColor = BgObsidian.copy(alpha = 0.7f),
                    )
                    Text(
                        text = stringResource(R.string.settings_billing_tokens, tokenInput + tokenOutput, tokenInput, tokenOutput),
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = budgetText,
                            onValueChange = { budgetText = it.take(12) },
                            label = { Text(stringResource(R.string.settings_budget_field)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(14.dp),
                            colors = nightTextFieldColors(NeonRose),
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = ::saveBudget) {
                            Text(stringResource(R.string.settings_budget_save), color = NazunaViolet)
                        }
                    }
                    TextButton(
                        onClick = ::calibrateBalance,
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_balance_calibrate),
                            color = MintStatus,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
        item(key = "settings-auto-guard") {
            val usageUpdate = ApiUsageTracker.updates.collectAsState().value
            val todayAuto = remember(permissionRefreshTick, dailyAutoLimit, budgetGuardEnabled, billingRevision, usageUpdate) {
                ApiUsageTracker(appContext).todayAutoSuccessfulCalls()
            }
            val pauseReason = remember(permissionRefreshTick, dailyAutoLimit, budgetGuardEnabled, billingRevision, usageUpdate) {
                SummaryScheduler.autoPauseReason(appContext, prefs)
            }
            val spentYuan = if (prefs.monthStartBalance > 0.0 && prefs.lastKnownBalance >= 0.0) {
                (prefs.monthStartBalance - prefs.lastKnownBalance).coerceAtLeast(0.0)
            } else 0.0
            val bloodSummary = BloodBankVoice.statusSummary(
                spentYuan = spentYuan,
                budgetYuan = prefs.monthlyBudgetYuan,
                todayAutoCalls = todayAuto,
                dailyLimit = dailyAutoLimit,
                autoPaused = pauseReason != null,
            )
            NightCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    NightSectionHeader(
                        title = "血库与贫血熔断（省流保护）",
                        subtitle = bloodSummary,
                        accent = if (pauseReason != null) DangerCrimson else MintStatus,
                        trailing = {
                            val badgeText = when (pauseReason) {
                                "BUDGET_GUARD_PAUSED" -> "贫血熔断中"
                                "DAILY_LIMIT_PAUSED" -> "今日喝太猛"
                                else -> "今日自动 $todayAuto/${if (dailyAutoLimit == 0) "∞" else dailyAutoLimit}"
                            }
                            NightBadge(badgeText, accent = if (pauseReason != null) DangerCrimson else MintStatus)
                        },
                    )
                    NightSettingToggleRow(
                        title = "超 100% 预算自动暂停后台任务",
                        subtitle = "达到月预算上限时暂停定时复盘与自动筛选",
                        checked = budgetGuardEnabled,
                        accent = NeonRose,
                        onCheckedChange = {
                            budgetGuardEnabled = it
                            prefs.autoAiBudgetGuardEnabled = it
                            SummaryScheduler.scheduleNext(appContext)
                            onNotify(if (it) "已开启预算硬熔断保护。" else "已关闭预算硬熔断保护，已重排定时复盘。")
                        },
                    )
                    NightFieldLabel("每日后台自动调用上限（按有效调用计）")
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(0 to "不限", 12 to "12 次/天", 24 to "24 次/天（推荐）", 40 to "40 次/天").forEach { (value, label) ->
                            FilterChip(
                                selected = dailyAutoLimit == value,
                                onClick = {
                                    dailyAutoLimit = value
                                    prefs.dailyAutoCallLimit = value
                                    SummaryScheduler.scheduleNext(appContext)
                                    onNotify("每日后台调用上限已设为：$label，已重排定时复盘。")
                                },
                                label = { Text(label) },
                                shape = RoundedCornerShape(10.dp),
                                colors = nightChipColors(NazunaViolet),
                                border = nightChipBorder(dailyAutoLimit == value, NazunaViolet),
                            )
                        }
                    }
                }
            }
        }
    }
}
