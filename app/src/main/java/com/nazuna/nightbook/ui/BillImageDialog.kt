package com.nazuna.nightbook.ui

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.nazuna.nightbook.review.RecognizedBill
import com.nazuna.nightbook.ui.components.NightInfoBanner
import com.nazuna.nightbook.ui.components.NightModalSheet
import com.nazuna.nightbook.ui.components.nightPrimaryButtonColors

@Composable
internal fun BillImageDialog(
    uri: Uri,
    crop: ClosedFloatingPointRange<Float>,
    candidates: List<RecognizedBill>,
    error: String?,
    onCrop: (ClosedFloatingPointRange<Float>) -> Unit,
    onDismiss: () -> Unit,
    onRecognize: () -> Unit,
    onChoose: (RecognizedBill) -> Unit,
) {
    NightModalSheet(
        title = "截图记账",
        subtitle = "调整纵向裁剪范围，只将账单区域发给当前模型",
        onDismiss = onDismiss,
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(0.85.dp, BorderHairline),
                ) {
                    Text("稍后处理", color = TextSecondary)
                }
                Button(
                    onClick = onRecognize,
                    modifier = Modifier.weight(1.3f),
                    shape = RoundedCornerShape(14.dp),
                    colors = nightPrimaryButtonColors(BeerGold),
                ) {
                    Text(if (error == null) "开始识图" else "重新识图")
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = uri,
                contentDescription = "截图原图",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(BgObsidian),
                contentScale = ContentScale.Fit,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("纵向裁剪范围", color = TextSecondary, style = MaterialTheme.typography.labelMedium)
                NightBadge(
                    label = "${(crop.start * 100).toInt()}% – ${(crop.endInclusive * 100).toInt()}%",
                    accent = BeerGold,
                )
            }
            RangeSlider(value = crop, onValueChange = onCrop)
            error?.let { NightInfoBanner(text = it, accent = DangerCrimson) }
            if (candidates.isNotEmpty()) {
                Text("识别到 ${candidates.size} 条候选账单，点击填入", color = TextSecondary, style = MaterialTheme.typography.labelMedium)
                candidates.forEach { bill ->
                    val amount = bill.amount.takeIf { it > 0 }?.let { "¥$it" } ?: "金额待补"
                    val statusLabel = when (bill.status) {
                        "PAID" -> "已支付"
                        "PENDING" -> "待支付"
                        "FAILED" -> "失败"
                        else -> "待核实"
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = SurfaceElevated,
                        border = BorderStroke(0.75.dp, BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onChoose(bill) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = bill.merchant.ifBlank { "商户待补" },
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(statusLabel, color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                            }
                            Text(
                                text = amount,
                                color = BeerGold,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}
