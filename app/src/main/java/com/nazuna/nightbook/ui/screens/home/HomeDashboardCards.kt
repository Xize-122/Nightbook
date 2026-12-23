package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.NightBgmEntity
import com.nazuna.nightbook.review.NightCounter
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.DangerCrimson
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.TextMuted
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.VendingCyan
import com.nazuna.nightbook.ui.components.NightDivider
import com.nazuna.nightbook.ui.components.NightInfoBanner
import com.nazuna.nightbook.ui.components.nightPrimaryButtonColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun HomeStatusStrip(
    today: LocalDate,
    nightNumber: Int,
    bloodFlavor: String,
    todayBgms: List<NightBgmEntity>,
    prefs: AppPrefs,
) {
    NightCard(
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = today.format(DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.SIMPLIFIED_CHINESE)),
                color = BeerGold,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
            )
            NightBadge(
                label = "★ ${NightCounter.formatEpisode(nightNumber)}",
                accent = NeonRose,
                filled = true,
            )
        }
        val hasSleep = prefs.lastSleepEndedDate == today.toString() && prefs.lastSleepDurationMinutes >= 20
        if (bloodFlavor.isNotBlank() || todayBgms.isNotEmpty() || hasSleep) {
            Spacer(Modifier.height(8.dp))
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
        color = DangerCrimson.copy(alpha = 0.12f),
        borderColor = DangerCrimson.copy(alpha = 0.55f),
        accentStrip = DangerCrimson,
        contentPadding = PaddingValues(13.dp),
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
            color = TextPrimary.copy(alpha = 0.88f),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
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

/**
 * Scheme 5 Dashed-Border Scrapbook Note & Quick Review Box:
 * Combines Nazuna's live note/review quote with clean Phase/Daily review triggers inside one
 * distinctly boxed section.
 */
@Composable
internal fun HomeQuickReviewCard(
    speakerName: String,
    bubbleText: String,
    manualReviewRunning: Boolean,
    nextPreview: String,
    onOpenPhaseReview: () -> Unit,
    onRunDailyReview: () -> Unit,
    onOpenReviewHistory: () -> Unit,
) {
    NightCard(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        borderColor = BeerGold.copy(alpha = 0.62f),
        washiTape = BeerGold,
        dashedBorder = true,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.art_u08_anime_smile),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.2.dp, NeonRose.copy(alpha = 0.65f), RoundedCornerShape(10.dp)),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "✦ ${speakerName}的深夜便签",
                    color = NeonRose,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    text = bubbleText,
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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
                Spacer(Modifier.width(3.dp))
                Text("历史", color = VendingCyan, style = MaterialTheme.typography.labelMedium)
            }
        }
        Spacer(Modifier.height(10.dp))
        NightDivider()
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onOpenPhaseReview,
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp),
                shape = RoundedCornerShape(11.dp),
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
                    .height(40.dp),
                shape = RoundedCornerShape(11.dp),
                border = BorderStroke(1.1.dp, BeerGold.copy(alpha = 0.6f)),
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = if (manualReviewRunning) TextMuted else BeerGold,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (manualReviewRunning) "复盘中…" else "全天复盘",
                    color = if (manualReviewRunning) TextMuted else BeerGold,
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
