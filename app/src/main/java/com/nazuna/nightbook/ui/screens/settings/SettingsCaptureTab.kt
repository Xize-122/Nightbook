package com.nazuna.nightbook.ui.screens

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.review.AiMessageFilter
import com.nazuna.nightbook.review.ApiUsageSource
import com.nazuna.nightbook.review.PhoneStatsCollector
import com.nazuna.nightbook.service.NightNotificationListener
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.DangerCrimson
import com.nazuna.nightbook.ui.MintStatus
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.TextMuted
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.VendingCyan
import com.nazuna.nightbook.ui.components.NightDivider
import com.nazuna.nightbook.ui.components.NightInfoBanner
import com.nazuna.nightbook.ui.components.NightModalSheet
import com.nazuna.nightbook.ui.components.NightSettingToggleRow
import com.nazuna.nightbook.ui.components.nightChipBorder
import com.nazuna.nightbook.ui.components.nightChipColors
import com.nazuna.nightbook.ui.components.nightPrimaryButtonColors
import com.nazuna.nightbook.ui.components.nightTextFieldColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun SettingsCaptureTab(
    permissionRefreshTick: Int,
    restoreRevision: Int,
    onNotify: (String) -> Unit,
    onOpenScreenshotInbox: () -> Unit,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val prefs = remember(appContext) { AppPrefs(appContext) }
    val dao = remember(appContext) { NightbookDatabase.get(appContext).dao() }
    val scope = rememberCoroutineScope()

    var listenerEnabled by remember { mutableStateOf(isNotificationListenerEnabled(context)) }
    var usageEnabled by remember { mutableStateOf(PhoneStatsCollector.hasUsageAccess(context)) }
    var batteryEnabled by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    var photoEnabled by remember { mutableStateOf(hasPhotoReadPermission(context)) }
    var listenerConnected by remember { mutableStateOf(NightNotificationListener.isConnected()) }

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

    var screenshotMode by remember(restoreRevision) { mutableStateOf(prefs.screenshotMode) }
    var excludedVisible by rememberSaveable { mutableStateOf(false) }
    var showWhitelistDialog by remember { mutableStateOf(false) }
    var whitelistCount by remember(restoreRevision) { mutableIntStateOf(prefs.notificationWhitelist.size) }
    var aiFilterEnabled by remember(restoreRevision) { mutableStateOf(prefs.aiMessageFilterEnabled) }
    var aiFilterRunning by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "settings-notification-recovery") {
            NightCard {
                NightSectionHeader("截图收件箱", accent = BeerGold)
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    listOf("PROMPT" to "每次提示", "SILENT" to "静默收集", "OFF" to "关闭").forEach { (mode, name) ->
                        FilterChip(
                            selected = screenshotMode == mode,
                            onClick = {
                                prefs.screenshotMode = mode
                                screenshotMode = mode
                            },
                            label = { Text(name) },
                            shape = RoundedCornerShape(10.dp),
                            colors = nightChipColors(BeerGold),
                            border = nightChipBorder(screenshotMode == mode, BeerGold),
                        )
                    }
                }
                TextButton(
                    onClick = onOpenScreenshotInbox,
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                ) { Text("查看待确认截图 ›", color = VendingCyan) }
            }
        }
        item(key = "settings-exclusion-retention") {
            NightCard(Modifier.fillMaxWidth()) {
                NightSectionHeader("最近排除", subtitle = "已排除的通知保留 48 小时，可在清理前恢复。", accent = NazunaViolet)
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = { excludedVisible = true },
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                ) { Text("打开最近排除列表 ›", color = NazunaViolet) }
            }
        }
        item(key = "settings-permissions-heading") {
            NightSectionHeader(
                title = stringResource(R.string.settings_permissions_title),
                subtitle = stringResource(R.string.settings_permissions_hint),
                accent = MintStatus,
            )
        }
        item(key = "settings-permissions") {
            NightCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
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
                        } else if (!openSettingsIntent(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) {
                            onNotify(context.getString(R.string.settings_permission_open_failed))
                        }
                    },
                )
                NightDivider()
                PermissionRow(
                    title = stringResource(R.string.permission_usage),
                    description = stringResource(R.string.permission_usage_desc),
                    granted = usageEnabled,
                    onClick = {
                        if (!openSettingsIntent(context, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))) {
                            onNotify(context.getString(R.string.settings_permission_open_failed))
                        }
                    },
                )
                NightDivider()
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
                NightDivider()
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
                    NightDivider()
                    Column(
                        modifier = Modifier.padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        NightInfoBanner(
                            text = stringResource(R.string.permission_listener_repair_hint),
                            accent = DangerCrimson,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                onClick = {
                                    NightNotificationListener.forceRebind(context)
                                    onNotify(context.getString(R.string.permission_listener_force_rebind_requested))
                                    scope.launch {
                                        repeat(5) {
                                            delay(700L)
                                            listenerConnected = NightNotificationListener.isConnected()
                                            if (listenerConnected) return@launch
                                        }
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 4.dp),
                            ) { Text(stringResource(R.string.permission_listener_force_rebind), color = NazunaViolet) }
                            TextButton(
                                onClick = {
                                    if (!openNotificationAccessDetail(context)) {
                                        onNotify(context.getString(R.string.settings_permission_open_failed))
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 4.dp),
                            ) { Text(stringResource(R.string.permission_listener_open_system), color = NeonRose) }
                        }
                        Text(
                            text = NightNotificationListener.diagnostics(context),
                            color = TextMuted,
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
                accent = VendingCyan,
            )
        }
        item(key = "settings-whitelist") {
            NightCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.settings_whitelist_selected, whitelistCount),
                            color = TextPrimary,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = stringResource(R.string.settings_whitelist_counter_hint),
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    TextButton(onClick = { showWhitelistDialog = true }) {
                        Text(stringResource(R.string.settings_manage), color = NazunaViolet)
                    }
                }
            }
        }
        item(key = "settings-ai-filter-heading") {
            NightSectionHeader(
                title = stringResource(R.string.settings_ai_filter_title),
                subtitle = stringResource(R.string.settings_ai_filter_hint),
                accent = NazunaViolet,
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
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.settings_ai_filter_body),
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    NightSettingToggleRow(
                        title = stringResource(R.string.settings_ai_filter_toggle),
                        subtitle = stringResource(R.string.settings_ai_filter_toggle_hint),
                        checked = aiFilterEnabled,
                        accent = NazunaViolet,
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
                    NightInfoBanner(
                        text = stringResource(R.string.settings_ai_filter_rule),
                        accent = DangerCrimson,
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
                                            usageSource = ApiUsageSource.MANUAL_REVIEW,
                                        )
                                        when {
                                            result.disabled -> onNotify(context.getString(R.string.settings_ai_filter_disabled_hint))
                                            result.error != null && result.evaluated == 0 -> onNotify(
                                                context.getString(R.string.settings_ai_filter_failed, result.error.orEmpty()),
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
                                text = if (aiFilterRunning) stringResource(R.string.settings_ai_filter_running)
                                else stringResource(R.string.settings_ai_filter_run),
                                color = if (aiFilterEnabled) NazunaViolet else TextMuted,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = lastFilterText,
                            color = TextMuted,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }

    if (excludedVisible) {
        ExcludedNotificationsDialog(dao, onDismiss = { excludedVisible = false })
    }
    if (showWhitelistDialog) {
        WhitelistSheet(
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
    val statusColor = if (ok) MintStatus else DangerCrimson
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(statusColor),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = description,
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Spacer(Modifier.width(8.dp))
        NightBadge(label = status, accent = statusColor)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun WhitelistSheet(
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
        if (query.isBlank()) apps
        else apps.filter {
            it.label.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }
    }

    NightModalSheet(
        title = stringResource(R.string.settings_whitelist_dialog_title),
        subtitle = stringResource(R.string.settings_whitelist_selected, selected.size),
        onDismiss = onDismiss,
        footer = {
            Button(
                onClick = { onSave(selected) },
                shape = RoundedCornerShape(14.dp),
                colors = nightPrimaryButtonColors(NazunaViolet),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
            ) { Text(stringResource(R.string.settings_whitelist_save)) }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 500.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.settings_whitelist_search)) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = nightTextFieldColors(NazunaViolet),
                modifier = Modifier.fillMaxWidth(),
            )
            if (loading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator(color = NeonRose) }
            } else if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(R.string.settings_whitelist_no_apps), color = TextSecondary) }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                ) {
                    items(filtered, key = { it.packageName }) { app ->
                        val checked = app.packageName in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    selected = if (checked) selected - app.packageName else selected + app.packageName
                                }
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { value ->
                                    selected = if (value) selected + app.packageName else selected - app.packageName
                                },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.label,
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = app.packageName,
                                    color = TextMuted,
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

private fun isNotificationListenerEnabled(context: Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val powerManager = context.getSystemService(PowerManager::class.java) ?: return false
    return powerManager.isIgnoringBatteryOptimizations(context.packageName)
}

private fun openNotificationAccessDetail(context: Context): Boolean {
    val component = ComponentName(context, NightNotificationListener::class.java).flattenToString()
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component)
    } else {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }
    if (openSettingsIntent(context, intent)) return true
    return openSettingsIntent(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
}

internal fun openSettingsIntent(context: Context, intent: Intent): Boolean = try {
    context.startActivity(intent)
    true
} catch (_: Exception) {
    false
}

internal fun openBatterySettings(context: Context): Boolean =
    openSettingsIntent(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
