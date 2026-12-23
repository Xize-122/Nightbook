package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.data.displayTitle
import com.nazuna.nightbook.review.NightLedgerInsights
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.BgNightDeep
import com.nazuna.nightbook.ui.BorderHairline
import com.nazuna.nightbook.ui.BorderSubtle
import com.nazuna.nightbook.ui.MintStatus
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.SurfaceNight
import com.nazuna.nightbook.ui.TextMuted
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.VendingCyan
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Clean ledger entry rendered inside a daily isolated ScrapbookSectionBox.
 */
@Composable
internal fun BillRow(
    transaction: TransactionEntity,
    zone: ZoneId,
    beerUnitMode: Boolean,
    beerCanPrice: Double,
    onClick: () -> Unit,
) {
    val income = transaction.type == "INCOME"
    val isNight = !income && NightLedgerInsights.isNightTransaction(transaction.timestamp, zone)
    val accent = when {
        transaction.settlesId != null -> VendingCyan
        income -> MintStatus
        isNight -> NeonRose
        else -> BeerGold
    }
    val icon = when {
        transaction.settlesId != null -> Icons.AutoMirrored.Outlined.CompareArrows
        income -> Icons.Rounded.ArrowDownward
        isNight -> Icons.Outlined.Bedtime
        else -> Icons.AutoMirrored.Outlined.ReceiptLong
    }
    val purposeTag = when {
        transaction.settlesId != null -> "核销回款"
        transaction.type == "EXPENSE" && transaction.purpose == "SPLIT" -> "AA 垫付"
        transaction.type == "EXPENSE" && transaction.purpose == "REIMBURSEMENT" -> "待报销"
        transaction.type == "EXPENSE" && transaction.purpose == "REFUND" -> "退款跟进"
        else -> null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accent.copy(alpha = 0.14f))
                .border(0.9.dp, accent.copy(alpha = 0.38f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(17.dp),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = transaction.displayTitle().ifBlank { stringResource(R.string.unknown_merchant) },
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (purposeTag != null) {
                    NightBadge(label = purposeTag, accent = VendingCyan, shape = RoundedCornerShape(6.dp))
                }
                if (isNight) {
                    NightBadge(label = "夜行", accent = NeonRose, shape = RoundedCornerShape(6.dp))
                }
            }
            Text(
                text = "${transaction.merchant} · ${transaction.category} · " +
                    Instant.ofEpochMilli(transaction.timestamp)
                        .atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("HH:mm", Locale.SIMPLIFIED_CHINESE)) +
                    " · ${transaction.channel}",
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = if (beerUnitMode) {
                (if (income) "+" else "-") + NightLedgerInsights.formatBeerCans(transaction.amount, beerCanPrice)
            } else {
                (if (income) "+" else "-") + "¥" + formatRecordMoney(transaction.amount)
            },
            color = if (income) MintStatus else BeerGold,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.ExtraBold,
                fontFeatureSettings = "tnum",
            ),
        )
    }
}

@Composable
internal fun ReviewDateSelector(
    date: LocalDate,
    canGoNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SurfaceNight.copy(alpha = 0.94f),
        border = BorderStroke(1.1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onPrevious) {
                Icon(Icons.Rounded.ChevronLeft, contentDescription = "前一天", tint = BeerGold)
            }
            Text(
                text = date.format(DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE", Locale.SIMPLIFIED_CHINESE)),
                color = TextPrimary,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
            )
            IconButton(onClick = onNext, enabled = canGoNext) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "后一天",
                    tint = if (canGoNext) BeerGold else TextMuted.copy(alpha = 0.35f),
                )
            }
        }
    }
}

@Composable
internal fun TimelineEventRow(
    event: TimelineItem,
    selectedReviewDate: LocalDate,
    zone: ZoneId,
    isFirst: Boolean,
    isLast: Boolean,
) {
    val at = Instant.ofEpochMilli(event.time).atZone(zone)
    val stamp = if (at.toLocalDate() > selectedReviewDate && at.toLocalTime() == LocalTime.MIDNIGHT) {
        "24:00"
    } else {
        at.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))
    }
    val nodeAccent = when {
        event.id.startsWith("bill-") -> BeerGold
        event.id.startsWith("task-") -> MintStatus
        else -> NeonRose
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stamp,
            color = TextSecondary,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(42.dp),
        )
        Column(
            modifier = Modifier
                .width(14.dp)
                .fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .width(1.5.dp)
                    .weight(1f)
                    .background(if (isFirst) Color.Transparent else BorderHairline),
            )
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(nodeAccent),
            )
            Box(
                modifier = Modifier
                    .width(1.5.dp)
                    .weight(1f)
                    .background(if (isLast) Color.Transparent else BorderHairline),
            )
        }
        Surface(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 4.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = event.open),
            shape = RoundedCornerShape(10.dp),
            color = BgNightDeep.copy(alpha = 0.85f),
            border = BorderStroke(0.95.dp, BorderSubtle),
        ) {
            Text(
                text = event.label,
                color = TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }
}
