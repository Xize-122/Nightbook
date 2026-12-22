package com.nazuna.nightbook.ui.screens

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.annotation.StringRes
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.NotificationManagerCompat
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AgentModel
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.BiweeklyManager
import com.nazuna.nightbook.data.CleanupCounts
import com.nazuna.nightbook.data.ImageSlot
import com.nazuna.nightbook.data.PortableBackup
import com.nazuna.nightbook.data.ProfileSide
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.TomorrowOverride
import com.nazuna.nightbook.review.HolidayCalendar
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.PhoneStatsCollector
import com.nazuna.nightbook.review.AiMessageFilter
import com.nazuna.nightbook.review.SummaryScheduler
import com.nazuna.nightbook.service.NightNotificationListener
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.MintStatus
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightInk
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.NightbookSlotImage
import com.nazuna.nightbook.ui.TextSecondary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class SettingsPage(@StringRes val label: Int) {
    APPEARANCE(R.string.settings_page_appearance),
    REVIEWS(R.string.settings_page_reviews),
    MODELS(R.string.settings_page_models),
    CAPTURE(R.string.settings_page_capture),
    DATA(R.string.settings_page_data),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(
    permissionRefreshTick: Int,
    onNotify: (String) -> Unit,
    onArtChanged: () -> Unit,
    onOpenScreenshotInbox: () -> Unit,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val prefs = remember(appContext) { AppPrefs(appContext) }
    val database = remember(appContext) { NightbookDatabase.get(appContext) }
    val dao = database.dao()
    val scope = rememberCoroutineScope()
    var persona by remember(prefs) { mutableStateOf(prefs.characterPersona) }
    val userProfiles by remember(dao) { dao.observeDualProfileEntries(ProfileSide.USER.name) }
        .collectAsState(initial = emptyList())
    val characterProfiles by remember(dao) { dao.observeDualProfileEntries(ProfileSide.CHARACTER.name) }
        .collectAsState(initial = emptyList())

    var listenerEnabled by remember { mutableStateOf(isNotificationListenerEnabled(context)) }
    var usageEnabled by remember { mutableStateOf(PhoneStatsCollector.hasUsageAccess(context)) }
    var batteryEnabled by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    var photoEnabled by remember { mutableStateOf(hasPhotoReadPermission(context)) }
    var listenerConnected by remember {
        mutableStateOf(NightNotificationListener.isConnected())
    }
    LaunchedEffect(permissionRefreshTick) {
        listenerEnabled = isNotificationListenerEnabled(context)
        usageEnabled = PhoneStatsCollector.hasUsageAccess(context)
        batteryEnabled = isIgnoringBatteryOptimizations(context)
        photoEnabled = hasPhotoReadPermission(context)
        if (listenerEnabled) {
            NightNotificationListener.ensureConnected(context)
            repeat(3) {
                delay(500L)
                listenerConnected = NightNotificationListener.isConnected()
                if (listenerConnected) return@LaunchedEffect
            }
        } else {
            listenerConnected = false
        }
    }
    val photoPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        photoEnabled = hasPhotoReadPermission(context)
    }

    var imageRevision by remember { mutableIntStateOf(0) }

    fun importArt(slot: ImageSlot, uri: Uri) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { prefs.replaceImage(slot, uri) }
            if (ok) {
                imageRevision++
                onArtChanged()
                onNotify(
                    context.getString(
                        if (slot == ImageSlot.AVATAR) {
                            R.string.settings_avatar_replaced
                        } else {
                            R.string.settings_background_replaced
                        },
                    ),
                )
            } else {
                onNotify(context.getString(R.string.settings_art_replace_failed))
            }
        }
    }

    fun resetArt(slot: ImageSlot) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { prefs.resetImage(slot) }
            if (ok) {
                imageRevision++
                onArtChanged()
                onNotify(
                    context.getString(
                        if (slot == ImageSlot.AVATAR) {
                            R.string.settings_avatar_reset
                        } else {
                            R.string.settings_background_reset
                        },
                    ),
                )
            } else {
                onNotify(context.getString(R.string.settings_art_reset_failed))
            }
        }
    }

    val avatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) importArt(ImageSlot.AVATAR, uri) }
    val backgroundPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) importArt(ImageSlot.BACKGROUND, uri) }

    var showWhitelistDialog by remember { mutableStateOf(false) }
    var whitelistCount by remember { mutableIntStateOf(prefs.notificationWhitelist.size) }

    var baseUrl by rememberSaveable { mutableStateOf(prefs.apiBaseUrl) }
    var apiKey by remember { mutableStateOf(prefs.apiKey) }
    var modelPool by remember { mutableStateOf(prefs.modelPool) }
    var activeModelId by remember { mutableStateOf(prefs.activeModelId) }
    var plan by remember { mutableStateOf(prefs.summaryPlan) }
    var screenshotMode by remember { mutableStateOf(prefs.screenshotMode) }
    var excludedVisible by rememberSaveable { mutableStateOf(false) }
    var aiFilterEnabled by remember { mutableStateOf(prefs.aiMessageFilterEnabled) }
    var aiFilterRunning by remember { mutableStateOf(false) }
    var manualModelId by rememberSaveable { mutableStateOf("") }
    var fetchingModels by remember { mutableStateOf(false) }
    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var fetchedSelected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var balanceBusy by remember { mutableStateOf(false) }
    var displayBalance by remember { mutableStateOf(prefs.lastKnownBalance.takeIf { it >= 0.0 }) }
    var budgetText by rememberSaveable {
        mutableStateOf(String.format(Locale.US, "%.2f", prefs.monthlyBudgetYuan))
    }
    var budgetGuardEnabled by remember { mutableStateOf(prefs.autoAiBudgetGuardEnabled) }
    var dailyAutoLimit by remember { mutableIntStateOf(prefs.dailyAutoCallLimit) }
    var billingRevision by remember { mutableIntStateOf(0) }
    var tokenInput by remember { mutableLongStateOf(prefs.monthlyInputTokens) }
    var tokenOutput by remember { mutableLongStateOf(prefs.monthlyOutputTokens) }
    var customQuotes by rememberSaveable { mutableStateOf(prefs.userCustomQuotes) }
    var impressionProfile by rememberSaveable { mutableStateOf(prefs.userImpressionProfile) }
    var cleanupStart by rememberSaveable {
        mutableStateOf(
            LocalDateTime.now().minusDays(1).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)),
        )
    }
    var cleanupEnd by rememberSaveable {
        mutableStateOf(
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)),
        )
    }
    var cleanupNotif by remember { mutableStateOf(true) }
    var cleanupReviews by remember { mutableStateOf(true) }
    var cleanupChat by remember { mutableStateOf(false) }
    var cleanupBusy by remember { mutableStateOf(false) }
    var cleanupCounts by remember { mutableStateOf<CleanupCounts?>(null) }
    var pendingCleanupRange by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var tomorrowOverride by remember { mutableStateOf(prefs.tomorrowOverride) }
    val tomorrow = com.nazuna.nightbook.ui.rememberLocalDay().plusDays(1)
    val tomorrowWorkday = when (tomorrowOverride) {
        TomorrowOverride.FORCE_WORKDAY -> true
        TomorrowOverride.FORCE_RESTDAY -> false
        TomorrowOverride.AUTO -> HolidayCalendar.isWorkday(tomorrow)
    }

    var backupBusy by remember { mutableStateOf(false) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }

    fun exportBackup(uri: Uri) {
        if (backupBusy) return
        backupBusy = true
        scope.launch {
            val ok = runCatching {
                withContext(Dispatchers.IO) {
                    val text = PortableBackup.export(database, prefs)
                    context.contentResolver.openOutputStream(uri, "wt")?.use { stream ->
                        stream.write(text.toByteArray(Charsets.UTF_8))
                    } ?: throw IOException("Unable to open backup destination")
                }
            }.isSuccess
            backupBusy = false
            onNotify(
                context.getString(
                    if (ok) R.string.settings_backup_success else R.string.settings_backup_failed,
                ),
            )
        }
    }

    fun restoreBackup(uri: Uri) {
        if (backupBusy) return
        backupBusy = true
        scope.launch {
            val ok = runCatching {
                withContext(Dispatchers.IO) {
                    val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText()
                    } ?: throw IOException("Unable to open backup")
                    PortableBackup.restore(database, prefs, text)
                }
            }.isSuccess
            backupBusy = false
            pendingRestoreUri = null
            if (ok) {
                plan = prefs.summaryPlan
                budgetGuardEnabled = prefs.autoAiBudgetGuardEnabled
                dailyAutoLimit = prefs.dailyAutoCallLimit
                SummaryScheduler.scheduleNext(appContext)
            }
            onNotify(
                context.getString(
                    if (ok) R.string.settings_restore_success else R.string.settings_restore_failed,
                ),
            )
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> if (uri != null) exportBackup(uri) }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) pendingRestoreUri = uri }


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
            val result = runCatching {
                LlmReviewClient.fetchAvailableModels(baseUrl, apiKey)
            }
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
        selected.forEach { id ->
            prefs.upsertModel(AgentModel(id = id, displayName = id))
        }
        modelPool = prefs.modelPool
        activeModelId = prefs.activeModelId
        onNotify(context.getString(R.string.settings_models_imported, selected.size))
    }

    fun addManualModel() {
        val id = manualModelId.trim()
        if (id.isBlank()) return
        prefs.upsertModel(
            AgentModel(id = id, displayName = id),
            select = modelPool.isEmpty(),
        )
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
            val result = runCatching {
                LlmReviewClient.fetchDeepSeekBalance(baseUrl, apiKey)
            }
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

    fun setCleanupStart(daysAgo: Long) {
        val end = LocalDateTime.now()
        cleanupEnd = end.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US))
        cleanupStart = end.minusDays(daysAgo)
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US))
    }

    fun previewCleanup() {
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)
        val start = runCatching { LocalDateTime.parse(cleanupStart, formatter) }.getOrNull()
        val end = runCatching { LocalDateTime.parse(cleanupEnd, formatter) }.getOrNull()
        if (start == null || end == null) {
            onNotify(context.getString(R.string.settings_cleanup_time_invalid))
            return
        }
        val zone = ZoneId.systemDefault()
        val startMillis = start.atZone(zone).toInstant().toEpochMilli()
        val endMillis = end.atZone(zone).toInstant().toEpochMilli()
        if (endMillis <= startMillis) {
            onNotify(context.getString(R.string.settings_cleanup_time_invalid))
            return
        }
        pendingCleanupRange = startMillis to endMillis
        cleanupBusy = true
        scope.launch {
            val counts = runCatching {
                BiweeklyManager.countDataInRange(
                    context = appContext,
                    startMillis = startMillis,
                    endMillisExclusive = endMillis,
                    includeNotifLogs = cleanupNotif,
                    includeDailyReviews = cleanupReviews,
                    includeChatMessages = cleanupChat,
                )
            }
            cleanupBusy = false
            counts.onSuccess { cleanupCounts = it }
                .onFailure {
                    pendingCleanupRange = null
                    onNotify(context.getString(R.string.settings_cleanup_failed))
                }
        }
    }

    fun executeCleanup() {
        val range = pendingCleanupRange ?: return
        if (cleanupBusy) return
        cleanupBusy = true
        scope.launch {
            val result = runCatching {
                BiweeklyManager.deleteDataInRange(
                    context = appContext,
                    startMillis = range.first,
                    endMillisExclusive = range.second,
                    includeNotifLogs = cleanupNotif,
                    includeDailyReviews = cleanupReviews,
                    includeChatMessages = cleanupChat,
                )
            }
            cleanupBusy = false
            result.onSuccess {
                cleanupCounts = null
                pendingCleanupRange = null
                onNotify(context.getString(R.string.settings_cleanup_done, it.total))
            }.onFailure {
                onNotify(context.getString(R.string.settings_cleanup_failed))
            }
        }
    }

    fun LazyListScope.captureSettings() {
        item(key = "settings-notification-recovery") {
            NightCard {
                NightSectionHeader("截图收件箱")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("PROMPT" to "每次提示", "SILENT" to "静默收集", "OFF" to "关闭").forEach { (mode, name) ->
                        FilterChip(screenshotMode == mode, {
                            prefs.screenshotMode = mode
                            screenshotMode = mode
                        }, { Text(name) })
                    }
                }
                TextButton(onClick = onOpenScreenshotInbox) { Text("查看待确认截图") }
            }
        }
        item(key = "settings-exclusion-retention") {
            NightCard(Modifier.fillMaxWidth()) {
                NightSectionHeader("最近排除", subtitle = "已排除的通知保留 48 小时，可在清理前恢复。")
                TextButton(onClick = { excludedVisible = true }) { Text("最近排除 · 可恢复 48 小时") }
            }
        }
        item(key = "settings-permissions-heading") {
            NightSectionHeader(
                title = stringResource(R.string.settings_permissions_title),
                subtitle = stringResource(R.string.settings_permissions_hint),
            )
        }
        item(key = "settings-permissions") {
            NightCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                PermissionRow(
                    title = stringResource(R.string.permission_listener),
                    description = if (listenerEnabled && !listenerConnected) {
                        stringResource(R.string.permission_listener_disconnected)
                    } else {
                        stringResource(R.string.permission_listener_desc)
                    },
                    granted = listenerEnabled,
                    connected = listenerConnected,
                    onClick = {
                        if (listenerEnabled && !listenerConnected) {
                            NightNotificationListener.forceRebind(context)
                            onNotify(context.getString(R.string.permission_listener_force_rebind_requested))
                            scope.launch {
                                repeat(5) {
                                    delay(700L)
                                    listenerConnected = NightNotificationListener.isConnected()
                                    if (listenerConnected) return@launch
                                }
                            }
                        } else if (!openSettingsIntent(
                                context,
                                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
                            )
                        ) {
                            onNotify(context.getString(R.string.settings_permission_open_failed))
                        }
                    },
                )
                PermissionDivider()
                PermissionRow(
                    title = stringResource(R.string.permission_usage),
                    description = stringResource(R.string.permission_usage_desc),
                    granted = usageEnabled,
                    onClick = {
                        if (!openSettingsIntent(
                                context,
                                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
                            )
                        ) {
                            onNotify(context.getString(R.string.settings_permission_open_failed))
                        }
                    },
                )
                PermissionDivider()
                PermissionRow(
                    title = stringResource(R.string.permission_battery),
                    description = stringResource(R.string.permission_battery_desc),
                    granted = batteryEnabled,
                    onClick = {
                        if (!openBatterySettings(context)) {
                            onNotify(context.getString(R.string.settings_permission_open_failed))
                        }
                    },
                )
                PermissionDivider()
                PermissionRow(
                    title = stringResource(R.string.permission_photo),
                    description = stringResource(R.string.permission_photo_desc),
                    granted = photoEnabled,
                    onClick = {
                        if (photoEnabled) {
                            openSettingsIntent(
                                context,
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:${context.packageName}"),
                                ),
                            )
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            photoPermissionLauncher.launch(Manifest.permission.READ_MEDIA_IMAGES)
                        } else {
                            photoPermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
                        }
                    },
                )
                if (listenerEnabled && !listenerConnected) {
                    PermissionDivider()
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Text(
                            text = stringResource(R.string.permission_listener_repair_hint),
                            color = NightInk.warning,
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                onClick = {
                                    NightNotificationListener.forceRebind(context)
                                    onNotify(
                                        context.getString(
                                            R.string.permission_listener_force_rebind_requested,
                                        ),
                                    )
                                    scope.launch {
                                        repeat(5) {
                                            delay(700L)
                                            listenerConnected = NightNotificationListener.isConnected()
                                            if (listenerConnected) return@launch
                                        }
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 4.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.permission_listener_force_rebind),
                                    color = NightInk.work,
                                )
                            }
                            TextButton(
                                onClick = {
                                    if (!openNotificationAccessDetail(context)) {
                                        onNotify(
                                            context.getString(R.string.settings_permission_open_failed),
                                        )
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 4.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.permission_listener_open_system),
                                    color = NightInk.rose,
                                )
                            }
                        }
                        Text(
                            text = NightNotificationListener.diagnostics(context),
                            color = NightInk.muted,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }

        item(key = "settings-whitelist-heading") {
            NightSectionHeader(
                title = stringResource(R.string.settings_whitelist_title),
                subtitle = stringResource(R.string.settings_whitelist_hint),
            )
        }
        item(key = "settings-whitelist") {
            NightCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_whitelist_selected, whitelistCount),
                            color = NightInk.text,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.settings_whitelist_counter_hint),
                            color = NightInk.muted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    TextButton(onClick = { showWhitelistDialog = true }) {
                        Text(
                            text = stringResource(R.string.settings_manage),
                            color = NightInk.work,
                        )
                    }
                }
            }
        }

        item(key = "settings-ai-filter-heading") {
            NightSectionHeader(
                title = stringResource(R.string.settings_ai_filter_title),
                subtitle = stringResource(R.string.settings_ai_filter_hint),
            )
        }
        item(key = "settings-ai-filter") {
            val filterTime = prefs.lastMessageFilterAt.takeIf { it > 0L }?.let {
                Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.SIMPLIFIED_CHINESE))
            }
            val lastFilterText = if (filterTime == null) {
                stringResource(R.string.settings_ai_filter_never)
            } else {
                stringResource(
                    R.string.settings_ai_filter_last,
                    filterTime,
                    prefs.lastMessageFilterDeleted,
                    prefs.lastMessageFilterKept,
                )
            }
            NightCard {
                Text(
                    text = stringResource(R.string.settings_ai_filter_body),
                    color = NightInk.muted,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                )
                Spacer(Modifier.height(9.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_ai_filter_toggle),
                            color = NightInk.text,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = stringResource(R.string.settings_ai_filter_toggle_hint),
                            color = NightInk.muted,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Switch(
                        checked = aiFilterEnabled,
                        onCheckedChange = {
                            aiFilterEnabled = it
                            prefs.aiMessageFilterEnabled = it
                            onNotify(
                                context.getString(
                                    if (it) R.string.settings_ai_filter_enabled
                                    else R.string.settings_ai_filter_disabled,
                                ),
                            )
                        },
                    )
                }
                Spacer(Modifier.height(7.dp))
                Text(
                    text = stringResource(R.string.settings_ai_filter_rule),
                    color = NightInk.warning,
                    style = MaterialTheme.typography.labelSmall.copy(lineHeight = 17.sp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        enabled = aiFilterEnabled && !aiFilterRunning,
                        onClick = {
                            scope.launch {
                                aiFilterRunning = true
                                try {
                                    val result = AiMessageFilter.screenPending(
                                        context,
                                        maxBatches = 4,
                                        usageSource = com.nazuna.nightbook.review.ApiUsageSource.MANUAL_REVIEW,
                                    )
                                    when {
                                    result.disabled -> onNotify(
                                        context.getString(R.string.settings_ai_filter_disabled_hint),
                                    )
                                    result.error != null && result.evaluated == 0 -> onNotify(
                                        context.getString(
                                            R.string.settings_ai_filter_failed,
                                            result.error.orEmpty(),
                                        ),
                                    )
                                        else -> onNotify(
                                            context.getString(
                                                R.string.settings_ai_filter_done,
                                                result.evaluated,
                                                result.deleted,
                                                result.kept,
                                            ),
                                        )
                                    }
                                } finally {
                                    aiFilterRunning = false
                                }
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 4.dp),
                    ) {
                        Text(
                            text = if (aiFilterRunning) {
                                stringResource(R.string.settings_ai_filter_running)
                            } else {
                                stringResource(R.string.settings_ai_filter_run)
                            },
                            color = if (aiFilterEnabled) NightInk.work else NightInk.muted,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = lastFilterText,
                        color = NightInk.muted,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }

    fun LazyListScope.modelSettings() {
        item(key = "settings-api-usage") {
            ApiUsageCard()
        }
        item(key = "settings-ai-heading") {
            NightSectionHeader(
                title = stringResource(R.string.settings_ai_title),
                subtitle = stringResource(R.string.settings_ai_hint),
            )
        }
        item(key = "settings-ai") {
            NightCard {
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = {
                        if (baseUrl.trim().trimEnd('/') != it.trim().trimEnd('/')) apiKey = ""
                        baseUrl = it
                    },
                    label = { Text(stringResource(R.string.settings_base_url)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text(stringResource(R.string.settings_api_key)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = ::saveAiConfig,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.settings_save_ai))
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.settings_model_pool_title),
                    color = NightInk.text,
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.settings_model_pool_hint),
                    color = NightInk.muted,
                    style = MaterialTheme.typography.labelSmall,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = ::fetchModels,
                        enabled = !fetchingModels,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = if (fetchingModels) {
                                stringResource(R.string.settings_models_fetching)
                            } else {
                                stringResource(R.string.settings_models_fetch)
                            },
                        )
                    }
                    TextButton(
                        onClick = {
                            baseUrl = prefs.apiBaseUrl
                            apiKey = prefs.apiKey
                            modelPool = prefs.modelPool
                            activeModelId = prefs.activeModelId
                            onNotify(context.getString(R.string.settings_config_saved))
                        },
                    ) {
                        Text(stringResource(R.string.settings_reload_config), color = NightInk.muted)
                    }
                }

                if (fetchedModels.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.settings_models_fetched, fetchedModels.size),
                        color = NightInk.work,
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Column(
                        modifier = Modifier
                            .heightIn(max = 240.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        fetchedModels.forEach { id ->
                            val checked = id in fetchedSelected
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        fetchedSelected = if (checked) {
                                            fetchedSelected - id
                                        } else {
                                            fetchedSelected + id
                                        }
                                    }
                                    .padding(vertical = 1.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { value ->
                                        fetchedSelected = if (value) {
                                            fetchedSelected + id
                                        } else {
                                            fetchedSelected - id
                                        }
                                    },
                                )
                                Text(
                                    text = id,
                                    color = NightInk.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Button(
                        onClick = ::importFetchedModels,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.settings_models_import))
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.settings_model_current_pool),
                    color = NightInk.muted,
                    style = MaterialTheme.typography.labelSmall,
                )
                Spacer(Modifier.height(4.dp))
                modelPool.forEach { model ->
                    val selected = model.id == activeModelId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (selected) NightInk.rose.copy(alpha = 0.1f)
                                else Color.Transparent,
                            )
                            .clickable {
                                prefs.activeModelId = model.id
                                activeModelId = prefs.activeModelId
                                onNotify(context.getString(R.string.settings_model_selected))
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(
                                    if (selected) NightInk.rose else NightInk.muted.copy(alpha = 0.4f),
                                    CircleShape,
                                ),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = model.displayName.ifBlank { model.id },
                                color = if (selected) NightInk.rose else NightInk.text,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            if (model.displayName.isNotBlank() && model.displayName != model.id) {
                                Text(
                                    text = model.id,
                                    color = NightInk.muted,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                        TextButton(
                            onClick = { deleteModel(model.id) },
                            contentPadding = PaddingValues(horizontal = 4.dp),
                        ) {
                            Text(stringResource(R.string.settings_model_delete), color = NightInk.muted)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = manualModelId,
                        onValueChange = { manualModelId = it.take(120) },
                        label = { Text(stringResource(R.string.settings_model_manual)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = ::addManualModel,
                        enabled = manualModelId.isNotBlank(),
                    ) {
                        Text(stringResource(R.string.settings_model_add))
                    }
                }
            }
        }

        item(key = "settings-billing-heading") {
            NightSectionHeader(
                title = stringResource(R.string.settings_billing_title),
                subtitle = stringResource(R.string.settings_billing_hint),
            )
        }
        item(key = "settings-billing") {
            val startBalance = prefs.monthStartBalance
            val lastBalance = displayBalance ?: prefs.lastKnownBalance
            val spent = if (startBalance > 0.0 && lastBalance >= 0.0) {
                (startBalance - lastBalance).coerceAtLeast(0.0)
            } else {
                0.0
            }
            val budget = prefs.monthlyBudgetYuan
            val progress = if (budget > 0.0) (spent / budget).toFloat().coerceIn(0f, 1f) else 0f
            NightCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_balance_title),
                            color = NightInk.text,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = if (lastBalance >= 0.0) {
                                stringResource(
                                    R.string.settings_balance_amount,
                                    String.format(Locale.US, "%.2f", lastBalance),
                                )
                            } else {
                                stringResource(R.string.settings_balance_unknown)
                            },
                            color = NightInk.muted,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    TextButton(onClick = ::refreshBalance, enabled = !balanceBusy) {
                        Text(
                            text = if (balanceBusy) {
                                stringResource(R.string.settings_balance_refreshing)
                            } else {
                                stringResource(R.string.settings_balance_refresh)
                            },
                            color = NightInk.work,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(
                        R.string.settings_billing_spent,
                        String.format(Locale.US, "%.2f", spent),
                        String.format(Locale.US, "%.2f", budget),
                    ),
                    color = NightInk.rose,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50)),
                    color = if (progress >= 0.8f) NightInk.warning else NightInk.rose,
                    trackColor = NightInk.midnight.copy(alpha = 0.6f),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(
                        R.string.settings_billing_tokens,
                        tokenInput + tokenOutput,
                        tokenInput,
                        tokenOutput,
                    ),
                    color = NightInk.muted,
                    style = MaterialTheme.typography.labelSmall,
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = budgetText,
                        onValueChange = { budgetText = it.take(12) },
                        label = { Text(stringResource(R.string.settings_budget_field)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = ::saveBudget) {
                        Text(stringResource(R.string.settings_budget_save), color = NightInk.work)
                    }
                }
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = ::calibrateBalance,
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_balance_calibrate),
                        color = NightInk.healthy,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        item(key = "settings-auto-guard") {
            val usageUpdate = com.nazuna.nightbook.review.ApiUsageTracker.updates.collectAsState().value
            val todayAuto = remember(permissionRefreshTick, dailyAutoLimit, budgetGuardEnabled, billingRevision, usageUpdate) {
                com.nazuna.nightbook.review.ApiUsageTracker(appContext).todayAutoSuccessfulCalls()
            }
            val pauseReason = remember(permissionRefreshTick, dailyAutoLimit, budgetGuardEnabled, billingRevision, usageUpdate) {
                SummaryScheduler.autoPauseReason(appContext, prefs)
            }
            NightCard(Modifier.fillMaxWidth()) {
                val spentYuan = if (prefs.monthStartBalance > 0.0 && prefs.lastKnownBalance >= 0.0) {
                    (prefs.monthStartBalance - prefs.lastKnownBalance).coerceAtLeast(0.0)
                } else 0.0
                val bloodSummary = com.nazuna.nightbook.review.BloodBankVoice.statusSummary(
                    spentYuan = spentYuan,
                    budgetYuan = prefs.monthlyBudgetYuan,
                    todayAutoCalls = todayAuto,
                    dailyLimit = dailyAutoLimit,
                    autoPaused = pauseReason != null,
                )
                NightSectionHeader(
                    title = "血库与贫血熔断（省流保护）",
                    subtitle = bloodSummary,
                    trailing = {
                        val badgeText = when (pauseReason) {
                            "BUDGET_GUARD_PAUSED" -> "贫血熔断中"
                            "DAILY_LIMIT_PAUSED" -> "今日喝太猛"
                            else -> "今日自动 $todayAuto/${if (dailyAutoLimit == 0) "∞" else dailyAutoLimit}"
                        }
                        NightBadge(badgeText, accent = if (pauseReason != null) NightInk.warning else MintStatus)
                    },
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("超 100% 预算自动暂停后台任务", color = NightInk.text, style = MaterialTheme.typography.bodyMedium)
                        Text("达到月预算上限时暂停定时复盘与自动筛选", color = NightInk.muted, style = MaterialTheme.typography.labelSmall)
                    }
                    Switch(
                        checked = budgetGuardEnabled,
                        onCheckedChange = {
                            budgetGuardEnabled = it
                            prefs.autoAiBudgetGuardEnabled = it
                            SummaryScheduler.scheduleNext(appContext)
                            onNotify(if (it) "已开启预算硬熔断保护。" else "已关闭预算硬熔断保护，已重排定时复盘。")
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text("每日后台自动调用上限（按有效调用计）", color = NightInk.text, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(4.dp))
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
                        )
                    }
                }
            }
        }
    }

    fun LazyListScope.reviewSettings() {
        item(key = "settings-schedule-health") {
            ScheduleHealthSettings(permissionsChanged = permissionRefreshTick, onNotify = onNotify)
        }
        item(key = "settings-schedule-trace") {
            ScheduleTraceCard()
        }
        item(key = "settings-auto-summary") {
            SummaryPlanEditor(plan, prefs.lastAutoSummaryMillis, onSave = {
                prefs.summaryPlan = it
                plan = it
                SummaryScheduler.scheduleNext(appContext)
                onNotify("已保存总结计划")
            }, onCatchUp = {
                com.nazuna.nightbook.service.NightWatchService.startAutoSummary(appContext, manualCatchUp = true)
                onNotify("正在手动补跑到期与失败窗口（结果见调度日志）")
            })
        }
        item(key = "settings-review-sources") {
            NightCard(Modifier.fillMaxWidth()) {
                NightSectionHeader("复盘取数")
                Spacer(Modifier.height(6.dp))
                Text("工作表复盘独立分析文件内容。阶段与全天复盘会在发送前去除重复、系统和媒体类噪音。",
                    color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
        item(key = "settings-workday") {
            NightCard {
                Text(text = "内置节假日表覆盖 ${HolidayCalendar.coverage}，其他年份按周一至周五判断。", color = NightInk.muted)
                Text(
                    text = stringResource(R.string.settings_tomorrow_override),
                    color = NightInk.text,
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.settings_override_hint),
                    color = NightInk.muted,
                    style = MaterialTheme.typography.labelSmall,
                )
                Spacer(Modifier.height(7.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = tomorrowOverride == TomorrowOverride.AUTO,
                        onClick = {
                            tomorrowOverride = TomorrowOverride.AUTO
                            prefs.tomorrowOverride = TomorrowOverride.AUTO
                            onNotify(context.getString(R.string.settings_override_saved))
                        },
                        label = { Text(stringResource(R.string.settings_override_auto)) },
                    )
                    FilterChip(
                        selected = tomorrowOverride == TomorrowOverride.FORCE_WORKDAY,
                        onClick = {
                            tomorrowOverride = TomorrowOverride.FORCE_WORKDAY
                            prefs.tomorrowOverride = TomorrowOverride.FORCE_WORKDAY
                            onNotify(context.getString(R.string.settings_override_saved))
                        },
                        label = { Text(stringResource(R.string.settings_override_workday)) },
                    )
                    FilterChip(
                        selected = tomorrowOverride == TomorrowOverride.FORCE_RESTDAY,
                        onClick = {
                            tomorrowOverride = TomorrowOverride.FORCE_RESTDAY
                            prefs.tomorrowOverride = TomorrowOverride.FORCE_RESTDAY
                            onNotify(context.getString(R.string.settings_override_saved))
                        },
                        label = { Text(stringResource(R.string.settings_override_restday)) },
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        R.string.settings_tomorrow_result,
                        tomorrow.format(DateTimeFormatter.ofPattern("M月d日", Locale.SIMPLIFIED_CHINESE)),
                        if (tomorrowWorkday) {
                            stringResource(R.string.settings_workday)
                        } else {
                            stringResource(R.string.settings_restday)
                        },
                    ),
                    color = if (tomorrowWorkday) NightInk.work else NightInk.life,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }

    }

    fun LazyListScope.appearanceSettings() {
        item(key = "settings-art-heading") {
            NightSectionHeader(
                title = stringResource(R.string.settings_art_title),
                subtitle = stringResource(R.string.settings_art_hint),
            )
        }
        item(key = "settings-art") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                NightCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NightbookSlotImage(
                            slot = ImageSlot.AVATAR,
                            prefs = prefs,
                            contentDescription = stringResource(R.string.avatar_description),
                            modifier = Modifier
                                .size(74.dp)
                                .clip(CircleShape)
                                .background(NightInk.midnight),
                            contentScale = ContentScale.Crop,
                            revision = imageRevision,
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_avatar_title),
                                color = NightInk.text,
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.settings_art_local_only),
                                color = NightInk.muted,
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Row {
                                TextButton(
                                    onClick = {
                                        avatarPicker.launch(
                                            PickVisualMediaRequest(
                                                ActivityResultContracts.PickVisualMedia.ImageOnly,
                                            ),
                                        )
                                    },
                                    contentPadding = PaddingValues(0.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.settings_replace),
                                        color = NightInk.rose,
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                TextButton(
                                    onClick = { resetArt(ImageSlot.AVATAR) },
                                    contentPadding = PaddingValues(0.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.settings_reset),
                                        color = NightInk.muted,
                                    )
                                }
                            }
                        }
                    }
                }
                NightCard {
                    Column {
                        NightbookSlotImage(
                            slot = ImageSlot.BACKGROUND,
                            prefs = prefs,
                            contentDescription = stringResource(R.string.settings_background_title),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(104.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(NightInk.midnight),
                            contentScale = ContentScale.Crop,
                            revision = imageRevision,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_background_title),
                                    color = NightInk.text,
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = stringResource(R.string.settings_art_local_only),
                                    color = NightInk.muted,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                            TextButton(
                                onClick = {
                                    backgroundPicker.launch(
                                        PickVisualMediaRequest(
                                            ActivityResultContracts.PickVisualMedia.ImageOnly,
                                        ),
                                    )
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp),
                            ) {
                                Text(stringResource(R.string.settings_replace), color = NightInk.rose)
                            }
                            TextButton(
                                onClick = { resetArt(ImageSlot.BACKGROUND) },
                                contentPadding = PaddingValues(horizontal = 6.dp),
                            ) {
                                Text(stringResource(R.string.settings_reset), color = NightInk.muted)
                            }
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.settings_art_credit),
                    color = NightInk.muted,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }

        item(key = "settings-persona-kernel") {
            NightCard(accentStrip = NightInk.rose) {
                Text(
                    text = stringResource(R.string.settings_persona_kernel_title),
                    color = NightInk.rose,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.settings_persona_kernel_hint),
                    color = NightInk.muted,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.settings_persona_version),
                    color = NightInk.work,
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                )
            }
        }

        item(key = "settings-profiles-heading") {
            NightSectionHeader(
                title = stringResource(R.string.settings_profiles_title),
                subtitle = stringResource(R.string.settings_profiles_hint),
            )
        }
        item(key = "settings-profiles") {
            NightCard {
                OutlinedTextField(
                    value = customQuotes,
                    onValueChange = { customQuotes = it.take(4_000) },
                    label = { Text(stringResource(R.string.settings_quotes_label)) },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.settings_quotes_hint),
                    color = NightInk.muted,
                    style = MaterialTheme.typography.labelSmall,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = impressionProfile,
                    onValueChange = { impressionProfile = it.take(400) },
                    label = { Text(stringResource(R.string.settings_impression_label)) },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        prefs.userCustomQuotes = customQuotes
                        prefs.userImpressionProfile = impressionProfile
                        customQuotes = prefs.userCustomQuotes
                        impressionProfile = prefs.userImpressionProfile
                        onNotify(context.getString(R.string.settings_profiles_saved))
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.settings_profiles_save))
                }
            }
        }
    }

    fun LazyListScope.roleSettings() {
        item(key = "settings-launcher-icon") {
            LauncherIconSettings(permissionRefreshTick, onNotify)
        }
        item(key = "settings-character-persona") {
            CharacterPersonaSettings(persona) {
                prefs.characterPersona = it
                persona = prefs.characterPersona
                onNotify("角色人设已保存。")
            }
        }
        item(key = "settings-covenant-prefs") {
            NightCovenantPreferencesCard(prefs, onNotify)
        }
        item(key = "settings-dual-profile") {
            DualProfileSettings(dao, userProfiles, characterProfiles, onNotify)
        }
        appearanceSettings()
        item(key = "settings-live-profile-preview") {
            LiveProfilePreview(persona, userProfiles + characterProfiles)
        }
    }

    fun LazyListScope.dataSettings() {
        item(key = "settings-version") {
            val version = remember(context) {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.6.2"
            }
            val databaseStatus by produceState("正在检查数据库…", database) {
                value = try {
                    val schema = withContext(Dispatchers.IO) { database.openHelper.readableDatabase.version }
                    "Room v$schema · 可读取"
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    "数据库暂不可读取"
                }
            }
            NightCard(Modifier.fillMaxWidth()) {
                NightSectionHeader("版本与存储", subtitle = "Nightbook $version",
                    trailing = { NightBadge(databaseStatus, accent = if (databaseStatus.endsWith("· 可读取")) MintStatus else BeerGold) })
            }
        }
        item(key = "settings-cleanup-heading") {
            NightSectionHeader(
                title = stringResource(R.string.settings_cleanup_title),
                subtitle = stringResource(R.string.settings_cleanup_hint),
            )
        }
        item(key = "settings-cleanup") {
            NightCard {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { setCleanupStart(1) }) {
                        Text(stringResource(R.string.settings_cleanup_24h), color = NightInk.work)
                    }
                    TextButton(onClick = { setCleanupStart(7) }) {
                        Text(stringResource(R.string.settings_cleanup_7d), color = NightInk.work)
                    }
                    TextButton(onClick = { setCleanupStart(30) }) {
                        Text(stringResource(R.string.settings_cleanup_30d), color = NightInk.work)
                    }
                }
                OutlinedTextField(
                    value = cleanupStart,
                    onValueChange = { cleanupStart = it.take(20) },
                    label = { Text(stringResource(R.string.settings_cleanup_start)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = cleanupEnd,
                    onValueChange = { cleanupEnd = it.take(20) },
                    label = { Text(stringResource(R.string.settings_cleanup_end)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                CleanupCheck(
                    label = stringResource(R.string.settings_cleanup_notifications),
                    checked = cleanupNotif,
                    onChecked = { cleanupNotif = it },
                )
                CleanupCheck(
                    label = stringResource(R.string.settings_cleanup_reviews),
                    checked = cleanupReviews,
                    onChecked = { cleanupReviews = it },
                )
                CleanupCheck(
                    label = stringResource(R.string.settings_cleanup_chat),
                    checked = cleanupChat,
                    onChecked = { cleanupChat = it },
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.settings_cleanup_redline),
                    color = NightInk.warning,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = ::previewCleanup,
                    enabled = !cleanupBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (cleanupBusy) {
                            stringResource(R.string.settings_cleanup_counting)
                        } else {
                            stringResource(R.string.settings_cleanup_preview)
                        },
                    )
                }
            }
        }

        item(key = "settings-backup-heading") {
            NightSectionHeader(
                title = stringResource(R.string.settings_backup_title),
                subtitle = stringResource(R.string.settings_backup_hint),
            )
        }
        item(key = "settings-backup") {
            NightCard {
                Text(
                    text = stringResource(R.string.settings_backup_scope),
                    color = NightInk.muted,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            val stamp = LocalDateTime.now().format(
                                DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.US),
                            )
                            exportLauncher.launch("nightbook-backup-$stamp.json")
                        },
                        enabled = !backupBusy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.settings_export))
                    }
                    Button(
                        onClick = {
                            importLauncher.launch(
                                arrayOf("application/json", "text/plain", "application/octet-stream"),
                            )
                        },
                        enabled = !backupBusy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.settings_restore))
                    }
                }
            }
        }
    }

    val focusManager = LocalFocusManager.current
    var page by rememberSaveable { mutableStateOf(SettingsPage.APPEARANCE) }
    if (excludedVisible) ExcludedNotificationsDialog(dao, onDismiss = { excludedVisible = false })
    val pageStates = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(
            selectedTabIndex = page.ordinal,
            edgePadding = 12.dp,
            containerColor = BgObsidian.copy(alpha = 0.72f),
            contentColor = NazunaViolet,
        ) {
            SettingsPage.entries.forEach { tab ->
                Tab(
                    selected = tab == page,
                    onClick = {
                        if (tab != page) {
                            focusManager.clearFocus(force = true)
                            page = tab
                        }
                    },
                    selectedContentColor = NazunaViolet,
                    unselectedContentColor = NightInk.muted,
                    text = { Text(stringResource(tab.label), maxLines = 1) },
                )
            }
        }
        pageStates.SaveableStateProvider(page.name) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (page) {
                    SettingsPage.CAPTURE -> captureSettings()
                    SettingsPage.MODELS -> modelSettings()
                    SettingsPage.REVIEWS -> reviewSettings()
                    SettingsPage.APPEARANCE -> roleSettings()
                    SettingsPage.DATA -> dataSettings()
                }
            }
        }
    }

    if (showWhitelistDialog) {
        WhitelistDialog(
            initial = prefs.notificationWhitelist,
            onDismiss = { showWhitelistDialog = false },
            onSave = { selected ->
                prefs.notificationWhitelist = selected
                whitelistCount = selected.size
                showWhitelistDialog = false
                onNotify(context.getString(R.string.settings_whitelist_saved, selected.size))
            },
        )
    }

    cleanupCounts?.let { counts ->
        AlertDialog(
            onDismissRequest = {
                if (!cleanupBusy) {
                    cleanupCounts = null
                    pendingCleanupRange = null
                }
            },
            containerColor = NightInk.card.copy(alpha = 1f),
            title = {
                Text(
                    text = stringResource(R.string.settings_cleanup_confirm_title),
                    color = NightInk.text,
                )
            },
            text = {
                Column {
                    Text(
                        text = stringResource(
                            R.string.settings_cleanup_counts,
                            counts.notificationLogs,
                            counts.reviewRecords,
                            counts.chatMessages,
                        ),
                        color = NightInk.text,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.settings_cleanup_redline),
                        color = NightInk.warning,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = ::executeCleanup,
                    enabled = !cleanupBusy,
                ) {
                    Text(stringResource(R.string.settings_cleanup_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        if (!cleanupBusy) {
                            cleanupCounts = null
                            pendingCleanupRange = null
                        }
                    },
                    enabled = !cleanupBusy,
                ) {
                    Text(stringResource(R.string.quick_cancel))
                }
            },
        )
    }

    pendingRestoreUri?.let { uri ->
        AlertDialog(
            onDismissRequest = {
                if (!backupBusy) pendingRestoreUri = null
            },
            containerColor = NightInk.card.copy(alpha = 1f),
            title = {
                Text(
                    text = stringResource(R.string.settings_restore_confirm_title),
                    color = NightInk.text,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.settings_restore_confirm_message),
                    color = NightInk.muted,
                )
            },
            confirmButton = {
                Button(
                    onClick = { restoreBackup(uri) },
                    enabled = !backupBusy,
                ) {
                    Text(stringResource(R.string.settings_restore))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRestoreUri = null },
                    enabled = !backupBusy,
                ) {
                    Text(stringResource(R.string.quick_cancel))
                }
            },
        )
    }
}

@Composable
private fun CleanupCheck(
    label: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChecked(!checked) }
            .padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChecked)
        Text(
            text = label,
            color = NightInk.text,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private fun hasPhotoReadPermission(context: Context): Boolean = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
        context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) ==
            PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) ==
            PackageManager.PERMISSION_GRANTED
    }

    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
        context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) ==
            PackageManager.PERMISSION_GRANTED

    else ->
        context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
}

@Composable
private fun PermissionRow(
    title: String,
    description: String,
    granted: Boolean,
    connected: Boolean? = null,
    onClick: () -> Unit,
) {
    val ok = granted && connected != false
    val status = when {
        connected == false -> stringResource(R.string.permission_listener_not_connected)
        granted -> stringResource(R.string.permission_granted)
        else -> stringResource(R.string.permission_missing)
    }
    val statusColor = when {
        connected == false -> NightInk.warning
        granted -> NightInk.healthy
        else -> NightInk.warning
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(
                    if (ok) NightInk.healthy else NightInk.warning,
                    CircleShape,
                ),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = NightInk.text,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            )
            Text(
                text = description,
                color = NightInk.muted,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = status,
            color = statusColor,
            style = MaterialTheme.typography.labelSmall,
        )
        Spacer(Modifier.width(4.dp))
        Text("›", color = NightInk.muted, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun PermissionDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Color.White.copy(alpha = 0.06f)),
    )
}

@Composable
private fun WhitelistDialog(
    initial: Set<String>,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var selected by remember(initial) { mutableStateOf(initial) }
    var apps by remember { mutableStateOf<List<AppEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { loadInstalledApps(context, initial) }
        loading = false
    }

    val filtered = remember(apps, query) {
        if (query.isBlank()) {
            apps
        } else {
            apps.filter {
                it.label.contains(query, ignoreCase = true) ||
                    it.packageName.contains(query, ignoreCase = true)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = NightInk.card.copy(alpha = 1f),
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.88f)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_whitelist_dialog_title),
                            color = NightInk.text,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                        )
                        Text(
                            text = stringResource(R.string.settings_whitelist_selected, selected.size),
                            color = NightInk.muted,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.quick_cancel), color = NightInk.muted)
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.settings_whitelist_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                if (loading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = NightInk.rose)
                    }
                } else {
                    if (filtered.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.settings_whitelist_no_apps),
                                color = NightInk.muted,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        ) {
                            items(filtered, key = { it.packageName }) { app ->
                                val checked = app.packageName in selected
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selected = if (checked) {
                                                selected - app.packageName
                                            } else {
                                                selected + app.packageName
                                            }
                                        }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { value ->
                                            selected = if (value) {
                                                selected + app.packageName
                                            } else {
                                                selected - app.packageName
                                            }
                                        },
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.label,
                                            color = NightInk.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = app.packageName,
                                            color = NightInk.muted,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onSave(selected) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.settings_whitelist_save))
                }
            }
        }
    }
}

private data class AppEntry(val packageName: String, val label: String)

private fun loadInstalledApps(context: Context, currentWhitelist: Set<String>): List<AppEntry> {
    val byPackage = LinkedHashMap<String, AppEntry>()
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    runCatching {
        context.packageManager.queryIntentActivities(launcherIntent, 0).forEach { info ->
            val packageName = info.activityInfo?.packageName ?: return@forEach
            if (packageName == context.packageName) return@forEach
            byPackage[packageName] = AppEntry(packageName, appLabel(context, packageName))
        }
    }
    currentWhitelist.forEach { packageName ->
        if (packageName != context.packageName) {
            byPackage.putIfAbsent(packageName, AppEntry(packageName, appLabel(context, packageName)))
        }
    }
    return byPackage.values.sortedBy { it.label.lowercase(Locale.ROOT) }
}

private fun appLabel(context: Context, packageName: String): String = try {
    val info = context.packageManager.getApplicationInfo(packageName, 0)
    context.packageManager.getApplicationLabel(info).toString().ifBlank { packageName }
} catch (_: Exception) {
    packageName
}

private fun isNotificationListenerEnabled(context: Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val powerManager = context.getSystemService(PowerManager::class.java) ?: return false
    return powerManager.isIgnoringBatteryOptimizations(context.packageName)
}

private fun openNotificationAccessDetail(context: Context): Boolean {
    val component = android.content.ComponentName(
        context,
        NightNotificationListener::class.java,
    ).flattenToString()
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component)
    } else {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }
    if (openSettingsIntent(context, intent)) return true
    return openSettingsIntent(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
}

private fun openSettingsIntent(context: Context, intent: Intent): Boolean = try {
    context.startActivity(intent)
    true
} catch (_: Exception) {
    false
}

private fun openBatterySettings(context: Context): Boolean =
    openSettingsIntent(
        context,
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
    )

@Composable
private fun ScheduleHealthSettings(permissionsChanged: Int, onNotify: (String) -> Unit) {
    val context = LocalContext.current
    val health = remember(context, permissionsChanged) { SummaryScheduler.diagnoseScheduleHealth(context) }
    NightCard(Modifier.fillMaxWidth()) {
        NightSectionHeader(
            title = "调度健康",
            trailing = { NightBadge(if (health.healthy) "正常" else "需检查", accent = if (health.healthy) MintStatus else BeerGold) },
        )
        Spacer(Modifier.height(10.dp))
        Text(if (health.exactAlarmsAllowed) "精确闹钟 · 已允许" else "精确闹钟 · 待授权",
            color = if (health.exactAlarmsAllowed) MintStatus else BeerGold, style = MaterialTheme.typography.bodyMedium)
        Text(if (health.batteryOptimizationIgnored) "电池优化 · 已豁免" else "电池优化 · 可能延迟复盘",
            color = if (health.batteryOptimizationIgnored) MintStatus else BeerGold, style = MaterialTheme.typography.bodyMedium)
        if (!health.healthy) Row(Modifier.horizontalScroll(rememberScrollState())) {
            if (!health.exactAlarmsAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                TextButton(onClick = {
                    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.fromParts("package", context.packageName, null))
                    if (!openSettingsIntent(context, intent)) onNotify("无法打开精确闹钟设置。")
                }) { Text("精确闹钟设置") }
            }
            if (!health.batteryOptimizationIgnored) {
                TextButton(onClick = {
                    if (!openBatterySettings(context)) onNotify("无法打开电池优化设置。")
                }) { Text("电池优化设置") }
            }
        }
    }
}
