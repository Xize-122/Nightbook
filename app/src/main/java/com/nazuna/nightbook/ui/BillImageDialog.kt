package com.nazuna.nightbook.ui

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.nazuna.nightbook.review.RecognizedBill

@OptIn(ExperimentalMaterial3Api::class)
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("截图记账") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                AsyncImage(uri, "截图原图", Modifier.fillMaxWidth().height(220.dp), contentScale = ContentScale.Fit)
                Text("裁剪纵向区域 ${(crop.start * 100).toInt()}%–${(crop.endInclusive * 100).toInt()}%")
                RangeSlider(value = crop, onValueChange = onCrop)
                Text("点击识图会把所选区域发送给当前模型。")
                error?.let { Text(it, color = NightInk.warning) }
                candidates.forEach { bill ->
                    val amount = bill.amount.takeIf { it > 0 }?.let { "¥$it" } ?: "金额待补"
                    val status = when (bill.status) {
                        "PAID" -> "已支付"
                        "PENDING" -> "待支付"
                        "FAILED" -> "失败"
                        else -> "待核实"
                    }
                    TextButton(onClick = { onChoose(bill) }) { Text("${bill.itemTitle.ifBlank { bill.merchant.ifBlank { "用途待补" } }} · $amount · $status") }
                }
            }
        },
        confirmButton = { TextButton(onRecognize) { Text(if (error == null) "识图" else "重试") } },
        dismissButton = { TextButton(onDismiss) { Text("稍后处理") } },
    )
}
