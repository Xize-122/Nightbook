package com.nazuna.nightbook.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import org.json.JSONArray

/** Compact active-model bar shared by chat, phased review and breakdown surfaces. */
@Composable
internal fun ModelSelectorBar(
    prefs: AppPrefs,
    modifier: Modifier = Modifier,
    onModelChanged: (String) -> Unit = {},
) {
    var expanded by remember { mutableStateOf(false) }
    val active = prefs.activeModel
    val models = prefs.modelPool
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.ai_model_label),
            color = NightInk.muted,
            style = MaterialTheme.typography.labelSmall,
        )
        Box {
            Surface(
                shape = RoundedCornerShape(50),
                color = NightInk.card.copy(alpha = 0.9f),
                modifier = Modifier
                    .border(
                        1.dp,
                        NightInk.work.copy(alpha = 0.32f),
                        RoundedCornerShape(50),
                    )
                    .clickable { expanded = true },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(5.dp)
                            .height(5.dp)
                            .background(NightInk.work, androidx.compose.foundation.shape.CircleShape),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = active.displayName.ifBlank { active.id },
                        color = NightInk.text,
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("⌄", color = NightInk.work, style = MaterialTheme.typography.labelSmall)
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                models.forEach { model ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = model.displayName.ifBlank { model.id },
                                    color = if (model.id == active.id) NightInk.rose else NightInk.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                if (model.displayName.isNotBlank() && model.displayName != model.id) {
                                    Text(
                                        text = model.id,
                                        color = NightInk.muted,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        },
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

/** A collapsible reasoning block. It intentionally only renders when a native trace exists. */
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
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        ) {
            Text(
                text = if (expanded) {
                    stringResource(R.string.ai_thought_hide)
                } else {
                    stringResource(R.string.ai_thought_show)
                },
                color = NightInk.life,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        if (expanded) {
            Surface(
                color = NightInk.midnight.copy(alpha = 0.55f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        NightInk.life.copy(alpha = 0.25f),
                        RoundedCornerShape(14.dp),
                    ),
            ) {
                Text(
                    text = text,
                    color = NightInk.muted,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
    }
}

@Composable
internal fun SectionKicker(text: String, accent: Color = NightInk.rose) {
    Text(
        text = text,
        color = accent,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.8.sp,
        ),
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
