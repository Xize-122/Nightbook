package com.nazuna.nightbook.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.Ledger
import com.nazuna.nightbook.data.MonthlyStatsEntity
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.review.NightLedgerInsights
import com.nazuna.nightbook.review.OverdueReceivableSummary
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.BorderSubtle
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
import com.nazuna.nightbook.ui.components.NightInfoBanner
import com.nazuna.nightbook.ui.components.nightTextFieldColors
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

@Composable
internal fun MonthOverview(
    month: YearMonth,
    transactions: List<TransactionEntity>,
    zone: ZoneId,
    beerUnitMode: Boolean,
    beerCanPrice: Double,
    onToggleBeerUnit: () -> Unit,
    overdue: OverdueReceivableSummary?,
    canGoNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val confirmed = transactions.filter { it.status == "CONFIRMED" }
    val totals = Ledger.totals(confirmed)
    val expense = Ledger.yuan(totals.expense)
    val personal = Ledger.yuan(totals.personal)
    val unrecovered = Ledger.yuan((totals.receivable - totals.recovered).coerceAtLeast(0L))
    val recovered = Ledger.yuan(totals.recovered)
    val income = Ledger.yuan(totals.income)
    val nightBills = confirmed.filter { it.type == "EXPENSE" && NightLedgerInsights.isNightTransaction(it.timestamp, zone) }
    val nightSpend = nightBills.sumOf { it.amount }
    fun fmt(yuan: Double): String = if (beerUnitMode) {
        "≈ " + NightLedgerInsights.formatBeerCans(yuan, beerCanPrice)
    } else {
        "¥" + formatRecordMoney(yuan)
    }
    val portraitRes = if (totals.expense > 0L) R.drawable.nazuna_face_smug else R.drawable.nazuna_face_blush

    NightCard(Modifier.fillMaxWidth()) {
        // Month switcher header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = onPrevious, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.ChevronLeft, contentDescription = "上个月", tint = BeerGold)
            }
            Text(
                text = stringResource(R.string.records_month_label, month.year, month.monthValue),
                color = TextPrimary,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onNext, enabled = canGoNext, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "下个月",
                    tint = if (canGoNext) BeerGold else TextMuted.copy(alpha = 0.35f),
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.records_month_expense),
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    NightBadge(
                        label = if (beerUnitMode) "🍺 罐数 · 切回¥" else "¥ 金额 · 换算罐",
                        accent = BeerGold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onToggleBeerUnit),
                    )
                }
                Text(
                    text = fmt(expense),
                    color = TextPrimary,
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
            Image(
                painter = painterResource(portraitRes),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(BgObsidian)
                    .border(1.dp, BeerGold.copy(alpha = 0.55f), CircleShape),
            )
        }

        Spacer(Modifier.height(12.dp))
        // Proportional capsule breakdown bar
        val openRec = (totals.receivable - totals.recovered).coerceAtLeast(0L)
        val barTotal = (totals.personal + openRec + totals.recovered).coerceAtLeast(1L)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(50))
                .background(BgObsidian.copy(alpha = 0.72f)),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (totals.personal > 0L) {
                Box(
                    Modifier
                        .weight(totals.personal.toFloat() / barTotal)
                        .height(7.dp)
                        .background(NeonRose),
                )
            }
            if (openRec > 0L) {
                Box(
                    Modifier
                        .weight(openRec.toFloat() / barTotal)
                        .height(7.dp)
                        .background(VendingCyan),
                )
            }
            if (totals.recovered > 0L) {
                Box(
                    Modifier
                        .weight(totals.recovered.toFloat() / barTotal)
                        .height(7.dp)
                        .background(MintStatus),
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LedgerMetricTile(label = "个人净承担", value = fmt(personal), dotColor = NeonRose, modifier = Modifier.weight(1f))
            LedgerMetricTile(label = "待收垫付", value = fmt(unrecovered), dotColor = VendingCyan, modifier = Modifier.weight(1f))
            LedgerMetricTile(label = "已核销回款", value = fmt(recovered), dotColor = MintStatus, modifier = Modifier.weight(1f))
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.records_month_income) + " " + fmt(income),
                color = MintStatus,
                style = MaterialTheme.typography.labelMedium,
            )
            Text(
                text = stringResource(R.string.records_confirmed_count, confirmed.size),
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
            )
        }

        if (nightBills.isNotEmpty() || overdue != null) {
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (nightBills.isNotEmpty()) {
                    NightInfoBanner(
                        text = "夜行账（22:00–05:00）：${nightBills.size} 笔 · ${fmt(nightSpend)}",
                        accent = NazunaViolet,
                    )
                }
                if (overdue != null) {
                    NightInfoBanner(
                        text = "待收提醒：${overdue.count} 笔垫付已超 ${overdue.maxDays} 天未回款（¥${formatRecordMoney(overdue.yuan)} / 约 ${NightLedgerInsights.formatBeerCans(overdue.yuan, beerCanPrice)}）",
                        accent = BeerGold,
                    )
                }
            }
        }
    }
}

@Composable
internal fun MonthlyStatsCard(
    month: YearMonth,
    transactions: List<TransactionEntity>,
    aggregate: MonthlyStatsEntity?,
) {
    val liveExpense = Ledger.yuan(Ledger.totals(transactions).expense)
    val completion = aggregate?.todoCompletionRate ?: 0f
    NightCard(Modifier.fillMaxWidth()) {
        NightSectionHeader(
            title = stringResource(R.string.records_monthly_stats),
            subtitle = stringResource(R.string.records_monthly_stats_hint, month.monthValue),
            accent = NazunaViolet,
            trailing = {
                Text(
                    text = "¥" + formatRecordMoney(liveExpense),
                    color = BeerGold,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                )
            },
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LedgerMetricTile(
                label = stringResource(R.string.records_metric_late_days),
                value = "${aggregate?.lateNightDays ?: 0} 天",
                modifier = Modifier.weight(1f),
            )
            LedgerMetricTile(
                label = stringResource(R.string.records_metric_avg_screen),
                value = stringResource(R.string.home_minutes_format, aggregate?.avgScreenMinutes ?: 0),
                modifier = Modifier.weight(1f),
            )
            LedgerMetricTile(
                label = stringResource(R.string.records_metric_completion),
                value = "${(completion.coerceIn(0f, 1f) * 100).toInt()}%",
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.records_monthly_live_hint),
            color = TextMuted,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
internal fun RecordsFilterCard(
    merchantSearch: String,
    onMerchantSearchChange: (String) -> Unit,
    categories: List<String>,
    filterCategory: String,
    onFilterCategory: (String) -> Unit,
    channels: List<String>,
    filterChannel: String,
    onFilterChannel: (String) -> Unit,
    confirmed: List<TransactionEntity>,
) {
    var filtersExpanded by rememberSaveable { mutableStateOf(false) }
    val activeCount = listOf(filterCategory, filterChannel).count { it.isNotEmpty() }
    val sum = Ledger.totals(confirmed)

    NightCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = merchantSearch,
                onValueChange = onMerchantSearchChange,
                placeholder = { Text("搜索商户或用途") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = nightTextFieldColors(BeerGold),
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (filtersExpanded || activeCount > 0) BeerGold.copy(alpha = 0.16f) else SurfaceElevated,
                border = BorderStroke(0.85.dp, if (activeCount > 0) BeerGold.copy(alpha = 0.45f) else BorderSubtle),
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { filtersExpanded = !filtersExpanded },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FilterList,
                        contentDescription = "筛选",
                        tint = if (filtersExpanded || activeCount > 0) BeerGold else TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                    if (activeCount > 0) {
                        Text(
                            text = activeCount.toString(),
                            color = BeerGold,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = filtersExpanded) {
            Column(
                modifier = Modifier.padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BillFilter("类别", categories, filterCategory, onFilterCategory)
                BillFilter("渠道", channels, filterChannel, onFilterChannel)
                if (activeCount > 0 || merchantSearch.isNotBlank()) {
                    TextButton(
                        onClick = {
                            onMerchantSearchChange("")
                            onFilterCategory("")
                            onFilterChannel("")
                        },
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Text("重置筛选", color = TextSecondary)
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = BgObsidian.copy(alpha = 0.52f),
            border = BorderStroke(0.75.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "筛选小计 · 实付 ¥${formatRecordMoney(Ledger.yuan(sum.expense))} · 个人承担 ¥${formatRecordMoney(Ledger.yuan(sum.personal))}",
                    color = TextPrimary,
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    text = "普通收入 ¥${formatRecordMoney(Ledger.yuan(sum.income))} · 核销入账 ¥${formatRecordMoney(Ledger.yuan(sum.recovered))}",
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
internal fun LedgerMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    dotColor: Color? = null,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = BgObsidian.copy(alpha = 0.50f),
        border = BorderStroke(0.75.dp, BorderSubtle),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (dotColor != null) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotColor),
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
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                color = TextPrimary,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal fun formatRecordMoney(value: Double): String {
    val safe = if (value.isFinite() && value >= 0.0) value else 0.0
    return String.format(Locale.US, "%.2f", safe)
}
