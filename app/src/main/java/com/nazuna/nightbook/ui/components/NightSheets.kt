package com.nazuna.nightbook.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.ui.BgNightDeep
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.BorderSubtle
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.SurfaceElevated
import com.nazuna.nightbook.ui.SurfaceNight
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.WashiTapeStrip

/**
 * Scheme 5 Scrapbook ModalBottomSheet:
 * Top washi-tape handle bar, crisp boxed header strip, dashed dividers, and clean IME-aware footer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NightModalSheet(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    accent: Color = NeonRose,
    dismissEnabled: Boolean = true,
    headerActions: (@Composable RowScope.() -> Unit)? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { if (dismissEnabled) onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        containerColor = SurfaceNight,
        contentColor = TextPrimary,
        scrimColor = BgObsidian.copy(alpha = 0.78f),
        tonalElevation = 0.dp,
        dragHandle = {
            Box(
                modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                WashiTapeStrip(color = accent, width = 62.dp, height = 10.dp, rotation = 0f)
            }
        },
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BgNightDeep.copy(alpha = 0.55f))
                    .padding(start = 18.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("✦", color = accent, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = title,
                            color = TextPrimary,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 16.dp),
                        )
                    }
                }
                headerActions?.invoke(this)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, BorderSubtle),
                ) {
                    IconButton(
                        onClick = onDismiss,
                        enabled = dismissEnabled,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            NightDivider()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                content = content,
            )
            if (footer != null) {
                NightDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BgNightDeep.copy(alpha = 0.5f))
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    content = footer,
                )
            } else {
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

/**
 * Scheme 5 Scrapbook AlertDialog: crisp rectangular-rounded framed confirmation box.
 */
@Composable
internal fun NightDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    text: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceElevated,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 0.dp,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("✦", color = NeonRose, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = title,
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        },
        text = text,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
    )
}
