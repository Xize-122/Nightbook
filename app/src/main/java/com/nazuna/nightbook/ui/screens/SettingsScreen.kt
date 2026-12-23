package com.nazuna.nightbook.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.service.NightNotificationListener
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.BgNightDeep
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.BorderSubtle
import com.nazuna.nightbook.ui.MintStatus
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.PaperCream
import com.nazuna.nightbook.ui.PaperCreamBorder
import com.nazuna.nightbook.ui.PaperInkPrimary
import com.nazuna.nightbook.ui.PaperInkSecondary
import com.nazuna.nightbook.ui.PaperStubCard
import com.nazuna.nightbook.ui.SurfaceElevated
import com.nazuna.nightbook.ui.SurfaceNight
import com.nazuna.nightbook.ui.TextMuted
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.VendingCyan
import com.nazuna.nightbook.ui.components.InkSketchStamp
import com.nazuna.nightbook.ui.components.NightDivider

private enum class SettingsPage(
    @StringRes val label: Int,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
) {
    APPEARANCE(R.string.settings_page_appearance, "原画槽位 · 3套新图标 · 角色人设", Icons.Outlined.Palette, NeonRose),
    REVIEWS(R.string.settings_page_reviews, "全天复盘时间 · 阶段窗口 · 提醒", Icons.Outlined.Schedule, VendingCyan),
    MODELS(R.string.settings_page_models, "主备 API 节点 · 思考与 Token 上限", Icons.Outlined.AutoAwesome, BeerGold),
    CAPTURE(R.string.settings_page_capture, "支付监听 · 白名单 · 截图与权限", Icons.Outlined.NotificationsActive, NazunaViolet),
    DATA(R.string.settings_page_data, "本地加密备份还原 · 系统诊断日志", Icons.Outlined.Storage, MintStatus),
}

/**
 * Dedicated Full-Screen Scrapbook Settings Console (freed from the bottom dock):
 * Opens on a clean 2-column Boxed Directory Hub with a Warm Cream Profile Stub; tapping any
 * module opens its focused sub-page with clean Back navigation.
 */
@Composable
internal fun SettingsScreen(
    permissionRefreshTick: Int,
    onNotify: (String) -> Unit,
    onArtChanged: () -> Unit,
    onBack: () -> Unit,
    onOpenScreenshotInbox: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) { AppPrefs(context.applicationContext) }
    val focusManager = LocalFocusManager.current
    var activePageName by rememberSaveable { mutableStateOf<String?>(null) }
    val activePage = remember(activePageName) {
        activePageName?.let { name -> SettingsPage.entries.find { it.name == name } }
    }
    val versionLabel = remember(context) {
        runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        }.getOrDefault("")
    }
    var restoreRevision by rememberSaveable { mutableIntStateOf(0) }
    val pageStates = rememberSaveableStateHolder()

    BackHandler(enabled = activePage != null) {
        focusManager.clearFocus(force = true)
        activePageName = null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
    ) {
        // Dedicated Console Top Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(BgObsidian.copy(alpha = 0.92f))
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, BorderSubtle),
                ) {
                    IconButton(
                        onClick = {
                            focusManager.clearFocus(force = true)
                            if (activePage != null) activePageName = null else onBack()
                        },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = BeerGold,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (activePage != null) {
                            "✦ " + stringResource(activePage.label)
                        } else {
                            "✦ 系统与痛本设置"
                        },
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = activePage?.subtitle ?: "按模块分区管理，点选进入对应设置页",
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (versionLabel.isNotBlank()) {
                    NightBadge("v$versionLabel", accent = VendingCyan)
                }
            }
            NightDivider()
        }

        if (activePage == null) {
            val listenerAlive = remember(permissionRefreshTick) { NightNotificationListener.isConnected() }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Box 1: Warm Cream Scrapbook Profile Banner
                PaperStubCard(
                    paperColor = PaperCream,
                    borderColor = PaperCreamBorder,
                    washiTape = NeonRose,
                    modifier = Modifier.padding(top = 4.dp),
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Image(
                            painter = painterResource(R.drawable.art_u03_kuji_star),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.4.dp, PaperCreamBorder, RoundedCornerShape(12.dp)),
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "${prefs.characterPersona.name} · 彻夜痛本",
                                color = PaperInkPrimary,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            Text(
                                text = "对你的称呼：${prefs.characterPersona.userAddress}",
                                color = PaperInkSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (listenerAlive) Color(0xFFD9F9E6) else Color(0xFFFFE4E8),
                                ) {
                                    Text(
                                        text = if (listenerAlive) "● 监听在线" else "○ 监听未连",
                                        color = if (listenerAlive) Color(0xFF15803D) else Color(0xFFBE123C),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFFEAE2FF),
                                ) {
                                    val dailyTime = prefs.summaryPlan.dailyAt.let {
                                        if (it == java.time.LocalTime.MIDNIGHT) "24:00" else it.toString()
                                    }
                                    Text(
                                        text = "每日 $dailyTime",
                                        color = Color(0xFF5B21B6),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Box 2: 2x2 Isolated Module Tiles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SettingsHubTile(
                        page = SettingsPage.APPEARANCE,
                        onClick = { activePageName = SettingsPage.APPEARANCE.name },
                        modifier = Modifier.weight(1f),
                    )
                    SettingsHubTile(
                        page = SettingsPage.REVIEWS,
                        onClick = { activePageName = SettingsPage.REVIEWS.name },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SettingsHubTile(
                        page = SettingsPage.MODELS,
                        onClick = { activePageName = SettingsPage.MODELS.name },
                        modifier = Modifier.weight(1f),
                    )
                    SettingsHubTile(
                        page = SettingsPage.CAPTURE,
                        onClick = { activePageName = SettingsPage.CAPTURE.name },
                        modifier = Modifier.weight(1f),
                    )
                }

                // Wide Box 3: Data & Backup
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceNight.copy(alpha = 0.94f),
                    border = BorderStroke(1.1.dp, MintStatus.copy(alpha = 0.48f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { activePageName = SettingsPage.DATA.name },
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MintStatus.copy(alpha = 0.16f))
                                .border(1.dp, MintStatus.copy(alpha = 0.4f), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = SettingsPage.DATA.icon,
                                contentDescription = null,
                                tint = MintStatus,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(SettingsPage.DATA.label),
                                color = TextPrimary,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = SettingsPage.DATA.subtitle,
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MintStatus,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                // Footer sketch stamp card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BgNightDeep.copy(alpha = 0.78f),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        InkSketchStamp(drawableRes = R.drawable.art_u02_sketch_claw, size = 48)
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "所有数据仅存储在你的本地设备",
                                color = TextPrimary,
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Text(
                                text = "所有 AI 请求直连你配置的模型节点，不经过任何第三方中转。",
                                color = TextMuted,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        } else {
            Box(modifier = Modifier.weight(1f)) {
                pageStates.SaveableStateProvider(activePage.name) {
                    when (activePage) {
                        SettingsPage.APPEARANCE -> SettingsAppearanceTab(
                            permissionRefreshTick = permissionRefreshTick,
                            restoreRevision = restoreRevision,
                            onNotify = onNotify,
                            onArtChanged = onArtChanged,
                        )
                        SettingsPage.REVIEWS -> SettingsReviewsTab(
                            permissionRefreshTick = permissionRefreshTick,
                            restoreRevision = restoreRevision,
                            onNotify = onNotify,
                        )
                        SettingsPage.MODELS -> SettingsModelsTab(
                            permissionRefreshTick = permissionRefreshTick,
                            restoreRevision = restoreRevision,
                            onNotify = onNotify,
                        )
                        SettingsPage.CAPTURE -> SettingsCaptureTab(
                            permissionRefreshTick = permissionRefreshTick,
                            restoreRevision = restoreRevision,
                            onNotify = onNotify,
                            onOpenScreenshotInbox = onOpenScreenshotInbox,
                        )
                        SettingsPage.DATA -> SettingsDataTab(
                            onNotify = onNotify,
                            onBackupRestored = { restoreRevision++ },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsHubTile(
    page: SettingsPage,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .height(126.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = SurfaceNight.copy(alpha = 0.94f),
        border = BorderStroke(1.1.dp, page.accent.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(13.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(page.accent.copy(alpha = 0.16f))
                        .border(1.dp, page.accent.copy(alpha = 0.42f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = page.icon,
                        contentDescription = null,
                        tint = page.accent,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = TextMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(page.label),
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = page.subtitle,
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
