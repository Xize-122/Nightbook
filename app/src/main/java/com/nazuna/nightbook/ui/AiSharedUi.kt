package com.nazuna.nightbook.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import org.json.JSONArray

/** Compact active-model pill shared by chat, phased review, and breakdown surfaces. */
@Composable
internal fun ModelSelectorBar(
    prefs: AppPrefs,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onModelChanged: (String) -> Unit = {},
) {
    var expanded by remember { mutableStateOf(false) }
    val active = prefs.activeModel
    val models = prefs.modelPool
    Row(
        modifier = if (compact) modifier else modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!compact) {
            Text(
                text = stringResource(R.string.ai_model_label),
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Box {
            Surface(
                shape = RoundedCornerShape(50),
                color = SurfaceElevated.copy(alpha = 0.85f),
                border = BorderStroke(0.85.dp, BorderHairline),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable { expanded = true },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(NazunaViolet),
                    )
                    Text(
                        text = active.displayName.ifBlank { active.id },
                        color = TextPrimary,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.background(SurfaceElevated),
            ) {
                models.forEach { model ->
                    val isCurrent = model.id == active.id
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = model.displayName.ifBlank { model.id },
                                    color = if (isCurrent) NazunaViolet else TextPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                )
                                if (model.displayName.isNotBlank() && model.displayName != model.id) {
                                    Text(
                                        text = model.id,
                                        color = TextSecondary,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        },
                        trailingIcon = if (isCurrent) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = NazunaViolet,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        } else null,
                        onClick = {
                            prefs.activeModelId = model.id
                            expanded = false
                            onModelChanged(model.id)
                        },
                    )
                }
            }
        }
    }
}

/** A collapsible reasoning block. Only renders when native model reasoning exists. */
@Composable
internal fun ThoughtDisclosure(
    text: String,
    modifier: Modifier = Modifier,
) {
    if (text.isBlank()) return
    var expanded by remember(text) { mutableStateOf(false) }
    Column(modifier = modifier) {
        TextButton(
            onClick = { expanded = !expanded },
            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Psychology,
                contentDescription = null,
                tint = NazunaViolet.copy(alpha = 0.85f),
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = if (expanded) {
                    stringResource(R.string.ai_thought_hide)
                } else {
                    stringResource(R.string.ai_thought_show)
                },
                color = NazunaViolet,
                style = MaterialTheme.typography.labelSmall,
            )
            Spacer(Modifier.width(2.dp))
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = NazunaViolet,
                modifier = Modifier.size(16.dp),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Surface(
                color = BgObsidian.copy(alpha = 0.62f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.75.dp, BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
            ) {
                Text(
                    text = text,
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
    }
}

@Composable
internal fun SectionKicker(text: String, accent: Color = NeonRose) {
    Text(
        text = text,
        color = accent,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
    )
}

internal fun encodeTaskList(items: List<String>): String =
    JSONArray().apply { items.forEach { put(it) } }.toString()

internal fun decodeTaskList(raw: String): List<String> = runCatching {
    val array = JSONArray(raw)
    buildList {
        for (index in 0 until array.length()) {
            val text = array.optString(index, "").trim()
            if (text.isNotBlank()) add(text)
        }
    }
}.getOrElse { emptyList() }
