package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocalBar
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.NightBgmEntity
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.BorderHairline
import com.nazuna.nightbook.ui.DangerCrimson
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.TextMuted
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.VendingCyan
import com.nazuna.nightbook.ui.components.NightInfoBanner
import com.nazuna.nightbook.ui.components.nightPrimaryButtonColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun HomeStatusStrip(
    today: LocalDate,
    bloodFlavor: String,
    todayBgms: List<NightBgmEntity>,
    prefs: AppPrefs,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = today.format(DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.SIMPLIFIED_CHINESE)),
            color = TextSecondary,
            style = MaterialTheme.typography.labelLarge,
        )
        val hasSleep = prefs.lastSleepEndedDate == today.toString() && prefs.lastSleepDurationMinutes >= 20
        if (bloodFlavor.isNotBlank() || todayBgms.isNotEmpty() || hasSleep) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (bloodFlavor.isNotBlank()) {
                    NightBadge("血味 · $bloodFlavor", accent = NeonRose)
                }
                todayBgms.firstOrNull()?.let { bgm ->
                    val label = "♪ ${bgm.trackTitle}" + if (bgm.artist.isNotBlank()) " — ${bgm.artist}" else ""
                    NightBadge(label.take(28), accent = VendingCyan)
                }
                if (hasSleep) {
                    val h = prefs.lastSleepDurationMinutes / 60
                    val m = prefs.lastSleepDurationMinutes % 60
                    NightBadge("昨晚睡了 ${h}h${m}m", accent = BeerGold)
                }
            }
        }
    }
}

@Composable
internal fun ReviewFailureStrip(
    reason: String,
    running: Boolean,
    onRetry: () -> Unit,
) {
    NightCard(
        color = DangerCrimson.copy(alpha = 0.10f),
        borderColor = DangerCrimson.copy(alpha = 0.35f),
        accentStrip = DangerCrimson,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = DangerCrimson,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.home_retry_title),
                color = DangerCrimson,
                style = MaterialTheme.typography.titleSmall,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = reason,
            color = TextPrimary.copy(alpha = 0.85f),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        TextButton(
            onClick = onRetry,
            enabled = !running,
            contentPadding = PaddingValues(0.dp),
        ) {
            Text(
                text = if (running) {
                    stringResource(R.string.home_retry_running)
                } else {
                    stringResource(R.string.home_retry_action)
                },
                color = if (running) TextMuted else DangerCrimson,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
internal fun HomeMetricsRow(
    spendValue: String,
    screenValue: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HomeMetricCard(
            icon = Icons.Outlined.LocalBar,
            label = stringResource(R.string.home_spend_24h),
            value = spendValue,
            accent = BeerGold,
            modifier = Modifier.weight(1f),
        )
        HomeMetricCard(
            icon = Icons.Outlined.PhoneAndroid,
            label = stringResource(R.string.home_screen_today),
            value = screenValue,
            accent = VendingCyan,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun HomeMetricCard(
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    NightCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(15.dp),
                )
            }
            Text(
                text = label,
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = value,
            color = TextPrimary,
            style = MaterialTheme.typography.headlineMedium.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun HomeQuickReviewCard(
    manualReviewRunning: Boolean,
    nextPreview: String,
    onOpenPhaseReview: () -> Unit,
    onRunDailyReview: () -> Unit,
    onOpenReviewHistory: () -> Unit,
) {
    NightCard(Modifier.fillMaxWidth()) {
        NightSectionHeader(
            title = "快捷复盘",
            accent = NazunaViolet,
            trailing = {
                TextButton(
                    onClick = onOpenReviewHistory,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = null,
                        tint = VendingCyan,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("历史", color = VendingCyan, style = MaterialTheme.typography.labelMedium)
                }
            },
        )
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onOpenPhaseReview,
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp),
                shape = RoundedCornerShape(12.dp),
                colors = nightPrimaryButtonColors(NazunaViolet),
            ) {
                Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("阶段复盘", style = MaterialTheme.typography.labelLarge)
            }
            OutlinedButton(
                onClick = onRunDailyReview,
                enabled = !manualReviewRunning,
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.85.dp, BorderHairline),
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = if (manualReviewRunning) TextMuted else TextPrimary,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (manualReviewRunning) "复盘中…" else "全天复盘",
                    color = if (manualReviewRunning) TextMuted else TextPrimary,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        if (nextPreview.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            NightInfoBanner(
                text = "下集预告 · $nextPreview",
                accent = VendingCyan,
            )
        }
    }
}
