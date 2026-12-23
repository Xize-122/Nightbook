package com.nazuna.nightbook.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.SpaceDashboard
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.ImageSlot
import com.nazuna.nightbook.review.NightPhase
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.BgNightDeep
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.BorderHairline
import com.nazuna.nightbook.ui.BorderSubtle
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightbookSlotImage
import com.nazuna.nightbook.ui.SurfaceElevated
import com.nazuna.nightbook.ui.SurfaceNight
import com.nazuna.nightbook.ui.TextMuted
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.VendingCyan

internal enum class MainTab(
    @StringRes val labelRes: Int,
    val outlinedIcon: ImageVector,
    val filledIcon: ImageVector,
    val accent: Color,
) {
    HOME(R.string.tab_home, Icons.Outlined.SpaceDashboard, Icons.Filled.SpaceDashboard, NeonRose),
    BILLS(R.string.tab_bills, Icons.AutoMirrored.Outlined.ReceiptLong, Icons.AutoMirrored.Filled.ReceiptLong, BeerGold),
    NOTES(R.string.tab_notes, Icons.AutoMirrored.Outlined.MenuBook, Icons.AutoMirrored.Filled.MenuBook, VendingCyan),
    CHAT(R.string.tab_chat, Icons.Outlined.Forum, Icons.Filled.Forum, NazunaViolet),
}

internal data class NeonNotice(val id: Long, val text: String)

internal data class ChoiceSheetAction(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val accent: Color,
    val onClick: () -> Unit,
)

/**
 * Scheme 5 Compact Scrapbook Top Bar:
 * Clean boxed page title + circadian phase pill + top-right framed Nazuna sticker avatar
 * that opens the dedicated Settings Console.
 */
@Composable
internal fun NightTopBar(
    tab: MainTab,
    phase: NightPhase,
    sleepBarrierActive: Boolean,
    prefs: AppPrefs,
    imageRevision: Int,
    onOpenSleepRoom: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val accent = tab.accent
    val nightLabel = if (sleepBarrierActive) "☽ 陪睡结界中" else phase.badge
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(BgObsidian.copy(alpha = 0.88f))
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Text(
                    text = "✦",
                    color = accent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black,
                )
                Text(
                    text = stringResource(tab.labelRes),
                    color = TextPrimary,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            NightBadge(
                label = if (tab == MainTab.CHAT) "双档案生效" else nightLabel,
                accent = if (sleepBarrierActive) VendingCyan else accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenSleepRoom),
            )
            // Top-right framed Nazuna avatar sticker -> opens Settings Console
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(SurfaceElevated)
                    .border(1.4.dp, NeonRose.copy(alpha = 0.78f), RoundedCornerShape(11.dp))
                    .clickable(onClick = onOpenSettings),
            ) {
                NightbookSlotImage(
                    slot = ImageSlot.AVATAR,
                    prefs = prefs,
                    contentDescription = "打开设置",
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop,
                    revision = imageRevision,
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(15.dp)
                        .clip(RoundedCornerShape(topStart = 6.dp))
                        .background(BgObsidian.copy(alpha = 0.9f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = null,
                        tint = BeerGold,
                        modifier = Modifier.size(10.dp),
                    )
                }
            }
        }
        NightDivider()
    }
}

/**
 * Scheme 5 Floating Scrapbook Capsule Dock:
 * 4 primary tabs (主台 / 账本 / 手帐 / 对话) + centered glowing `+` quick-command orb.
 */
@Composable
internal fun NightBottomDock(
    selected: MainTab,
    onSelect: (MainTab) -> Unit,
    onQuickAdd: () -> Unit,
) {
    val dockShape = RoundedCornerShape(28.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, BgObsidian.copy(alpha = 0.96f)),
                ),
            )
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Surface(
            shape = dockShape,
            color = SurfaceNight.copy(alpha = 0.97f),
            shadowElevation = 14.dp,
            border = BorderStroke(1.2.dp, NeonRose.copy(alpha = 0.42f)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                DockTabButton(
                    tab = MainTab.HOME,
                    active = selected == MainTab.HOME,
                    onClick = { onSelect(MainTab.HOME) },
                    modifier = Modifier.weight(1f),
                )
                DockTabButton(
                    tab = MainTab.BILLS,
                    active = selected == MainTab.BILLS,
                    onClick = { onSelect(MainTab.BILLS) },
                    modifier = Modifier.weight(1f),
                )

                // Centered Glowing Star '+' Quick-Command Orb
                Box(
                    modifier = Modifier.padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        onClick = onQuickAdd,
                        shape = CircleShape,
                        color = Color.Transparent,
                        shadowElevation = 8.dp,
                        border = BorderStroke(1.2.dp, Color.White.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(listOf(VendingCyan, NazunaViolet, NeonRose)),
                            ),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "快捷指令",
                                tint = BgObsidian,
                                modifier = Modifier.size(25.dp),
                            )
                        }
                    }
                }

                DockTabButton(
                    tab = MainTab.NOTES,
                    active = selected == MainTab.NOTES,
                    onClick = { onSelect(MainTab.NOTES) },
                    modifier = Modifier.weight(1f),
                )
                DockTabButton(
                    tab = MainTab.CHAT,
                    active = selected == MainTab.CHAT,
                    onClick = { onSelect(MainTab.CHAT) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DockTabButton(
    tab: MainTab,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillBg by animateColorAsState(
        targetValue = if (active) tab.accent else Color.Transparent,
        animationSpec = tween(180),
        label = "dock-pill",
    )
    val contentTint by animateColorAsState(
        targetValue = if (active) BgObsidian else TextSecondary,
        animationSpec = tween(180),
        label = "dock-tint",
    )
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(pillBg)
            .selectable(
                selected = active,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(
            imageVector = if (active) tab.filledIcon else tab.outlinedIcon,
            contentDescription = null,
            modifier = Modifier.size(19.dp),
            tint = contentTint,
        )
        Text(
            text = stringResource(tab.labelRes),
            color = contentTint,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun NightTopNotice(
    notice: NeonNotice?,
    modifier: Modifier = Modifier,
) {
    var displayedText by remember { mutableStateOf("") }
    LaunchedEffect(notice) {
        if (notice != null) displayedText = notice.text
    }
    AnimatedVisibility(
        visible = notice != null,
        modifier = modifier,
        enter = fadeIn() + slideInVertically(initialOffsetY = { -it / 2 }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { -it / 2 }),
    ) {
        val shape = RoundedCornerShape(14.dp)
        Surface(
            color = SurfaceElevated.copy(alpha = 0.98f),
            shape = shape,
            shadowElevation = 14.dp,
            border = BorderStroke(1.2.dp, NeonRose.copy(alpha = 0.65f)),
        ) {
            Row(
                modifier = Modifier.padding(start = 8.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(R.drawable.art_u08_anime_smile),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, BeerGold.copy(alpha = 0.7f), RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = "✦ " + stringResource(R.string.brand_character),
                        color = BeerGold,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = displayedText,
                        color = TextPrimary,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun NightBusyDialog(
    title: String,
    message: String,
    accent: Color = NeonRose,
    onCancel: (() -> Unit)? = null,
) {
    NightDialog(
        title = title,
        onDismiss = { onCancel?.invoke() },
        confirmButton = {
            if (onCancel != null) {
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.quick_cancel), color = TextSecondary)
                }
            }
        },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CircularProgressIndicator(
                color = accent,
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.2.dp,
            )
            Text(
                text = message,
                color = TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
internal fun NightChoiceSheet(
    title: String,
    subtitle: String? = null,
    actions: List<ChoiceSheetAction>,
    onDismiss: () -> Unit,
) {
    NightModalSheet(
        title = title,
        subtitle = subtitle,
        accent = NeonRose,
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            actions.forEach { action ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BgNightDeep.copy(alpha = 0.85f),
                    border = BorderStroke(1.1.dp, action.accent.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = action.onClick),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(action.accent.copy(alpha = 0.16f))
                                .border(1.dp, action.accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = action.icon,
                                contentDescription = null,
                                tint = action.accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = action.title,
                                color = TextPrimary,
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = action.subtitle,
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
