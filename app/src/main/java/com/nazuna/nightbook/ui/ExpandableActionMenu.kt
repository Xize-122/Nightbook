package com.nazuna.nightbook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nazuna.nightbook.R

/**
 * The single global neon action entry. It sits above the bottom nav and expands upward with a
 * dimmed scrim and frosted action rows.
 */
@Composable
internal fun ExpandableActionMenu(
    onUploadImage: () -> Unit,
    onUploadTable: () -> Unit,
    onQuickBill: () -> Unit,
    onNewTodo: () -> Unit,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
) {
    if (!visible) return
    var expanded by remember { mutableStateOf(false) }
    BackHandler(enabled = expanded) { expanded = false }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 45f else 0f,
        label = "plus-rotation",
    )

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(NightInk.midnight.copy(alpha = 0.68f))
                    .clickable { expanded = false },
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 20.dp, bottom = 98.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
            ) {
                Column(
                    modifier = Modifier
                        .width(250.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(NightInk.card.copy(alpha = 0.94f))
                        .border(
                            1.dp,
                            NightInk.rose.copy(alpha = 0.36f),
                            RoundedCornerShape(24.dp),
                        )
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    ActionRow(
                        label = stringResource(R.string.action_upload_image),
                        hint = stringResource(R.string.action_upload_image_hint),
                        onClick = {
                            expanded = false
                            onUploadImage()
                        },
                    )
                    ActionRow(
                        label = stringResource(R.string.action_upload_table),
                        hint = stringResource(R.string.action_upload_table_hint),
                        onClick = {
                            expanded = false
                            onUploadTable()
                        },
                    )
                    ActionRow(
                        label = stringResource(R.string.action_quick_bill),
                        hint = stringResource(R.string.action_quick_bill_hint),
                        onClick = {
                            expanded = false
                            onQuickBill()
                        },
                    )
                    ActionRow(
                        label = stringResource(R.string.action_new_todo),
                        hint = stringResource(R.string.action_new_todo_hint),
                        onClick = {
                            expanded = false
                            onNewTodo()
                        },
                    )
                }
            }

            Surface(
                onClick = { expanded = !expanded },
                shape = CircleShape,
                color = NightInk.rose,
                contentColor = NightInk.midnight,
                shadowElevation = 18.dp,
                modifier = Modifier
                    .size(58.dp)
                    .border(1.dp, Color.White.copy(alpha = 0.42f), CircleShape),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.22f),
                                        Color.Transparent,
                                    ),
                                ),
                            ),
                    )
                    Text(
                        text = "+",
                        textAlign = TextAlign.Center,
                        color = NightInk.midnight,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 30.sp,
                        ),
                        modifier = Modifier.rotate(rotation),
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionRow(
    label: String,
    hint: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = NightInk.text,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = hint,
                color = NightInk.muted,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Spacer(Modifier.width(4.dp))
        Text("›", color = NightInk.rose, style = MaterialTheme.typography.titleMedium)
    }
}
