package com.nazuna.nightbook.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.BiweeklyManager
import com.nazuna.nightbook.data.CleanupCounts
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.PortableBackup
import com.nazuna.nightbook.review.SummaryScheduler
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.BorderHairline
import com.nazuna.nightbook.ui.DangerCrimson
import com.nazuna.nightbook.ui.MintStatus
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.VendingCyan
import com.nazuna.nightbook.ui.components.NightDialog
import com.nazuna.nightbook.ui.components.NightInfoBanner
import com.nazuna.nightbook.ui.components.nightPrimaryButtonColors
import com.nazuna.nightbook.ui.components.nightTextFieldColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun SettingsDataTab(
    onNotify: (String) -> Unit,
    onBackupRestored: () -> Unit,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val prefs = remember(appContext) { AppPrefs(appContext) }
    val database = remember(appContext) { NightbookDatabase.get(appContext) }
    val scope = rememberCoroutineScope()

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

    var backupBusy by remember { mutableStateOf(false) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }

    fun setCleanupStart(daysAgo: Long) {
        val end = LocalDateTime.now()
        cleanupEnd = end.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US))
        cleanupStart = end.minusDays(daysAgo).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US))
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
                SummaryScheduler.scheduleNext(appContext)
                onBackupRestored()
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "settings-version") {
            val version = remember(context) {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.7.0"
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
                NightSectionHeader(
                    title = "版本与存储",
                    subtitle = "Nightbook $version",
                    accent = VendingCyan,
                    trailing = {
                        NightBadge(
                            label = databaseStatus,
                            accent = if (databaseStatus.endsWith("· 可读取")) MintStatus else BeerGold,
                        )
                    },
                )
            }
        }
        item(key = "settings-cleanup-heading") {
            NightSectionHeader(
                title = stringResource(R.string.settings_cleanup_title),
                subtitle = stringResource(R.string.settings_cleanup_hint),
                accent = DangerCrimson,
            )
        }
        item(key = "settings-cleanup") {
            NightCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { setCleanupStart(1) }) {
                            Text(stringResource(R.string.settings_cleanup_24h), color = NazunaViolet)
                        }
                        TextButton(onClick = { setCleanupStart(7) }) {
                            Text(stringResource(R.string.settings_cleanup_7d), color = NazunaViolet)
                        }
                        TextButton(onClick = { setCleanupStart(30) }) {
                            Text(stringResource(R.string.settings_cleanup_30d), color = NazunaViolet)
                        }
                    }
                    OutlinedTextField(
                        value = cleanupStart,
                        onValueChange = { cleanupStart = it.take(20) },
                        label = { Text(stringResource(R.string.settings_cleanup_start)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = nightTextFieldColors(NazunaViolet),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = cleanupEnd,
                        onValueChange = { cleanupEnd = it.take(20) },
                        label = { Text(stringResource(R.string.settings_cleanup_end)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = nightTextFieldColors(NazunaViolet),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    CleanupCheck(stringResource(R.string.settings_cleanup_notifications), cleanupNotif) { cleanupNotif = it }
                    CleanupCheck(stringResource(R.string.settings_cleanup_reviews), cleanupReviews) { cleanupReviews = it }
                    CleanupCheck(stringResource(R.string.settings_cleanup_chat), cleanupChat) { cleanupChat = it }
                    NightInfoBanner(
                        text = stringResource(R.string.settings_cleanup_redline),
                        accent = DangerCrimson,
                    )
                    Button(
                        onClick = ::previewCleanup,
                        enabled = !cleanupBusy,
                        shape = RoundedCornerShape(12.dp),
                        colors = nightPrimaryButtonColors(NazunaViolet),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (cleanupBusy) stringResource(R.string.settings_cleanup_counting)
                            else stringResource(R.string.settings_cleanup_preview),
                        )
                    }
                }
            }
        }
        item(key = "settings-backup-heading") {
            NightSectionHeader(
                title = stringResource(R.string.settings_backup_title),
                subtitle = stringResource(R.string.settings_backup_hint),
                accent = MintStatus,
            )
        }
        item(key = "settings-backup") {
            NightCard {
                Text(
                    text = stringResource(R.string.settings_backup_scope),
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.US))
                            exportLauncher.launch("nightbook-backup-$stamp.json")
                        },
                        enabled = !backupBusy,
                        shape = RoundedCornerShape(12.dp),
                        colors = nightPrimaryButtonColors(NazunaViolet),
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.settings_export)) }
                    OutlinedButton(
                        onClick = {
                            importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                        },
                        enabled = !backupBusy,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.85.dp, BorderHairline),
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.settings_restore), color = TextPrimary) }
                }
            }
        }
    }

    cleanupCounts?.let { counts ->
        NightDialog(
            title = stringResource(R.string.settings_cleanup_confirm_title),
            onDismiss = {
                if (!cleanupBusy) {
                    cleanupCounts = null
                    pendingCleanupRange = null
                }
            },
            confirmButton = {
                Button(
                    onClick = ::executeCleanup,
                    enabled = !cleanupBusy,
                    shape = RoundedCornerShape(12.dp),
                    colors = nightPrimaryButtonColors(DangerCrimson),
                ) { Text(stringResource(R.string.settings_cleanup_confirm)) }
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
                ) { Text(stringResource(R.string.quick_cancel), color = TextSecondary) }
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(
                        R.string.settings_cleanup_counts,
                        counts.notificationLogs,
                        counts.reviewRecords,
                        counts.chatMessages,
                    ),
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.settings_cleanup_redline),
                    color = DangerCrimson,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }

    pendingRestoreUri?.let { uri ->
        NightDialog(
            title = stringResource(R.string.settings_restore_confirm_title),
            onDismiss = { if (!backupBusy) pendingRestoreUri = null },
            confirmButton = {
                Button(
                    onClick = { restoreBackup(uri) },
                    enabled = !backupBusy,
                    shape = RoundedCornerShape(12.dp),
                    colors = nightPrimaryButtonColors(NazunaViolet),
                ) { Text(stringResource(R.string.settings_restore)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRestoreUri = null },
                    enabled = !backupBusy,
                ) { Text(stringResource(R.string.quick_cancel), color = TextSecondary) }
            },
        ) {
            Text(
                text = stringResource(R.string.settings_restore_confirm_message),
                color = TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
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
            .clip(RoundedCornerShape(10.dp))
            .clickable { onChecked(!checked) }
            .padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChecked)
        Text(
            text = label,
            color = TextPrimary,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
