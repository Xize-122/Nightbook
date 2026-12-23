package com.nazuna.nightbook.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.ui.BgNightDeep
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.BorderHairline
import com.nazuna.nightbook.ui.BorderSubtle
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.PaperCream
import com.nazuna.nightbook.ui.PaperCreamBorder
import com.nazuna.nightbook.ui.SurfaceElevated
import com.nazuna.nightbook.ui.SurfaceHighest
import com.nazuna.nightbook.ui.TextMuted
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary

@Composable
internal fun nightTextFieldColors(accent: Color = NeonRose): TextFieldColors =
    OutlinedTextFieldDefaults.colors(
        focusedBorderColor = accent,
        unfocusedBorderColor = BorderSubtle,
        disabledBorderColor = BorderSubtle.copy(alpha = 0.5f),
        focusedLabelColor = accent,
        unfocusedLabelColor = TextSecondary,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        disabledTextColor = TextMuted,
        cursorColor = accent,
        focusedContainerColor = BgNightDeep.copy(alpha = 0.85f),
        unfocusedContainerColor = BgNightDeep.copy(alpha = 0.65f),
        disabledContainerColor = BgObsidian.copy(alpha = 0.4f),
        focusedPlaceholderColor = TextMuted,
        unfocusedPlaceholderColor = TextMuted,
    )

@Composable
internal fun nightChipColors(accent: Color = NeonRose): SelectableChipColors =
    FilterChipDefaults.filterChipColors(
        containerColor = SurfaceElevated.copy(alpha = 0.78f),
        labelColor = TextSecondary,
        iconColor = TextSecondary,
        selectedContainerColor = accent.copy(alpha = 0.22f),
        selectedLabelColor = accent,
        selectedLeadingIconColor = accent,
    )

@Composable
internal fun nightChipBorder(
    selected: Boolean,
    accent: Color = NeonRose,
): BorderStroke =
    FilterChipDefaults.filterChipBorder(
        enabled = true,
        selected = selected,
        borderColor = BorderSubtle,
        selectedBorderColor = accent.copy(alpha = 0.65f),
        borderWidth = 1.dp,
        selectedBorderWidth = 1.15.dp,
    )

@Composable
internal fun nightPrimaryButtonColors(accent: Color = NeonRose): ButtonColors =
    ButtonDefaults.buttonColors(
        containerColor = accent,
        contentColor = BgObsidian,
        disabledContainerColor = SurfaceHighest.copy(alpha = 0.7f),
        disabledContentColor = TextMuted,
    )

@Composable
internal fun nightTonalButtonColors(accent: Color = NeonRose): ButtonColors =
    ButtonDefaults.buttonColors(
        containerColor = accent.copy(alpha = 0.18f),
        contentColor = accent,
        disabledContainerColor = SurfaceElevated.copy(alpha = 0.5f),
        disabledContentColor = TextMuted,
    )

@Composable
internal fun nightSwitchColors(accent: Color = NeonRose) =
    SwitchDefaults.colors(
        checkedThumbColor = BgObsidian,
        checkedTrackColor = accent,
        uncheckedThumbColor = TextSecondary,
        uncheckedTrackColor = SurfaceHighest,
        uncheckedBorderColor = BorderHairline,
    )

/**
 * Clean notebook dashed divider separating sections inside an isolated scrapbook box.
 */
@Composable
internal fun NightDivider(
    modifier: Modifier = Modifier,
    color: Color = BorderSubtle.copy(alpha = 0.85f),
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp),
    ) {
        drawLine(
            color = color,
            start = Offset(0f, 0f),
            end = Offset(size.width, 0f),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 6f), 0f),
        )
    }
}

/**
 * Cleanly boxed section wrapper that keeps distinct content modules strictly isolated
 * with an integrated header bar and subtle dashed rule.
 */
@Composable
internal fun ScrapbookSectionBox(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    accent: Color = NeonRose,
    washiTape: Color? = null,
    dashedBorder: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    NightCard(
        modifier = modifier.fillMaxWidth(),
        borderColor = if (dashedBorder) accent.copy(alpha = 0.55f) else BorderSubtle,
        washiTape = washiTape,
        dashedBorder = dashedBorder,
        contentPadding = PaddingValues(14.dp),
    ) {
        NightSectionHeader(
            title = title,
            subtitle = subtitle,
            accent = accent,
            trailing = trailing,
        )
        Spacer(Modifier.height(10.dp))
        NightDivider()
        Spacer(Modifier.height(10.dp))
        content()
    }
}

/**
 * Framed hand-drawn sketch stamp (using user's official B&W Nazuna sketches U02/U06/U07).
 */
@Composable
internal fun InkSketchStamp(
    @DrawableRes drawableRes: Int,
    modifier: Modifier = Modifier,
    size: Int = 56,
) {
    Surface(
        modifier = modifier.size(size.dp),
        shape = RoundedCornerShape(10.dp),
        color = PaperCream,
        border = BorderStroke(1.2.dp, PaperCreamBorder),
    ) {
        Image(
            painter = painterResource(drawableRes),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .padding(3.dp)
                .clip(RoundedCornerShape(7.dp)),
        )
    }
}

@Composable
internal fun NightEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector = Icons.Outlined.NightsStay,
    @DrawableRes sketchRes: Int? = null,
    accent: Color = NeonRose,
) {
    NightCard(
        modifier = modifier.fillMaxWidth(),
        dashedBorder = true,
        borderColor = BorderHairline.copy(alpha = 0.65f),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (sketchRes != null) {
                InkSketchStamp(drawableRes = sketchRes, size = 52)
            } else {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.14f))
                        .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleSmall,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
internal fun NightInfoBanner(
    text: String,
    modifier: Modifier = Modifier,
    accent: Color = NeonRose,
    icon: ImageVector? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = text,
                color = TextPrimary.copy(alpha = 0.94f),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun NightSettingToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    accent: Color = NeonRose,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = if (enabled) TextPrimary else TextMuted,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = nightSwitchColors(accent),
        )
    }
}

@Composable
internal fun NightPillTabStrip(
    labels: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = NeonRose,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .selectableGroup()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val active = index == selectedIndex
            val shape = RoundedCornerShape(10.dp)
            val bg by animateColorAsState(
                targetValue = if (active) accent else SurfaceElevated.copy(alpha = 0.85f),
                animationSpec = tween(180),
                label = "pill-tab-bg",
            )
            val border by animateColorAsState(
                targetValue = if (active) accent else BorderSubtle,
                animationSpec = tween(180),
                label = "pill-tab-border",
            )
            val textColor by animateColorAsState(
                targetValue = if (active) BgObsidian else TextSecondary,
                animationSpec = tween(180),
                label = "pill-tab-text",
            )
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(bg)
                    .border(1.dp, border, shape)
                    .selectable(selected = active, role = Role.Tab, onClick = { onSelected(index) })
                    .padding(horizontal = 13.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = textColor,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun NightFieldLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        color = TextSecondary,
        style = MaterialTheme.typography.labelMedium,
        modifier = modifier,
    )
}
