package com.nazuna.nightbook.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.data.DailyReviewEntity
import com.nazuna.nightbook.review.NightCounter
import java.time.LocalDate
import java.util.Locale

private data class SkylineDay(
    val date: LocalDate,
    val review: DailyReviewEntity?,
    val nightNumber: Int,
    val accent: Color,
    val heightRatio: Float,
    val litWindows: Int,
)

private fun bloodFlavorAccent(flavor: String): Color = when {
    flavor.contains("偏苦") -> DangerCrimson
    flavor.contains("发涩") -> NeonRose
    flavor.contains("微醺") -> BeerGold
    flavor.contains("回甘") -> MintStatus
    flavor.contains("清冽") -> VendingCyan
    else -> NazunaViolet
}

/**
 * 30-Night Call of the Night skyline rendered locally with Compose Canvas.
 * Each skyscraper represents one night: height = screen/late-night intensity,
 * rooftop neon = blood flavor tone, lit windows = recorded activity.
 */
@Composable
internal fun NeonSkylineCard(
    reviews: List<DailyReviewEntity>,
    today: LocalDate,
    anchorDate: LocalDate?,
    onOpenReview: (DailyReviewEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val byDate = remember(reviews) { reviews.associateBy { it.date } }
    val days = remember(byDate, today, anchorDate) {
        (29 downTo 0).map { offset ->
            val date = today.minusDays(offset.toLong())
            val row = byDate[date.toString()]
            val ep = row?.nightNumber ?: NightCounter.nightNumber(date, anchorDate ?: date)
            if (row == null) {
                val baseline = 0.14f + ((date.dayOfYear * 37) % 10) * 0.014f
                SkylineDay(date, null, ep, BorderHairline, baseline, 0)
            } else {
                val intensity = ((row.screenMinutes / 480f) * 0.45f +
                    (row.lateNightMinutes / 90f) * 0.35f + 0.28f).coerceIn(0.32f, 0.96f)
                val windows = ((row.screenMinutes / 90) + if (row.confirmedAt != null) 2 else 1).coerceIn(1, 5)
                SkylineDay(
                    date = date,
                    review = row,
                    nightNumber = ep,
                    accent = bloodFlavorAccent(row.bloodFlavor),
                    heightRatio = intensity,
                    litWindows = windows,
                )
            }
        }
    }

    val defaultSelected = remember(days) {
        days.indexOfLast { it.review != null }.takeIf { it >= 0 } ?: (days.size - 1)
    }
    var selectedIdx by remember(defaultSelected) { mutableIntStateOf(defaultSelected) }
    val active = days.getOrNull(selectedIdx)
    val recordedCount = remember(days) { days.count { it.review != null } }

    NightCard(modifier = modifier.fillMaxWidth()) {
        NightSectionHeader(
            title = "近 30 夜城市天际线",
            subtitle = "轻点任意一栋建筑检视当夜档案",
            accent = VendingCyan,
            trailing = { NightBadge("$recordedCount / 30 夜", accent = NazunaViolet) },
        )
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(BgObsidian)
                .pointerInput(days) {
                    detectTapGestures { offset ->
                        if (size.width <= 0) return@detectTapGestures
                        val idx = ((offset.x / size.width) * days.size).toInt().coerceIn(0, days.lastIndex)
                        if (idx == selectedIdx) {
                            days[idx].review?.let(onOpenReview)
                        } else {
                            selectedIdx = idx
                        }
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(
                            Color(0xFF070A16),
                            Color(0xFF10122A),
                            Color(0xFF191333),
                        ),
                    ),
                )
                val moonPos = Offset(size.width * 0.87f, size.height * 0.22f)
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(NazunaViolet.copy(alpha = 0.28f), NeonRose.copy(alpha = 0.07f), Color.Transparent),
                        center = moonPos,
                        radius = size.height * 0.56f,
                    ),
                    radius = size.height * 0.56f,
                    center = moonPos,
                )
                drawCircle(
                    color = Color(0xFFF3EBFF).copy(alpha = 0.78f),
                    radius = 7.5f * density,
                    center = moonPos,
                )
                drawCircle(
                    color = Color(0xFF0E1025),
                    radius = 6.3f * density,
                    center = Offset(moonPos.x + 3.2f * density, moonPos.y - 1.5f * density),
                )
                listOf(
                    0.09f to 0.18f, 0.21f to 0.12f, 0.36f to 0.20f,
                    0.51f to 0.14f, 0.66f to 0.19f, 0.75f to 0.11f,
                ).forEachIndexed { idx, (fx, fy) ->
                    drawCircle(
                        color = if (idx % 2 == 0) Color.White.copy(alpha = 0.45f) else VendingCyan.copy(alpha = 0.45f),
                        radius = (if (idx % 3 == 0) 1.4f else 1.0f) * density,
                        center = Offset(size.width * fx, size.height * fy),
                    )
                }

                val padX = 8f * density
                val usableW = (size.width - padX * 2).coerceAtLeast(1f)
                val slotW = usableW / days.size
                val barW = (slotW * 0.72f).coerceAtLeast(2f)
                val groundY = size.height - 6f * density
                val maxBuildingH = size.height * 0.72f

                days.forEachIndexed { idx, day ->
                    val x = padX + idx * slotW + (slotW - barW) / 2f
                    val h = (maxBuildingH * day.heightRatio).coerceAtLeast(8f * density)
                    val topY = groundY - h
                    val isSelected = idx == selectedIdx
                    val bodyColor = when {
                        day.review == null -> Color(0xFF171C31).copy(alpha = if (isSelected) 0.95f else 0.65f)
                        isSelected -> SurfaceHighest
                        else -> Color(0xFF1B223C).copy(alpha = 0.94f)
                    }

                    drawRoundRect(
                        color = bodyColor,
                        topLeft = Offset(x, topY),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(2f * density, 2f * density),
                    )

                    if (day.review != null) {
                        drawRect(
                            color = day.accent.copy(alpha = if (isSelected) 1f else 0.76f),
                            topLeft = Offset(x, topY),
                            size = Size(barW, (if (isSelected) 3f else 2f) * density),
                        )
                        val winW = (barW * 0.28f).coerceAtLeast(1.5f)
                        val winH = 2.2f * density
                        for (row in 0 until day.litWindows) {
                            val wy = topY + (6f + row * 6.5f) * density
                            if (wy + winH >= groundY - 2f * density) break
                            val alpha = if (isSelected) 0.92f else 0.52f
                            drawRect(
                                color = day.accent.copy(alpha = alpha),
                                topLeft = Offset(x + barW * 0.16f, wy),
                                size = Size(winW, winH),
                            )
                            if ((row + idx) % 2 == 0) {
                                drawRect(
                                    color = Color(0xFFFFF4D6).copy(alpha = alpha * 0.80f),
                                    topLeft = Offset(x + barW * 0.56f, wy),
                                    size = Size(winW, winH),
                                )
                            }
                        }
                    }
                    if (isSelected) {
                        drawRect(
                            color = day.accent.copy(alpha = 0.14f),
                            topLeft = Offset(x - 1f, 0f),
                            size = Size(barW + 2f, groundY),
                        )
                    }
                }
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(BorderSubtle, NazunaViolet.copy(alpha = 0.45f), BorderSubtle),
                    ),
                    start = Offset(0f, groundY),
                    end = Offset(size.width, groundY),
                    strokeWidth = 1f * density,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        if (active != null) {
            val rev = active.review
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgObsidian.copy(alpha = 0.58f),
                border = BorderStroke(0.75.dp, BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .then(if (rev != null) Modifier.clickable { onOpenReview(rev) } else Modifier),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    NightBadge(
                        label = NightCounter.formatEpisodeCode(active.nightNumber),
                        accent = active.accent,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (rev != null) {
                                "${active.date} · ${rev.bloodFlavor.ifBlank { "已记入夜行档案" }}"
                            } else {
                                "${active.date} · 暂无全天复盘"
                            },
                            color = if (rev != null) TextPrimary else TextSecondary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (rev != null) {
                            val spend = String.format(Locale.US, "%.2f", rev.totalExpense)
                            Text(
                                text = "支出 ¥$spend · 凌晨 ${rev.lateNightMinutes} 分",
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (rev != null) {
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
