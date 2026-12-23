package com.nazuna.nightbook.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AddTask
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.ui.components.InkSketchStamp
import com.nazuna.nightbook.ui.components.NightModalSheet

/**
 * Scheme 5 Boxed 2x2 Scrapbook Quick-Command Sheet triggered by the centered '+' dock orb.
 * Replaces the old bottom-right floating FAB so scrolling lists are never obstructed.
 */
@Composable
internal fun QuickCommandSheet(
    onUploadImage: () -> Unit,
    onUploadTable: () -> Unit,
    onQuickBill: () -> Unit,
    onNewTodo: () -> Unit,
    onDismiss: () -> Unit,
) {
    NightModalSheet(
        title = "深夜快捷指令",
        subtitle = "点选要贴进手帐的新内容",
        accent = BeerGold,
        onDismiss = onDismiss,
        headerActions = {
            InkSketchStamp(drawableRes = R.drawable.art_u06_sketch_shirt, size = 38)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuickCommandTile(
                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                    label = stringResource(R.string.action_quick_bill),
                    hint = stringResource(R.string.action_quick_bill_hint),
                    accent = BeerGold,
                    onClick = {
                        onDismiss()
                        onQuickBill()
                    },
                    modifier = Modifier.weight(1f),
                )
                QuickCommandTile(
                    icon = Icons.Outlined.AddTask,
                    label = stringResource(R.string.action_new_todo),
                    hint = stringResource(R.string.action_new_todo_hint),
                    accent = NeonRose,
                    onClick = {
                        onDismiss()
                        onNewTodo()
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuickCommandTile(
                    icon = Icons.Outlined.Image,
                    label = stringResource(R.string.action_upload_image),
                    hint = stringResource(R.string.action_upload_image_hint),
                    accent = VendingCyan,
                    onClick = {
                        onDismiss()
                        onUploadImage()
                    },
                    modifier = Modifier.weight(1f),
                )
                QuickCommandTile(
                    icon = Icons.Outlined.TableChart,
                    label = stringResource(R.string.action_upload_table),
                    hint = stringResource(R.string.action_upload_table_hint),
                    accent = NazunaViolet,
                    onClick = {
                        onDismiss()
                        onUploadTable()
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun QuickCommandTile(
    icon: ImageVector,
    label: String,
    hint: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = BgNightDeep.copy(alpha = 0.88f),
        border = BorderStroke(1.15.dp, accent.copy(alpha = 0.50f)),
    ) {
        Column(
            modifier = Modifier.padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.16f))
                    .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(19.dp),
                )
            }
            Column {
                Text(
                    text = label,
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = hint,
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                )
            }
        }
    }
}
