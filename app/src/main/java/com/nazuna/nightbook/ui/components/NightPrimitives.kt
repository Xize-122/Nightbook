package com.nazuna.nightbook.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.BorderHairline
import com.nazuna.nightbook.ui.BorderSubtle
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NazunaVioletDim
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.SurfaceElevated
import com.nazuna.nightbook.ui.SurfaceHighest
import com.nazuna.nightbook.ui.TextMuted
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary

@Composable
internal fun nightTextFieldColors(accent: Color = NazunaViolet): TextFieldColors =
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
        focusedContainerColor = BgObsidian.copy(alpha = 0.55f),
        unfocusedContainerColor = BgObsidian.copy(alpha = 0.42f),
        disabledContainerColor = BgObsidian.copy(alpha = 0.25f),
        focusedPlaceholderColor = TextMuted,
        unfocusedPlaceholderColor = TextMuted,
    )

@Composable
internal fun nightChipColors(accent: Color = NazunaViolet): SelectableChipColors =
    FilterChipDefaults.filterChipColors(
        containerColor = SurfaceElevated.copy(alpha = 0.65f),
        labelColor = TextSecondary,
        iconColor = TextSecondary,
        selectedContainerColor = accent.copy(alpha = 0.18f),
        selectedLabelColor = accent,
        selectedLeadingIconColor = accent,
    )

@Composable
internal fun nightChipBorder(
    selected: Boolean,
    accent: Color = NazunaViolet,
): BorderStroke =
    FilterChipDefaults.filterChipBorder(
        enabled = true,
        selected = selected,
        borderColor = BorderSubtle,
        selectedBorderColor = accent.copy(alpha = 0.42f),
        borderWidth = 0.85.dp,
        selectedBorderWidth = 0.9.dp,
    )

@Composable
internal fun nightPrimaryButtonColors(accent: Color = NazunaViolet): ButtonColors =
    ButtonDefaults.buttonColors(
        containerColor = accent,
        contentColor = BgObsidian,
        disabledContainerColor = SurfaceHighest.copy(alpha = 0.7f),
        disabledContentColor = TextMuted,
    )

@Composable
internal fun nightTonalButtonColors(accent: Color = NazunaViolet): ButtonColors =
    ButtonDefaults.buttonColors(
        containerColor = accent.copy(alpha = 0.16f),
        contentColor = accent,
        disabledContainerColor = SurfaceElevated.copy(alpha = 0.5f),
        disabledContentColor = TextMuted,
    )

@Composable
internal fun nightSwitchColors(accent: Color = NazunaViolet) =
    SwitchDefaults.colors(
        checkedThumbColor = BgObsidian,
        checkedTrackColor = accent,
        uncheckedThumbColor = TextSecondary,
        uncheckedTrackColor = SurfaceHighest,
        uncheckedBorderColor = BorderHairline,
    )

@Composable
internal fun NightDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.fillMaxWidth(),
        thickness = 0.75.dp,
        color = BorderSubtle.copy(alpha = 0.7f),
    )
}

@Composable
internal fun NightEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector = Icons.Outlined.NightsStay,
    accent: Color = NazunaViolet,
) {
    NightCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.12f))
                    .border(0.75.dp, accent.copy(alpha = 0.24f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(19.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
    accent: Color = NazunaViolet,
    icon: ImageVector? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(0.75.dp, accent.copy(alpha = 0.25f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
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
                color = TextPrimary.copy(alpha = 0.92f),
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
    accent: Color = NazunaViolet,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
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
                fontWeight = FontWeight.Medium,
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
    accent: Color = NazunaViolet,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .selectableGroup()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val active = index == selectedIndex
            val shape = RoundedCornerShape(50)
            val bg by animateColorAsState(
                targetValue = if (active) NazunaVioletDim else SurfaceElevated.copy(alpha = 0.65f),
                animationSpec = tween(180),
                label = "pill-tab-bg",
            )
            val border by animateColorAsState(
                targetValue = if (active) accent.copy(alpha = 0.55f) else BorderSubtle,
                animationSpec = tween(180),
                label = "pill-tab-border",
            )
            val textColor by animateColorAsState(
                targetValue = if (active) accent else TextSecondary,
                animationSpec = tween(180),
                label = "pill-tab-text",
            )
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(bg)
                    .border(0.85.dp, border, shape)
                    .selectable(selected = active, role = Role.Tab, onClick = { onSelected(index) })
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = textColor,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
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
